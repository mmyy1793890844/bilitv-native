package com.kirin.bilitv.ui.featured

import android.os.SystemClock
import android.util.Log
import android.view.SurfaceView
import android.view.TextureView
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
  // 诊断：起播耗时（prepare → 首帧）。仅 logcat，无可见行为。
  var lastPrepareAtMs by remember { mutableLongStateOf(0L) }
  val latestAutoNext by rememberUpdatedState(onAutoNext)
  val latestCidResolved by rememberUpdatedState(onCidResolved)
  // 首帧回调：首进 / Loop 重播 / 自动切条 / 从设置返回同 bvid 都靠它触发信息层，不依赖 bvid 变化。
  val latestVideoStarted by rememberUpdatedState(onVideoStarted)

  DisposableEffect(player, handle) {
    handle.player = player
    // T-30：空闲（无 mediaItem / IDLE）时可被后台回收，正在播的一律不碰。
    val unregisterPlayer = AppBackgroundRelease.registerPlayer(player) {
      player.isIdleForBackgroundRelease()
    }
    onDispose {
      unregisterPlayer()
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
    while (true) {
      handle.positionState.value = player.currentPosition.coerceAtLeast(0L)
      handle.durationState.value = player.duration.coerceAtLeast(0L)
      handle.bufferedState.value = player.bufferedPercentage.toLong().coerceAtLeast(0L)
      handle.isPlayingState.value = player.isPlaying
      // T-30：把「这块界面是否有播放任务」同步给后台回收逻辑（有空媒体任务的播放器才会被回收）。
      AppBackgroundRelease.setOwnerActive(
        PlaybackOwners.FeaturedInline,
        player.playbackState != Player.STATE_IDLE || player.isPlaying,
      )
      val videoSize = player.videoSize
      handle.videoSizeState.value = IntSize(videoSize.width, videoSize.height)
      delay(PlayerProgressPollMs)
    }
  }

  DisposableEffect(player, completionBehavior) {
    val listener = object : Player.Listener {
      override fun onRenderedFirstFrame() {
        if (DiagPlayerLogs) {
          val now = SystemClock.elapsedRealtime()
          Log.i(
            DiagPlayerLogTag,
            "firstFrame t=$now ms sincePrepare=${now - lastPrepareAtMs} ms",
          )
        }
        latestVideoStarted()
      }

      override fun onIsPlayingChanged(playing: Boolean) {
        if (DiagPlayerLogs) {
          Log.i(DiagPlayerLogTag, "isPlaying=$playing t=${SystemClock.elapsedRealtime()} ms")
        }
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        if (DiagPlayerLogs) {
          Log.i(
            DiagPlayerLogTag,
            "state=$playbackState t=${SystemClock.elapsedRealtime()} ms",
          )
        }
        if (playbackState != Player.STATE_ENDED) {
          return
        }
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

  LaunchedEffect(player, video.bvid, codecPreference, qualityPreference, qualityOverrideId) {
    // vc151：换清晰度同一条片不能跳回 0 秒；换片才重置进度与手动确认状态。
    val sameVideo = loadedBvid == video.bvid
    val resumePositionMs = if (sameVideo) player.currentPosition.coerceAtLeast(0L) else 0L
    if (!sameVideo) {
      pendingManualNext = false
      handle.endedPendingConfirm.value = false
      handle.resolvedCidState.value = 0L
      handle.infoState.value = null
    }
    // 换片不清空播放器、不 stop()：旧片暂停后 last frame 留在 SurfaceView 上，
    // 等新源 onRenderedFirstFrame 才换画面，避免 stop()+clearMediaItems() 把 surface 清成黑帧（切条黑闪）。
    if (player.isPlaying) {
      player.pause()
    }
    onStateText("")
    // 推荐流（fresh_idx）不保证带 cid；缺 cid 时先按 bvid 解析，否则 playurl 会报 -400 请求错误。
    val inlineCid = video.cid.takeIf { cid -> cid > 0L } ?: playbackRepository.resolveCid(video.bvid)
    if (inlineCid <= 0L) {
      onStateText(InlineMissingCidMessage)
      return@LaunchedEffect
    }
    handle.resolvedCidState.value = inlineCid
    latestCidResolved(inlineCid)
    val info = runCatching {
      playbackRepository.getPlaybackInfo(
        request = video.toInlinePlaybackRequest(cid = inlineCid).copy(
          preferredQualityId = qualityOverrideId,
          startPositionMs = 0L,
          forceStartPosition = true,
        ),
        codecPreference = codecPreference,
        qualityPreference = qualityPreference,
      )
    }.getOrElse { error ->
      onStateText(error.message.orEmpty())
      return@LaunchedEffect
    }
    val mediaSource = DashMediaSource.Factory(
      DefaultDataSource.Factory(
        context,
        BiliMediaDataSourceFactory(
          client = playbackHttpClient,
          headers = info.headers,
        ).create(),
      ),
    ).createMediaSource(buildDashMediaItem(info))
    player.setMediaSource(mediaSource)
    if (resumePositionMs > 0L) {
      player.seekTo(resumePositionMs)
    }
    lastPrepareAtMs = SystemClock.elapsedRealtime()
    if (DiagPlayerLogs) {
      Log.i(DiagPlayerLogTag, "prepare bvid=${video.bvid} q=${info.selectedQuality.description} t=$lastPrepareAtMs ms")
    }
    player.prepare()
    player.play()
    handle.infoState.value = info
    loadedBvid = video.bvid
    onStateText(info.selectedQuality.description)
  }

  // 画面：SurfaceView 直接铺满上层给的尺寸（F4 起整屏铺满；上层在非 16:9 时按片源比例给尺寸）。
  // 这里不再画任何底板色，避免再出现一圈纯黑幕布。
  Box(modifier = Modifier.fillMaxSize()) {
    AndroidView(
      factory = { viewContext ->
        if (DiagUseTextureView) {
          TextureView(viewContext).also { view -> player.setVideoTextureView(view) }
        } else {
          SurfaceView(viewContext).also { view -> player.setVideoSurfaceView(view) }
        }
      },
      modifier = Modifier.fillMaxSize(),
    )
  }
}

/** 精选页内嵌播放用：不续播历史进度，点进去从 0 开始（刷抖音手感）。 */
private const val InlineMissingCidMessage = "无法解析该视频 cid"

/** 位置轮询间隔：与全屏播放器的进度刷新节拍一致（BiliMotion.PlayerProgressUpdateMs）。 */
private const val PlayerProgressPollMs = 500L

/** 临时诊断开关：仅用于截图取证（screencap 抓不到 SurfaceView 硬件层）。产品默认 false。 */
private const val DiagUseTextureView = false

/**
 * 播放链路诊断日志（F4 取证用）：起播耗时 / 状态机 / isPlaying 翻转。
 * 只进 logcat，不画 HUD、不改播放行为；交付包置 false。
 */
private const val DiagPlayerLogs = false
private const val DiagPlayerLogTag = "FeaturedPlayerDiag"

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
