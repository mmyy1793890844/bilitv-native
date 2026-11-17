package com.kirin.bilitv.ui.player

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kirin.bilitv.R
import com.kirin.bilitv.core.social.VideoInteractionException
import com.kirin.bilitv.core.social.VideoInteractionRepository
import com.kirin.bilitv.core.social.VideoInteractionSnapshot
import com.kirin.bilitv.ui.theme.BiliMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min

internal const val TripleMenuLikeIndex = 0
internal const val TripleMenuCoinIndex = 1
internal const val TripleMenuFavoriteIndex = 2
internal const val TripleMenuCount = 3
internal const val TripleChargeIdle = -1f

/** 结果提示：只存资源 id + 参数，文案全部落在 strings.xml。 */
internal data class TripleNotice(
  @param:StringRes val textRes: Int,
  val args: List<Any> = emptyList(),
)

/**
 * 播放页三连的交互状态机（TV 遥控器 + 触摸共用）。
 *
 * 手势约定（对齐主人原话）：
 * - 短按点赞键：直接点赞 / 取消点赞，不动播放；
 * - 长按点赞键：先弹出三连菜单并暂停播放，继续按住则在点赞项上转圈充能，
 *   转满触发「点赞 + 投币 1 + 收藏」；未转满松手 = 充能退回、菜单保留，不留半成功状态；
 * - 菜单内：左=点赞、中=投币、右=收藏；**三项都可再按一次取消**（vc151：
 *   原来收藏光标一到位就自动收、且已赞/已藏时只弹提示不回滚，主人要的是能取消）；
 *   投币仍是最多 2 枚，每按一次加 1 枚。
 */
internal class PlayerTripleActions(
  private val context: android.content.Context,
  private val scope: CoroutineScope,
  private val repository: VideoInteractionRepository,
  private val isPlaying: () -> Boolean,
  private val pausePlayback: () -> Unit,
  private val resumePlayback: () -> Unit,
) {
  var menuVisible by mutableStateOf(false)
    private set
  var menuIndex by mutableIntStateOf(TripleMenuLikeIndex)
    private set
  var liked by mutableStateOf(false)
    private set
  var coinCount by mutableIntStateOf(0)
    private set
  var favorited by mutableStateOf(false)
    private set
  var busy by mutableStateOf(false)
    private set
  var chargeProgress by mutableFloatStateOf(TripleChargeIdle)
    private set
  var notice by mutableStateOf<TripleNotice?>(null)
    private set

  private var bvid: String = ""
  private var loadedBvid: String = ""
  private var chargeJob: Job? = null
  private var noticeJob: Job? = null
  private var holdJob: Job? = null
  private var longPressed = false
  private var tripleChargedNow = false
  private var menuPressStarted = false
  private var shortLikeArmed = false

  val charging: Boolean get() = chargeProgress >= 0f

  /**
   * 遥控器「确认键按下」。
   * - 挂了 [armShortLike] 时（光标就在点赞键上）：380ms 内松手算短按，直接点赞。
   * - 精选页没有点赞键可停靠，[armShortLike]=false：只有长按有意义，短按仍归播放/暂停。
   * - 菜单已开且光标在点赞项：立刻开始充能（三连的第二段长按）。
   */
  fun onPressStart(armShortLike: Boolean) {
    if (menuVisible) {
      if (menuIndex == TripleMenuLikeIndex) {
        longPressed = true
        // vc151：菜单里的点赞项也要能「按一下就切换」，所以先记一次短按判定；
        // 按住满充能时间才转成三连（转满后松手不再补一次取消）。
        menuPressStarted = true
        tripleChargedNow = false
        startCharge()
      }
      return
    }
    menuPressStarted = false
    // 遥控器长按会持续重复发 KeyDown；已经在计时就不再重启，否则 380ms 永远凑不满。
    if (holdJob?.isActive == true) return
    shortLikeArmed = armShortLike
    longPressed = false
    holdJob?.cancel()
    holdJob = scope.launch {
      delay(BiliMotion.PlayerTripleHoldMs)
      longPressed = true
      openMenu()
      startCharge()
    }
  }

  /** 遥控器「确认键松开」：长按进菜单后松手只回退充能，不误触点赞。 */
  fun onPressEnd(armShortLike: Boolean) {
    holdJob?.cancel()
    holdJob = null
    if (menuVisible) {
      val charged = tripleChargedNow
      val pressedInsideMenu = menuPressStarted
      tripleChargedNow = false
      menuPressStarted = false
      if (chargeProgress >= 0f) cancelCharge()
      longPressed = false
      // vc151：菜单内点赞项短按 = 点赞/取消点赞（主人要的「再按一次取消」）。
      // 只有「按下时菜单已经开着」才算菜单内短按；靠长按把菜单顶出来的那一次松手不算，
      // 否则长按开菜单会顺手把点赞也点掉。已转满充能的那次松手同样不补切换。
      if (pressedInsideMenu && !charged && menuIndex == TripleMenuLikeIndex) {
        toggleLike()
      }
      return
    }
    val wasLong = longPressed
    longPressed = false
    if (shortLikeArmed && armShortLike && !wasLong) {
      toggleLike()
    }
  }

  fun sync(currentBvid: String) {
    if (currentBvid == bvid) return
    bvid = currentBvid
    reset()
    if (currentBvid.isBlank()) return
    loadedBvid = currentBvid
    scope.launch {
      val snapshot = repository.snapshot(currentBvid)
      if (loadedBvid != currentBvid) return@launch
      applySnapshot(snapshot)
    }
  }

  private fun reset() {
    chargeJob?.cancel()
    chargeProgress = TripleChargeIdle
    liked = false
    coinCount = 0
    favorited = false
    busy = false
    notice = null
  }

  private fun applySnapshot(snapshot: VideoInteractionSnapshot) {
    liked = snapshot.liked
    coinCount = snapshot.coinCount
    favorited = snapshot.favorited
  }

  fun showNotice(notice: TripleNotice) {
    this.notice = notice
    noticeJob?.cancel()
    noticeJob = scope.launch {
      delay(BiliMotion.PlayerTripleNoticeMs)
      this@PlayerTripleActions.notice = null
    }
  }

  fun showNotice(@StringRes textRes: Int, vararg args: Any) {
    showNotice(TripleNotice(textRes, args.toList()))
  }

  /** 长按起点：弹菜单 + 暂停。 */
  fun openMenu() {
    if (menuVisible) return
    chargeJob?.cancel()
    chargeProgress = TripleChargeIdle
    menuIndex = TripleMenuLikeIndex
    menuVisible = true
    menuPressStarted = false
    tripleChargedNow = false
    resumeAfterMenu = isPlaying()
    if (resumeAfterMenu) pausePlayback()
  }

  private var resumeAfterMenu = false

  fun closeMenu() {
    if (!menuVisible) return
    menuVisible = false
    cancelCharge()
    if (resumeAfterMenu) resumePlayback()
    resumeAfterMenu = false
  }

  fun onMenuMove(delta: Int) {
    if (!menuVisible) return
    menuIndex = (menuIndex + delta).coerceIn(0, TripleMenuCount - 1)
  }

  /** 短按点赞键（菜单未打开时）：直接点赞 / 取消点赞。 */
  fun toggleLike() {
    if (busy) return
    cancelCharge()
    val target = bvid
    if (target.isBlank()) return
    if (loadedBvid != target) {
      loadedBvid = target
      applySnapshot(VideoInteractionSnapshot())
    }
    busy = true
    scope.launch {
      val wantLiked = !liked
      val result = runCatching { repository.setLike(target, wantLiked) }
      busy = false
      result.onSuccess {
        liked = wantLiked
        showNotice(if (wantLiked) R.string.player_triple_liked else R.string.player_triple_unliked)
      }.onFailure { error ->
        showNotice(error.noticeFor())
      }
    }
  }

  /** 菜单内确认：点赞/收藏都是「按一次切换」，投币每次 +1 枚（最多 2 枚）。 */
  fun activateMenuItem() {
    if (!menuVisible) return
    when (menuIndex) {
      TripleMenuLikeIndex -> toggleLike()
      TripleMenuCoinIndex -> dropCoin()
      TripleMenuFavoriteIndex -> toggleFavorite()
    }
  }

  fun dropCoin() {
    if (busy) return
    if (coinCount >= 2) {
      showNotice(R.string.player_triple_coin_max)
      return
    }
    val target = bvid
    if (target.isBlank()) return
    busy = true
    scope.launch {
      val result = runCatching { repository.addCoin(target, 1) }
      busy = false
      result.onSuccess {
        coinCount = min(coinCount + 1, 2)
        showNotice(R.string.player_triple_coin_ok, coinCount)
      }.onFailure { error ->
        // 服务端说「已到上限」时把本地计数补齐，避免下一次又白打一次接口。
        if ((error as? VideoInteractionException)?.code == CoinLimitCode) {
          coinCount = 2
        }
        showNotice(error.noticeFor())
      }
    }
  }

  /** 收藏 / 取消收藏：菜单里再按一次就取消，不再只弹「已收藏」。 */
  fun toggleFavorite() {
    if (busy) return
    val target = bvid
    if (target.isBlank()) return
    busy = true
    scope.launch {
      val wantFavorited = !favorited
      val result = runCatching { repository.setFavorite(target, wantFavorited) }
      busy = false
      result.onSuccess {
        favorited = wantFavorited
        showNotice(if (wantFavorited) R.string.player_triple_fav_ok else R.string.player_triple_unfavorited)
      }.onFailure { error ->
        showNotice(error.noticeFor())
      }
    }
  }

  fun favoriteNow() {
    if (busy) return
    val target = bvid
    if (target.isBlank()) return
    busy = true
    scope.launch {
      val result = runCatching { repository.setFavorite(target, true) }
      busy = false
      result.onSuccess {
        favorited = true
        showNotice(R.string.player_triple_fav_ok)
      }.onFailure { error ->
        showNotice(error.noticeFor())
      }
    }
  }

  /** 开始充能：只有菜单打开且光标在点赞项时才转圈。 */
  fun startCharge() {
    if (!menuVisible || menuIndex != TripleMenuLikeIndex) return
    if (chargeJob?.isActive == true) return
    chargeProgress = 0f
    chargeJob = scope.launch {
      val startMs = System.currentTimeMillis()
      while (chargeProgress >= 0f) {
        val elapsed = System.currentTimeMillis() - startMs
        chargeProgress = (elapsed.toFloat() / BiliMotion.PlayerTripleChargeMs).coerceIn(0f, 1f)
        if (chargeProgress >= 1f) break
        delay(TripleChargeFrameMs)
      }
      if (chargeProgress >= 1f) {
        chargeProgress = TripleChargeIdle
        tripleChargedNow = true
        tripleNow()
      }
    }
  }

  /** 松手未转满：圈回退、菜单保留，不产生任何半成功动作。 */
  fun cancelCharge() {
    chargeJob?.cancel()
    chargeJob = null
    chargeProgress = TripleChargeIdle
  }

  /**
   * 一键三连：点赞 → 投币 1 枚 → 收藏，逐步执行、逐步回报真实结果。
   * 任何一步失败都明确告知「哪一步没成」，不做无声回滚。
   */
  fun tripleNow() {
    val target = bvid
    if (target.isBlank()) return
    cancelCharge()
    busy = true
    scope.launch {
      val result = runCatching { repository.tripleLike(target) }
      busy = false
      result.onSuccess { triple ->
        // vc154：一次请求拿到三项真实结果，本地状态直接跟服务端对齐。
        if (triple.liked) liked = true
        if (triple.coinCount > 0) {
          coinCount = triple.coinCount.coerceIn(0, 2)
        } else if (triple.coined) {
          coinCount = maxOf(coinCount, 1)
        }
        if (triple.favorited) favorited = true
        val done = buildList {
          if (triple.liked || liked) add(context.getString(R.string.player_control_like))
          if (triple.coined || coinCount > 0) add(context.getString(R.string.player_triple_coin))
          if (triple.favorited || favorited) add(context.getString(R.string.player_triple_favorite))
        }
        val failed = buildList {
          if (!triple.liked && !liked) add(context.getString(R.string.player_control_like))
          if (!triple.coined && coinCount <= 0) add(context.getString(R.string.player_triple_coin))
          if (!triple.favorited && !favorited) add(context.getString(R.string.player_triple_favorite))
        }
        when {
          failed.isEmpty() -> {
            showNotice(R.string.player_triple_ok)
            closeMenu()
          }
          done.isEmpty() -> showNotice(R.string.player_triple_failed, failed.joinToString("、"))
          else -> showNotice(
            R.string.player_triple_partial,
            done.joinToString("+"),
            failed.joinToString("、"),
          )
        }
      }.onFailure { error ->
        showNotice(error.noticeFor())
      }
    }
  }

  fun dispose() {
    chargeJob?.cancel()
    noticeJob?.cancel()
  }

  private companion object {
    const val TripleChargeFrameMs = 32L
    const val CoinLimitCode = 34005
  }
}

/** B 站错误码 → 提示文案（全部走 strings.xml，不拼内部信息）。 */
@StringRes
internal fun Throwable.noticeRes(): Int = when (this) {
  is VideoInteractionException -> when {
    code == -101 || code == -111 -> R.string.player_triple_error_login
    code == 34005 -> R.string.player_triple_error_coin_limit
    code == -412 || code == -352 || code == -799 || code == -509 || code == -400 || code == -403 ->
      R.string.player_triple_error_rejected
    else -> R.string.player_triple_error_generic
  }
  else -> R.string.player_triple_error_generic
}

internal fun Throwable.noticeFor(): TripleNotice = TripleNotice(noticeRes())
