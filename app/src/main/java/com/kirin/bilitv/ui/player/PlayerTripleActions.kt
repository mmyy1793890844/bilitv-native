package com.kirin.bilitv.ui.player

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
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

internal enum class TripleUndoKind { Like, Favorite }

/** 结果提示：只存资源 id + 参数，文案全部落在 strings.xml。 */
internal data class TripleNotice(
  @param:StringRes val textRes: Int,
  val args: List<Any> = emptyList(),
  val undoKind: TripleUndoKind? = null,
  val undoBvid: String = "",
  val undoToState: Boolean = false,
)

/**
 * 播放页点赞 / 投币 / 收藏的交互状态机（Phase 2 重做）。
 *
 * 设计约束（已确认方案 A）：
 * - 彻底移除「长按点赞 = 一键三连」的隐藏手势；三个动作都是可见控件、单击直接执行；
 * - 点赞 / 收藏再按一次可取消，并在 3 秒提示条上提供可见「撤销」；
 * - 投币单击先弹「投 1 枚 / 投 2 枚」小面板，记住上次选择，确认后提交；投币不可撤回；
 * - 未登录 / 登录失效统一给出明确提示，不静默失败；
 * - 一键三连保留为独立接口（tripleNow），只在详情/信息层显式入口 + 二次确认后调用。
 */
internal class PlayerTripleActions(
  private val context: Context,
  private val scope: CoroutineScope,
  private val repository: VideoInteractionRepository,
  private val isPlaying: () -> Boolean,
  private val pausePlayback: () -> Unit,
  private val resumePlayback: () -> Unit,
) {
  var coinPanelVisible by mutableStateOf(false)
    private set
  var coinPanelIndex by mutableIntStateOf(0)
    private set
  var liked by mutableStateOf(false)
    private set
  var coinCount by mutableIntStateOf(0)
    private set
  var favorited by mutableStateOf(false)
    private set
  var busy by mutableStateOf(false)
    private set
  var notice by mutableStateOf<TripleNotice?>(null)
    private set

  /** 兼容旧调用方：原三连菜单现在只保留投币选择面板。 */
  val menuVisible: Boolean get() = coinPanelVisible
  val menuIndex: Int get() = coinPanelIndex
  val maxCoinChoices: Int get() = (2 - coinCount).coerceIn(1, 2)
  fun closeMenu() = closeCoinPanel()

  private var bvid: String = ""
  private var loadedBvid: String = ""
  private var noticeJob: Job? = null
  private var pauseWhenPanelOpened = false
  private var lastCoinChoice: Int = 1

  init {
    val prefs = context.getSharedPreferences(InteractionPrefsName, Context.MODE_PRIVATE)
    lastCoinChoice = prefs.getInt(KeyLastCoinChoice, 1).coerceIn(1, 2)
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
    closeCoinPanel()
    liked = false
    coinCount = 0
    favorited = false
    busy = false
    notice = null
    noticeJob?.cancel()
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
      val ms = if (notice.undoKind != null) TripleUndoNoticeMs else BiliMotion.PlayerTripleNoticeMs
      delay(ms)
      if (this@PlayerTripleActions.notice === notice) {
        this@PlayerTripleActions.notice = null
      }
    }
  }

  fun showNotice(@StringRes textRes: Int, vararg args: Any) {
    showNotice(TripleNotice(textRes, args.toList()))
  }

  fun dismissNotice() {
    noticeJob?.cancel()
    notice = null
  }

  // ---------- 点赞 ----------

  fun toggleLike() {
    if (busy) return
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
        showNotice(
          TripleNotice(
            textRes = if (wantLiked) R.string.player_triple_liked else R.string.player_triple_unliked,
            undoKind = if (wantLiked) TripleUndoKind.Like else null,
            undoBvid = target,
            undoToState = false,
          ),
        )
      }.onFailure { error ->
        showNotice(error.noticeFor())
      }
    }
  }

  // ---------- 收藏 ----------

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
        showNotice(
          TripleNotice(
            textRes = if (wantFavorited) R.string.player_triple_fav_ok else R.string.player_triple_unfavorited,
            undoKind = if (wantFavorited) TripleUndoKind.Favorite else null,
            undoBvid = target,
            undoToState = false,
          ),
        )
      }.onFailure { error ->
        showNotice(error.noticeFor())
      }
    }
  }

  // ---------- 投币 ----------

  fun openCoinPanel() {
    if (coinCount >= 2) {
      showNotice(R.string.player_triple_coin_max)
      return
    }
    coinPanelIndex = when {
      coinCount == 1 -> 0
      lastCoinChoice == 2 -> 1
      else -> 0
    }
    pauseWhenPanelOpened = isPlaying()
    if (pauseWhenPanelOpened) pausePlayback()
    coinPanelVisible = true
  }

  fun closeCoinPanel() {
    if (!coinPanelVisible) return
    coinPanelVisible = false
    if (pauseWhenPanelOpened) resumePlayback()
    pauseWhenPanelOpened = false
  }

  fun onCoinPanelMove(delta: Int) {
    if (!coinPanelVisible) return
    val maxIndex = (maxCoinChoices - 1).coerceAtLeast(0)
    coinPanelIndex = (coinPanelIndex + delta).coerceIn(0, maxIndex)
  }

  /** 兼容原三连菜单的方向移动调用。 */
  fun onMenuMove(delta: Int) = onCoinPanelMove(delta)

  fun confirmCoinPanel() {
    if (!coinPanelVisible) return
    val choice = (coinPanelIndex + 1).coerceIn(1, maxCoinChoices)
    closeCoinPanel()
    dropCoin(choice)
  }

  /** 兼容原菜单确认调用。 */
  fun activateMenuItem() = confirmCoinPanel()

  fun dropCoin(count: Int = 1) {
    if (busy) return
    if (coinCount >= 2) {
      showNotice(R.string.player_triple_coin_max)
      return
    }
    val target = bvid
    if (target.isBlank()) return
    val actual = count.coerceIn(1, 2 - coinCount)
    busy = true
    scope.launch {
      val result = runCatching { repository.addCoin(target, actual) }
      busy = false
      result.onSuccess {
        coinCount = min(coinCount + actual, 2)
        lastCoinChoice = actual
        context.getSharedPreferences(InteractionPrefsName, Context.MODE_PRIVATE)
          .edit()
          .putInt(KeyLastCoinChoice, actual)
          .apply()
        showNotice(R.string.player_triple_coin_ok, coinCount)
      }.onFailure { error ->
        if ((error as? VideoInteractionException)?.code == CoinLimitCode) {
          coinCount = 2
        }
        showNotice(error.noticeFor())
      }
    }
  }

  // ---------- 撤销 ----------

  val canUndoNotice: Boolean get() = notice?.undoKind != null && !busy

  fun undoNotice() {
    val current = notice ?: return
    val kind = current.undoKind ?: return
    if (busy || current.undoBvid.isBlank()) return
    val target = current.undoBvid
    dismissNotice()
    busy = true
    scope.launch {
      val result = runCatching {
        when (kind) {
          TripleUndoKind.Like -> repository.setLike(target, current.undoToState)
          TripleUndoKind.Favorite -> repository.setFavorite(target, current.undoToState)
        }
      }
      busy = false
      result.onSuccess {
        when (kind) {
          TripleUndoKind.Like -> liked = current.undoToState
          TripleUndoKind.Favorite -> favorited = current.undoToState
        }
        showNotice(R.string.player_triple_undo_done)
      }.onFailure { error ->
        showNotice(error.noticeFor())
      }
    }
  }

  // ---------- 显式一键三连（仅信息层二次确认后调用） ----------

  fun tripleNow() {
    val target = bvid
    if (target.isBlank()) return
    busy = true
    scope.launch {
      val result = runCatching { repository.tripleLike(target) }
      busy = false
      result.onSuccess { triple ->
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
          failed.isEmpty() -> showNotice(R.string.player_triple_ok)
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
    noticeJob?.cancel()
    if (coinPanelVisible && pauseWhenPanelOpened) resumePlayback()
    coinPanelVisible = false
  }

  private companion object {
    const val CoinLimitCode = 34005
    const val TripleUndoNoticeMs = 3_000L
    const val InteractionPrefsName = "bilitv_interaction_prefs"
    const val KeyLastCoinChoice = "last_coin_choice"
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