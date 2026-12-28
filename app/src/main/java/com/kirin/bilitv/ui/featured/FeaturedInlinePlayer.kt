package com.kirin.bilitv.ui.featured

import com.kirin.bilitv.core.logging.BiliLog

import android.os.SystemClock
import android.view.SurfaceView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import com.kirin.bilitv.core.app.AppBackgroundRelease
import com.kirin.bilitv.core.app.PlaybackOwners
import com.kirin.bilitv.core.app.isIdleForBackgroundRelease
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.player.BiliMediaDataSourceFactory
import com.kirin.bilitv.core.player.PlaybackCodecPreference
import com.kirin.bilitv.core.player.PlaybackInfo
import com.kirin.bilitv.core.player.PlaybackQualityPreference
import com.kirin.bilitv.core.player.PlaybackRepository
import com.kirin.bilitv.core.player.PlaybackRequest
import com.kirin.bilitv.core.player.createTvPlaybackLoadControl
import com.kirin.bilitv.core.settings.FeaturedCompletionBehavior
import com.kirin.bilitv.ui.player.buildDashMediaItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient

/**
 * T-26：精选内嵌播放器对外句柄。
 *
 * 把 player 与 position/duration/buffered/isPlaying/cid 暴露给上层，用于进度条、弹幕与信息层。
 * 位置用 500ms 轮询（[com.kirin.bilitv.ui.theme.BiliMotion.PlayerProgressUpdateMs]），
 * 不做每帧读取，避免给渲染路径加固定开销。
 */
@Stable
internal class FeaturedPlayerHandle {
  var player by mutableStateOf<ExoPlayer?>(null)
  val positionState = mutableStateOf(0L)
  val durationState = mutableStateOf(0L)
  val bufferedState = mutableStateOf(0L)
  val isPlayingState = mutableStateOf(false)
  /** 手动确认模式：本条已播完、等待确认键播下一条（F4-B 让确认键先吃这个语义）。 */
  val endedPendingConfirm = mutableStateOf(false)
  val resolvedCidState = mutableLongStateOf(0L)
  /**
   * 暂停是否出自用户意图（播放/暂停键、返回键退出播放态）。
   *
   * FIX-FEATURED-AUTOPAUSE：精选页此前没有区分「谁按的暂停」，三连面板的 pause 一旦丢了
   * 配对的 resume（面板被返回键/切条顶掉），画面就永久停在那里——这就是主人说的
   * 「刷着刷着莫名其妙自己暂停」。现在主动暂停一律置位，自愈逻辑只救没置位的那种。
   */
  var userPaused: Boolean = false

  /**
   * 本次进页面已经因「取流失败」自动跳过几条。
   * 用来防连环跳过：网络整体挂掉时别把列表一路刷到底还不吭声。
   */
  var autoSkipCount: Int = 0

  /** UI 侧主动暂停：标记为用户意图，自愈不碰。 */
  fun pauseByUser() {
    userPaused = true
    player?.pause()
  }

  /** UI 侧主动播放：清掉用户暂停标记。 */
  fun playByUser() {
    userPaused = false
    player?.play()
  }
  /** 视频真实分辨率（0,0 表示还没解出），用于按片源宽高比自适应容器。 */
  val videoSizeState = mutableStateOf(IntSize.Zero)
  /** 当前这片的取流结果（清晰度候选、已选档），精选信息层的清晰度面板要用它。 */
  val infoState = mutableStateOf<PlaybackInfo?>(null)
}

/**
 * 精选页内嵌播放器（抖音式：就地播放、上下切片即播）。
 *
 * 约定（见 AGENTS.md）：
 * - 只用裸 SurfaceView 承载画面，不套 PlayerView，不做圆角/透明/缩放/采样；
 * - 播放器生命周期绑定当前条目，切条时先 release 上一个，避免双解码器叠加；
 * - 取流复用 PlaybackRepository.getPlaybackInfo（mcdn→httpCdn 回退与诊断日志保持原样）。
 */
@Composable
internal fun FeaturedInlinePlayer(
  video: VideoSummary,
  playbackRepository: PlaybackRepository,
  playbackHttpClient: OkHttpClient,
  codecPreference: PlaybackCodecPreference,
  qualityPreference: PlaybackQualityPreference,
  completionBehavior: FeaturedCompletionBehavior,
  manualNextToken: Int,
  handle: FeaturedPlayerHandle,
  onAutoNext: () -> Unit,
  onStateText: (String) -> Unit = {},
  onCidResolved: (Long) -> Unit = {},
  onVideoStarted: () -> Unit = {},
  /** vc151：精选信息层里临时选的清晰度（只在本条/本次生效，绝不写用户画质偏好）。 */
  qualityOverrideId: Int? = null,
  /** UIUX-02：内容入口选中的分 P cid；>0 时用它替代视频默认 cid 取流，切换分 P 从 0 秒开始。 */
  episodeCidOverride: Long = 0L,
  /**
   * 口味回流（FIX-FEATURED-PERSONALIZE）：这条播了多久、总时长多少，切条/退出一并交回。
   * 上层据此更新本地口味档案，下一次取流就能重排名次。
   */
  onWatchFeedback: (bvid: String, ownerMid: Long, title: String, watchedMs: Long, durationMs: Long) -> Unit =
    { _, _, _, _, _ -> },
) {
  val context = LocalContext.current
  // A6：与全屏用同一套 LoadControl（此前默认 15/50/2.5s，两边行为不一致）。
  // T-30：退后台回收播放器后 generation 自增，这里按新值重建，避免恢复前台时拿着已 release 的实例。
  val releaseGeneration by AppBackgroundRelease.generation.collectAsState()
  val player = remember(releaseGeneration) {
    ExoPlayer.Builder(context).setLoadControl(createTvPlaybackLoadControl()).build()
  }
  var pendingManualNext by remember { mutableStateOf(false) }
  /** 已装载的 bvid：用来区分「换片」（进度归零）和「只换清晰度」（保留进度）。 */
  var loadedBvid by remember { mutableStateOf("") }
  /** UIUX-02：已装载的分 P cid（0=默认分 P），换分 P 同样从 0 秒开始。 */
  var loadedCid by remember { mutableLongStateOf(0L) }
  // FIX-FEATURED-CID-CACHE（2026-11-24）：推荐流里多数 VideoSummary.cid=0，
  // 每条切条都要 resolveCid 一次网络往返；而进度读取 + 取流各解析一次 = 两次 RTT。
  // 这里按 bvid 缓存已解析的 cid，切走再回来不必重新解析（切条卡顿的主要来源之一）。
  val resolvedCidCache = remember { java.util.LinkedHashMap<String, Long>() }
  val latestAutoNext by rememberUpdatedState(onAutoNext)
  val latestCidResolved by rememberUpdatedState(onCidResolved)
  // 首帧回调：首进 / Loop 重播 / 自动切条 / 从设置返回同 bvid 都靠它触发信息层，不依赖 bvid 变化。
  val latestVideoStarted by rememberUpdatedState(onVideoStarted)
  // 轮询循环是长驻协程，拿不到重组后的新参数，靠它读取当前条目。
  val latestVideo by rememberUpdatedState(video)
  // 观看记录：精选内嵌播放此前完全不调用上报接口，导致「精选刷过、历史里查不到」。
  // FIX-FEATURED-HISTORY：原来只在这一条首次播满 6 秒报一次，played_time 就固定成 6 秒左右，
  // 之后再不更新——历史里这条的进度永远停在开头，看起来就是「播放记录丢了 / 进度回退」。
  // 现在改成 15 秒心跳持续上报真实进度，换片与退出前再补一报。
  var historyBvid by remember { mutableStateOf("") }
  var historyCid by remember { mutableLongStateOf(0L) }
  var historyLastPositionMs by remember { mutableLongStateOf(0L) }
  var historyLastReportAtMs by remember { mutableLongStateOf(0L) }

  // 口味回流：记录当前这条看了多久，切条/退出时结账给上层（本地口味档案）。
  val latestWatchFeedback by rememberUpdatedState(onWatchFeedback)
  var feedbackVideo by remember { mutableStateOf<VideoSummary?>(null) }
  var feedbackWatchedMs by remember { mutableLongStateOf(0L) }
  var feedbackDurationMs by remember { mutableLongStateOf(0L) }

  /** 把当前这条的观看时长交回上层——切条、退出、播放器重建都会调一次。 */
  fun settleWatchFeedback() {
    val video = feedbackVideo ?: return
    val watchedMs = feedbackWatchedMs
    val durationMs = feedbackDurationMs
    feedbackVideo = null
    feedbackWatchedMs = 0L
    feedbackDurationMs = 0L
    if (watchedMs <= 0L) return
    latestWatchFeedback(video.bvid, video.ownerMid, video.title, watchedMs, durationMs)
  }

  /**
   * 播放完成处理（FIX-FEATURED-ENDFALLBACK）。
   *
   * ENDED 回调与「到片尾但 ExoPlayer 没报 ENDED」的兜底共用这一份逻辑：
   * seek 到总时长附近时 ExoPlayer 常停在 READY 不再转 ENDED，此前就会一直停在最后一帧，
   * 观感和暂停一模一样（自动下一条永远不来）。
   */
  val handleEnded: () -> Unit = {
    when (completionBehavior) {
      FeaturedCompletionBehavior.Loop -> {
        player.seekTo(0L)
        player.play()
      }
      FeaturedCompletionBehavior.AutoNext -> latestAutoNext()
      FeaturedCompletionBehavior.Manual -> {
        pendingManualNext = true
        handle.endedPendingConfirm.value = true
      }
    }
  }
  val latestHandleEnded by rememberUpdatedState(handleEnded)
  /** 播放状态变化日志的预算（每次进页面最多这么多行）。 */
  val stateLogCounter = remember { java.util.concurrent.atomic.AtomicInteger(0) }

  DisposableEffect(player, handle) {
    handle.player = player
    // T-30：空闲（无 mediaItem / IDLE）时可被后台回收，正在播的一律不碰。
    val unregisterPlayer = AppBackgroundRelease.registerPlayer(player) {
      player.isIdleForBackgroundRelease()
    }
    onDispose {
      unregisterPlayer()
      // 退出精选时把最后一条的观看时长也结账，口味档案不缺最后一条。
      settleWatchFeedback()
      // 离开精选/回收播放器时把最后进度补报掉：播放器此时还在，能取到真实位置。
      if (historyBvid.isNotEmpty() && historyCid > 0L) {
        val exitPositionMs = runCatching { player.currentPosition }.getOrDefault(0L)
          .coerceAtLeast(historyLastPositionMs)
          .coerceAtLeast(0L)
        if (exitPositionMs >= FeaturedHistoryFlushMs) {
          playbackRepository.reportProgressInBackground(
            bvid = historyBvid,
            cid = historyCid,
            progressSeconds = (exitPositionMs / 1000L).toInt(),
          )
        }
      }
      AppBackgroundRelease.setOwnerActive(PlaybackOwners.FeaturedInline, false)
      handle.player = null
      handle.isPlayingState.value = false
      // 先解绑 Surface，避免 SurfaceView 的 buffer 跟着 player.release() 一起漏（AGENTS.md:65-66，仍走 SurfaceView）。
      runCatching { player.setVideoSurfaceView(null) }
      player.release()
    }
  }

  // 位置/时长/缓冲/播放状态：500ms 轮询，只在播放器存活期间跑。
  LaunchedEffect(player, handle) {
    // 卡顿检测（FIX-FEATURED-STALL）：playWhenReady 仍是 true、状态 READY，但进度连续不动，
    // 说明连接卡死/解码卡住。用户看到的就是「画面定住了」，和暂停没区别。这里重开当前帧兜一下。
    var lastPositionMs = -1L
    var lastMoveAtMs = SystemClock.elapsedRealtime()
    var stallHandled = false
    var endGuardTicks = 0
    var endFallbackFired = false
    while (true) {
      val nowMs = SystemClock.elapsedRealtime()
      val positionMs = player.currentPosition.coerceAtLeast(0L)
      if (player.isPlaying && player.playbackState == Player.STATE_READY && positionMs != lastPositionMs) {
        lastPositionMs = positionMs
        lastMoveAtMs = nowMs
        stallHandled = false
      } else if (
        !stallHandled &&
          player.playWhenReady &&
          player.isPlaying &&
          player.playbackState == Player.STATE_READY &&
          nowMs - lastMoveAtMs > StallDetectMs
      ) {
        stallHandled = true
        BiliLog.i(
          FeaturedInlineLogTag,
          "stall_detected pos=$positionMs buffered=${player.bufferedPercentage} " +
            "cid=${handle.resolvedCidState.value}",
        )
        // seekTo 同一位置会丢弃旧连接重新缓冲，比干等着强。
        runCatching { player.seekTo(positionMs) }
      } else if (!player.isPlaying) {
        lastMoveAtMs = nowMs
        lastPositionMs = positionMs
      }
      handle.positionState.value = positionMs
      // duration 在 seek 到末尾/重缓冲的瞬间会短暂返回 0。直接写回 0 会让上层
      // 「按步长累加」失去上界（实测出现 11:19 / 11:04 这种位置超过总时长），
      // 所以只在拿到有效值时才覆盖，保留最近一次已知时长。
      val durationNow = player.duration
      if (durationNow > 0L) {
        handle.durationState.value = durationNow
      }
      // 到片尾兜底（FIX-FEATURED-ENDFALLBACK）：seek 到 >= 总时长时 ExoPlayer 不一定报
      // STATE_ENDED，于是「播完自动下一条」永远不触发，画面停在最后一帧——和暂停一模一样。
      // 这里连续 2 秒判定「已到末尾且仍在播」就按完成行为处理一次。
      val knownDuration = handle.durationState.value
      // 只要求「有播放意图 + 不是 IDLE」：seek 到末尾时播放器通常停在 ENDED/BUFFERING，
      // 严格要求 READY 会让 ENDED 分支（listener）和兜底分支双双落空，位置就永远卡在片尾。
      if (
        knownDuration > 0L &&
          positionMs >= knownDuration - EndGuardToleranceMs &&
          player.playWhenReady &&
          player.playbackState != Player.STATE_IDLE
      ) {
        endGuardTicks += 1
        if (!endFallbackFired && endGuardTicks >= EndGuardTicks) {
          endFallbackFired = true
          BiliLog.i(
            FeaturedInlineLogTag,
            "end_fallback pos=$positionMs dur=$knownDuration behavior=$completionBehavior",
          )
          latestHandleEnded()
        }
      } else {
        endGuardTicks = 0
        // 离开末尾区域（换条/回拖）才重新武装，避免最后一条原地每 1.5 秒空转一次。
        endFallbackFired = false
      }
      handle.bufferedState.value = player.bufferedPercentage.toLong().coerceAtLeast(0L)
      handle.isPlayingState.value = player.isPlaying
      // T-30：把「这块界面是否有播放任务」同步给后台回收逻辑（有空媒体任务的播放器才会被回收）。
      // playWhenReady 也算任务：换源瞬间的 IDLE 不该被当成空闲，否则刚好撞上 onStop 会被回收重建。
      AppBackgroundRelease.setOwnerActive(
        PlaybackOwners.FeaturedInline,
        player.playWhenReady || player.playbackState != Player.STATE_IDLE || player.isPlaying,
      )
      val videoSize = player.videoSize
      handle.videoSizeState.value = IntSize(videoSize.width, videoSize.height)
      // 观看记录上报：首次播满门槛后按 15s 心跳续报真实进度，换片时补报上一条的收尾进度。
      // 挂在应用级 scope（reportProgressInBackground）上，Composable 销毁不会把请求一起取消。
      val inlineCid = handle.resolvedCidState.value
      val current = latestVideo
      val currentPositionMs = player.currentPosition.coerceAtLeast(0L)
      // 口味回流：换条先把上一条结账，再把本条设为计时对象。
      if (feedbackVideo?.bvid != current.bvid) {
        settleWatchFeedback()
        feedbackVideo = current
      }
      feedbackWatchedMs = currentPositionMs
      feedbackDurationMs = player.duration.takeIf { it > 0L } ?: 0L
      if (inlineCid > 0L && current.bvid.isNotEmpty()) {
        val now = SystemClock.elapsedRealtime()
        if (current.bvid != historyBvid || inlineCid != historyCid) {
          // 换片：先把上一条的最后进度补报掉，再切到新条目。
          if (historyBvid.isNotEmpty() && historyCid > 0L &&
            historyLastPositionMs >= FeaturedHistoryFlushMs
          ) {
            playbackRepository.reportProgressInBackground(
              bvid = historyBvid,
              cid = historyCid,
              progressSeconds = (historyLastPositionMs / 1000L).toInt(),
            )
          }
          historyBvid = current.bvid
          historyCid = inlineCid
          historyLastPositionMs = currentPositionMs
          historyLastReportAtMs = 0L
        } else {
          historyLastPositionMs = currentPositionMs
          val due = historyLastReportAtMs == 0L ||
            now - historyLastReportAtMs >= FeaturedHistoryHeartbeatMs
          if (currentPositionMs >= FeaturedHistoryReportMs && due) {
            historyLastReportAtMs = now
            playbackRepository.reportProgressInBackground(
              bvid = current.bvid,
              cid = inlineCid,
              progressSeconds = (currentPositionMs / 1000L).toInt(),
            )
            playbackRepository.saveProgressInBackground(
              bvid = current.bvid,
              cid = inlineCid,
              positionMs = currentPositionMs,
              durationMs = player.duration.takeIf { it > 0L } ?: 0L,
            )
          }
        }
      }
      delay(PlayerProgressPollMs)
    }
  }

  DisposableEffect(player, completionBehavior) {
    val listener = object : Player.Listener {
      override fun onRenderedFirstFrame() {
        latestVideoStarted()
      }

      /**
       * FIX-FEATURED-AUTOPAUSE 的证据位：任何一次「playWhenReady 变 false」都记下
       * ExoPlayer 给的原因码 + 当时状态。下次再莫名暂停，看这一行就知道是用户请求、
       * 音频焦点、播放结束，还是应用自己调的 pause。
       */
      override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (playWhenReady) return
        BiliLog.i(
          FeaturedInlineLogTag,
          "pause_observed reason=${pauseReasonName(reason)} state=${player.playbackState} " +
            "pos=${player.currentPosition} dur=${player.duration} userPaused=${handle.userPaused}",
        )
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        if (stateLogCounter.getAndIncrement() < StateLogLimit) {
          BiliLog.i(
            FeaturedInlineLogTag,
            "state_changed state=$playbackState playWhenReady=${player.playWhenReady} " +
              "pos=${player.currentPosition} dur=${player.duration}",
          )
        }
        if (playbackState != Player.STATE_ENDED) {
          return
        }
        latestHandleEnded()
      }
    }
    player.addListener(listener)
    onDispose { player.removeListener(listener) }
  }

  // 手动模式：播完后收到确认键（manualNextToken 递增）才切下一条。
  LaunchedEffect(manualNextToken) {
    if (manualNextToken > 0 && pendingManualNext && completionBehavior == FeaturedCompletionBehavior.Manual) {
      pendingManualNext = false
      handle.endedPendingConfirm.value = false
      latestAutoNext()
    }
  }

  LaunchedEffect(player, video.bvid, codecPreference, qualityPreference, qualityOverrideId, episodeCidOverride) {
    // vc151：换清晰度同一条片不能跳回 0 秒；换片或换分 P 才重置进度与手动确认状态。
    // UIUX-02：episodeCidOverride 变化 = 选了另一个分 P，按换片处理（从 0 秒开始），不动取流参数。
    val sameVideo = loadedBvid == video.bvid && loadedCid == episodeCidOverride
    // FIX-FEATURED-RESUME-PROGRESS（2026-11-24）：切走再回来要回到上次位置。
    // 旧写法换片一律 0L，且 getPlaybackInfo 硬编码 forceStartPosition=true 覆盖一切，
    // 于是「看了半小时、切下一条再返回」永远从 0 开始，进度条也不动。
    // 现在换片先从本地 ProgressStore 读该 bvid/cid 的已存进度（写盘由 4s 门槛+15s 心跳负责）。
    val savedProgressMs =
      if (!sameVideo && episodeCidOverride <= 0L) {
        runCatching {
          val cid = video.cid.takeIf { it > 0L }
            ?: resolvedCidCache[video.bvid]?.takeIf { it > 0L }
            ?: playbackRepository.resolveCid(video.bvid).takeIf { it > 0L }?.also {
              resolvedCidCache[video.bvid] = it
            }
            ?: 0L
          if (cid > 0L) playbackRepository.getSavedProgress(video.bvid, cid)?.positionMs ?: 0L else 0L
        }.getOrDefault(0L).coerceAtLeast(0L)
      } else 0L
    val resumePositionMs =
      if (sameVideo) player.currentPosition.coerceAtLeast(0L) else savedProgressMs
    // 取证：每次装载都留一行，事后能确认「暂停前是否发生了换片/重建」。
    BiliLog.i(
      FeaturedInlineLogTag,
      "load_start bvid=${video.bvid} same=$sameVideo userPaused=${handle.userPaused} " +
        "generation=$releaseGeneration pos=$resumePositionMs",
    )
    if (!sameVideo) {
      pendingManualNext = false
      handle.endedPendingConfirm.value = false
      handle.resolvedCidState.value = 0L
      handle.infoState.value = null
      // 换片先清掉上一条的时长：否则新片刚加载的几百毫秒里，拖进度会拿旧时长当上界。
      handle.durationState.value = 0L
    }
    // 换片不清空播放器、不 stop()：旧片暂停后 last frame 留在 SurfaceView 上，
    // 等新源 onRenderedFirstFrame 才换画面，避免 stop()+clearMediaItems() 把 surface 清成黑帧（切条黑闪）。
    if (player.isPlaying) {
      player.pause()
    }
    onStateText("")
    // FIX-FEATURED-LOADRETRY：上面那句 pause 之后，只要下面任何一步失败就 return，
    // 播放器会永久停在暂停态——表现正是「什么都没做，播着播着卡成暂停」（自动下一条、
    // 或切条取流失败时都会踩）。现在整段「解析 cid → 取流 → 建源」包进重试，
    // 仍失败就自动跳下一条，不把人按在暂停画面上。
    var lastError = ""
    var prepared = false
    for (attempt in 1..LoadMaxAttempts) {
      if (!isActive) return@LaunchedEffect
      // UIUX-02：内容入口选了分 P 就用该 cid；否则沿用推荐流的 cid / 按 bvid 解析。
      // 取流参数（qn/codec/mcdn 回退）一字不动，只换 cid。
      val inlineCid = episodeCidOverride.takeIf { it > 0L }
        ?: video.cid.takeIf { cid -> cid > 0L }
        ?: resolvedCidCache[video.bvid]?.takeIf { it > 0L }
        ?: (runCatching { playbackRepository.resolveCid(video.bvid) }.getOrNull() ?: 0L)
            .also { if (it > 0L) resolvedCidCache[video.bvid] = it }
      if (inlineCid <= 0L) {
        lastError = InlineMissingCidMessage
      } else {
        handle.resolvedCidState.value = inlineCid
        latestCidResolved(inlineCid)
        val info = runCatching {
          playbackRepository.getPlaybackInfo(
            request = video.toInlinePlaybackRequest(cid = inlineCid).copy(
              preferredQualityId = qualityOverrideId,
              startPositionMs = resumePositionMs,
              forceStartPosition = !sameVideo && savedProgressMs > 0L,
            ),
            codecPreference = codecPreference,
            qualityPreference = qualityPreference,
          )
        }.getOrNull()
        if (info == null) {
          lastError = InlineLoadFailedMessage
        } else {
          val mediaSource = runCatching {
            DashMediaSource.Factory(
              DefaultDataSource.Factory(
                context,
                BiliMediaDataSourceFactory(
                  client = playbackHttpClient,
                  headers = info.headers,
                ).create(),
              ),
            ).createMediaSource(buildDashMediaItem(info))
          }.getOrNull()
          if (mediaSource == null) {
            lastError = InlineSourceFailedMessage
          } else {
            player.setMediaSource(mediaSource)
            if (resumePositionMs > 0L) {
              player.seekTo(resumePositionMs)
            }
            player.prepare()
            // 换片是「重新开始看这一条」，用户上一次的暂停意图不该延续过来。
            handle.userPaused = false
            player.play()
            handle.infoState.value = info
            loadedBvid = video.bvid
            loadedCid = episodeCidOverride
            onStateText(info.selectedQuality.description)
            handle.autoSkipCount = 0
            prepared = true
            break
          }
        }
      }
      if (attempt < LoadMaxAttempts) {
        BiliLog.i(
          FeaturedInlineLogTag,
          "load_retry bvid=${video.bvid} attempt=$attempt/$LoadMaxAttempts err=$lastError",
        )
        delay(LoadRetryDelayMs * attempt)
      }
    }
    if (!prepared) {
      BiliLog.i(
        FeaturedInlineLogTag,
        "load_failed bvid=${video.bvid} err=$lastError autoSkip=${handle.autoSkipCount}",
      )
      // 连环失败（网络整体挂了）时最多连跳两条，避免把整个列表刷没还不吭声。
      if (handle.autoSkipCount < AutoSkipMax) {
        handle.autoSkipCount += 1
        onStateText("$lastError · 已跳过")
        delay(AutoSkipDelayMs)
        if (isActive) latestAutoNext()
      } else {
        onStateText("$lastError · 上下键换一条")
      }
    }
  }

  // 画面：SurfaceView 直接铺满上层给的尺寸（F4 起整屏铺满；上层在非 16:9 时按片源比例给尺寸）。
  // 这里不再画任何底板色，避免再出现一圈纯黑幕布。
  Box(modifier = Modifier.fillMaxSize()) {
    AndroidView(
      factory = { viewContext ->
        SurfaceView(viewContext).also { view -> player.setVideoSurfaceView(view) }
      },
      modifier = Modifier.fillMaxSize(),
    )
  }
}

/** 精选页内嵌播放用：不续播历史进度，点进去从 0 开始（刷抖音手感）。 */
private const val InlineMissingCidMessage = "无法解析该视频 cid"

/** 取流/建源失败的用户侧提示（原来取流失败只把异常文字塞进提示行，画面停在暂停态）。 */
private const val InlineLoadFailedMessage = "取流失败"
private const val InlineSourceFailedMessage = "媒体源创建失败"

/** 单条视频的装载重试次数与退避基数（第 n 次失败后等 n × 1.2 秒）。 */
private const val LoadMaxAttempts = 3
private const val LoadRetryDelayMs = 1_200L

/** 重试全失败后的自动跳过：延迟与本次进页面的上限。 */
private const val AutoSkipDelayMs = 1_500L
private const val AutoSkipMax = 2

/** 卡顿判定：播放中进度连续这么久不动就重开当前帧。 */
private const val StallDetectMs = 8_000L

/** 到片尾兜底：位置进这段容差、且连续这么多拍（× 500ms）仍有播放意图，就按播完处理。 */
private const val EndGuardToleranceMs = 1_200L
private const val EndGuardTicks = 3

/** 播放状态变化日志上限。 */
private const val StateLogLimit = 30

/** 位置轮询间隔：与全屏播放器的进度刷新节拍一致（BiliMotion.PlayerProgressUpdateMs）。 */
private const val PlayerProgressPollMs = 500L

/** 精选刷片计入观看记录的门槛：播满 4 秒才上报，对齐 B 站「看过」的口径（原来 6 秒，快刷的片会整条漏记）。 */
private const val FeaturedHistoryReportMs = 4_000L

/** 观看记录心跳：每 15 秒用真实进度覆盖一次，避免历史里的进度停在第一次上报的位置。 */
private const val FeaturedHistoryHeartbeatMs = 15_000L

/** 换片/退出时的补报门槛：不足这个时长的不写，防止快速划过污染历史。 */
private const val FeaturedHistoryFlushMs = 3_000L

/** 精选内嵌播放器的日志标签（暂停归因、自愈都打在这里）。 */
private const val FeaturedInlineLogTag = "BiliTVNative:Featured"

/** 把 ExoPlayer 的暂停原因码翻成可读名，日志里一眼能分辨是谁按的。 */
private fun pauseReasonName(reason: Int): String {
  return when (reason) {
    Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "user_request"
    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "audio_focus_loss"
    Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> "end_of_media_item"
    Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "remote"
    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "audio_becoming_noisy"
    else -> "other($reason)"
  }
}

private fun VideoSummary.toInlinePlaybackRequest(cid: Long): PlaybackRequest {
  return PlaybackRequest(
    bvid = bvid,
    cid = cid,
    title = title,
    ownerName = ownerName,
    ownerFace = ownerFace,
    ownerMid = ownerMid,
    viewCount = view,
    danmakuCount = danmaku,
    pubdate = pubdate,
  )
}
