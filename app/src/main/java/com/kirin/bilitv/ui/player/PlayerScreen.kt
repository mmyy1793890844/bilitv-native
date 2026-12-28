package com.kirin.bilitv.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kirin.bilitv.R
import com.kirin.bilitv.core.app.AppBackgroundRelease
import com.kirin.bilitv.core.app.PlaybackOwners
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.model.isWatchCompleted
import com.kirin.bilitv.core.model.shouldAdvanceToNextHistoryEpisode
import com.kirin.bilitv.core.network.VideoRepository
import com.kirin.bilitv.core.player.AirJumpSegment
import com.kirin.bilitv.core.player.BiliMediaDataSourceFactory
import com.kirin.bilitv.core.player.DanmakuEntry
import com.kirin.bilitv.core.player.DanmakuSettings
import com.kirin.bilitv.core.player.DanmakuSettingsStore
import com.kirin.bilitv.core.player.PlaybackInfo
import com.kirin.bilitv.core.player.PlaybackCodecPreference
import com.kirin.bilitv.core.player.PlaybackQualityPreference
import com.kirin.bilitv.core.player.PlaybackRepository
import com.kirin.bilitv.core.player.PlaybackRequest
import com.kirin.bilitv.core.player.PlaybackTrack
import com.kirin.bilitv.core.player.PlayerComment
import com.kirin.bilitv.core.player.VideoshotData
import com.kirin.bilitv.core.settings.PlaybackAutoPlayMode
import com.kirin.bilitv.core.player.withPlaybackEpisode
import com.kirin.bilitv.core.player.createTvPlaybackLoadControl
import com.kirin.bilitv.core.social.VideoInteractionRepository
import com.kirin.bilitv.ui.common.ClockOverlay
import com.kirin.bilitv.ui.common.FeedStatusScreen
import com.kirin.bilitv.ui.common.currentClockMinuteKey
import com.kirin.bilitv.ui.common.currentClockText
import com.kirin.bilitv.ui.glass.biliLiquidGlassSurface
import com.kirin.bilitv.ui.i18n.LocalChineseTextConverter
import com.kirin.bilitv.ui.input.InteractionMode
import com.kirin.bilitv.ui.input.LocalInteractionMode
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliMotion
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import okhttp3.OkHttpClient
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.coroutines.resume

@Composable
fun PlayerScreen(
  request: PlaybackRequest,
  videoRepository: VideoRepository,
  playbackRepository: PlaybackRepository,
  interactionRepository: VideoInteractionRepository,
  danmakuSettingsStore: DanmakuSettingsStore,
  playbackHttpClient: OkHttpClient,
  playbackCodecPreference: PlaybackCodecPreference,
  playbackQualityPreference: PlaybackQualityPreference,
  seekPreviewSpritesEnabled: Boolean,
  airJumpAssistantEnabled: Boolean,
  confirmPlaybackExit: Boolean,
  autoPlayMode: PlaybackAutoPlayMode,
  completionCountdownSeconds: Int,
  autoReturnHomeOnCompletion: Boolean,
  showClock: Boolean,
  showMiniProgressBar: Boolean,
  captureExitFrame: Boolean = false,
  onExitFrameReady: (ImageBitmap?) -> Unit = {},
  onPlaybackRequestChanged: (PlaybackRequest) -> Unit = {},
  onBack: () -> Unit,
) {
  val context = LocalContext.current
  val activity = remember(context) { context.findActivity() }
  val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
  val rootView = LocalView.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val coroutineScope = rememberCoroutineScope()
  val performancePolicy = LocalBiliPerformancePolicy.current
  val interactionMode = LocalInteractionMode.current
  val touchMode = interactionMode == InteractionMode.Touch
  val textConverter = LocalChineseTextConverter.current
  val showClockState = rememberUpdatedState(showClock)
  val latestOnPlaybackRequestChanged = rememberUpdatedState(onPlaybackRequestChanged)
  val playerLoadStateHolder = remember(request, playbackRepository) {
    PlayerLoadStateHolder(
      initialRequest = request,
      playbackRepository = playbackRepository,
    )
  }
  val loadViewState = playerLoadStateHolder.viewState
  val activeRequest = loadViewState.activeRequest
  val displayRequest = loadViewState.displayRequest
  val playerState = loadViewState.screenState
  val metadata = loadViewState.metadata
  val selectedQuality = loadViewState.selectedQuality
  val loadRetryToken = loadViewState.retryToken
  val playerSidePanelStateHolder = remember { PlayerSidePanelStateHolder() }
  val sidePanelState = playerSidePanelStateHolder.viewState
  val sidePanelVideos = sidePanelState.videos
  val sidePanelLoading = sidePanelState.loading
  val upVideoOrder = sidePanelState.upVideoOrder
  val upFollowed = sidePanelState.upFollowed
  val upFollowLoading = sidePanelState.upFollowLoading
  var comments by remember { mutableStateOf<List<PlayerComment>>(emptyList()) }
  var commentsLoading by remember { mutableStateOf(false) }
  var commentsLoadJob by remember { mutableStateOf<Job?>(null) }
  var commentsLoadToken by remember { mutableLongStateOf(0L) }
  var commentsAid by remember { mutableLongStateOf(0L) }
  var showUnfollowConfirm by remember { mutableStateOf(false) }
  var unfollowConfirmFocusedConfirm by remember { mutableStateOf(false) }
  var onlineCountText by remember { mutableStateOf("") }
  var onlineCountRequestJob by remember { mutableStateOf<Job?>(null) }
  var onlineCountRequestToken by remember { mutableLongStateOf(0L) }
  var nextOnlineCountRefreshAtMs by remember { mutableLongStateOf(0L) }
  var clockText by remember { mutableStateOf(currentClockText()) }
  var clockMinuteKey by remember { mutableLongStateOf(currentClockMinuteKey()) }
  var currentCodecText by remember { mutableStateOf("") }
  var danmakuEntries by remember { mutableStateOf<List<DanmakuEntry>>(emptyList()) }
  var videoshotData by remember { mutableStateOf<VideoshotData?>(null) }
  var videoshotSprites by remember { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }
  var airJumpSegments by remember { mutableStateOf<List<AirJumpSegment>>(emptyList()) }
  var warnedAirJumpIds by remember { mutableStateOf(emptySet<String>()) }
  var skippedAirJumpIds by remember { mutableStateOf(emptySet<String>()) }
  var lastAirJumpPositionMs by remember { mutableLongStateOf(0L) }
  var controlsVisible by remember { mutableStateOf(false) }
  // 控件层每次重新亮起或发生交互时刷新单调时钟与 tick，自动隐藏按「最后一次操作后 4000ms」计时；
  // 避免左右移动焦点时只改 focusedControl、不重启旧协程，导致 4s 到点仍把正在操作的控制栏收掉。
  var controlsTick by remember { mutableIntStateOf(0) }
  var controlsShownAtMs by remember { mutableLongStateOf(0L) }
  val overlayFocusStateHolder = remember { PlayerOverlayFocusStateHolder() }
  var progressFocused by overlayFocusStateHolder.progressFocusedState
  var focusedControl by overlayFocusStateHolder.focusedControlState
  var activePanel by remember { mutableStateOf(PlayerPanel.None) }
  var focusedPanelIndex by overlayFocusStateHolder.focusedPanelIndexState
  val storedDanmakuSettings by danmakuSettingsStore.settings.collectAsState(initial = DanmakuSettings())
  var danmakuSettings by remember { mutableStateOf(DanmakuSettings()) }
  var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
  var previewPositionMs by remember { mutableStateOf<Long?>(null) }
  val touchGestureStateHolder = remember { PlayerTouchGestureStateHolder() }
  var touchSeekActive by touchGestureStateHolder.seekActiveState
  var touchGestureSeekActive by touchGestureStateHolder.gestureSeekActiveState
  var touchGestureSeekDeltaMs by touchGestureStateHolder.gestureSeekDeltaMsState
  var touchGestureFeedback by touchGestureStateHolder.feedbackState
  val playbackPositionState = remember { mutableLongStateOf(0L) }
  val playbackDurationState = remember { mutableLongStateOf(0L) }
  val playbackBufferedPercentageState = remember { mutableLongStateOf(0L) }
  var danmakuSyncToken by remember { mutableLongStateOf(0L) }
  // 左右键长按加速：单按 10s 级别，按住最多 ×16；片长越长基础步长越大。
  val seekAccelerator = remember { SeekAccelerator() }
  // 加速诊断计数：只在本次播放的头几条打日志。
  var seekLogCount by remember { mutableIntStateOf(0) }
  var playbackPaused by remember { mutableStateOf(false) }
  // UIUX-01：用户主动点/按「播放」时，控件层保留到 4s 自动隐藏（与精选信息层同一反馈语言）。
  var keepControlsOnNextPlay by remember { mutableStateOf(false) }
  var playerActuallyPlaying by remember { mutableStateOf(false) }
  var lastPlaybackExitBackPressMs by remember { mutableLongStateOf(0L) }
  var playbackExitConfirmToast by remember { mutableStateOf<Toast?>(null) }
  var playbackCompletionToast by remember { mutableStateOf<Toast?>(null) }
  var completionPrompt by remember { mutableStateOf<PlayerCompletionPrompt?>(null) }
  // 片尾提前提示：target 在播放中提前解析（下一集/下一部/循环/回首页），剩余 lead 秒时显示；
  // 取消后本集播完不再自动切走，只有拖回更早位置才会重新武装。
  var completionTarget by remember { mutableStateOf<PlayerCompletionPrompt?>(null) }
  var completionCanceledForEnd by remember { mutableStateOf(false) }
  var completionPromptFocusPrimary by remember { mutableStateOf(true) }
  val completionLeadSecondsState = rememberUpdatedState(completionCountdownSeconds.coerceIn(5, 15))
  val completionAutoPlayModeState = rememberUpdatedState(autoPlayMode)
  val completionAutoReturnHomeState = rememberUpdatedState(autoReturnHomeOnCompletion)
  var playerExitJob by remember { mutableStateOf<Job?>(null) }
  val playerCompletionCoordinator = remember { PlayerCompletionCoordinator() }
  val completionReported = playerCompletionCoordinator.reported
  val controlsFocusRequester = remember { FocusRequester() }
  val player = remember {
    // A2/A8：编解码回退打开（H.265 硬解失败时降级出画，不报 Source error）；
    // 用 media3 自带的 setWakeMode 保屏，去掉手写 SCREEN_BRIGHT_WAKE_LOCK（长播省电/不烧屏）；
    // A4：4K 长 GOP 用 CLOSEST_SYNC seek，不用 EXACT。
    // 2026-12-27：DefaultRenderersFactory 默认用 DEFAULT_AUDIO_CAPABILITIES（只支持 PCM），
    // 即使选了杜比 E-AC-3 音轨也只能 PCM 解码，无法 HDMI 直通到电视/回音壁触发杜比。
    // 改用系统上报的 AudioCapabilities（按 HDMI EDID 探测 AC3/EAC3 等直通格式）。
    val renderersFactory = object : DefaultRenderersFactory(context) {
      override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
      ): AudioSink? {
        val audioCapabilities = AudioCapabilities.getCapabilities(context)
        return DefaultAudioSink.Builder(context)
          .setEnableFloatOutput(enableFloatOutput)
          .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
          .setAudioCapabilities(audioCapabilities)
          .build()
      }
    }
      .setEnableDecoderFallback(true)
      .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
    val audioCapabilitiesForLog = AudioCapabilities.getCapabilities(context)
    Log.i(
      "BiliTVNative:Playback",
      "audio output capabilities=$audioCapabilitiesForLog " +
        "ac3Passthrough=${audioCapabilitiesForLog.supportsEncoding(C.ENCODING_AC3)} " +
        "eac3Passthrough=${audioCapabilitiesForLog.supportsEncoding(C.ENCODING_E_AC3)}",
    )
    ExoPlayer.Builder(context)
      .setRenderersFactory(renderersFactory)
      .setLoadControl(createTvPlaybackLoadControl())
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(C.USAGE_MEDIA)
          .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
          .build(),
        true,
      )
      .setWakeMode(C.WAKE_MODE_LOCAL)
      .build()
      .apply { setSeekParameters(SeekParameters.CLOSEST_SYNC) }
  }
  var playerView by remember { mutableStateOf<PlayerView?>(null) }
  // A8：保屏已交给 player.setWakeMode(C.WAKE_MODE_LOCAL)，手写 WakeLock 下线（字段保留为 null 兼容既有调用点）。
  val playbackWakeLock: PowerManager.WakeLock? = null
  // vc149：点赞/投币/收藏三连状态机（真实账号行为，失败必有提示）。
  val tripleActions = remember(interactionRepository) {
    PlayerTripleActions(
      context = context,
      scope = coroutineScope,
      repository = interactionRepository,
      isPlaying = { player.isPlaying },
      pausePlayback = { player.pause() },
      resumePlayback = { player.play() },
    )
  }
  LaunchedEffect(displayRequest.bvid) {
    tripleActions.sync(displayRequest.bvid)
  }
  DisposableEffect(tripleActions) {
    onDispose { tripleActions.dispose() }
  }

  fun checkpointPlaybackSession(positionMs: Long) {
    val loadState = playerLoadStateHolder.viewState
    if (loadState.screenState !is PlayerScreenState.Ready) return

    latestOnPlaybackRequestChanged.value(
      loadState.displayRequest.copy(
        startPositionMs = positionMs.coerceAtLeast(0L),
        preferredQualityId = loadState.selectedQuality?.id ?: loadState.activeRequest.preferredQualityId,
        forceStartPosition = true,
        advanceToNextHistoryEpisode = false,
      ),
    )
  }

  LaunchedEffect(storedDanmakuSettings) {
    danmakuSettings = storedDanmakuSettings
  }

  // FIX-BG-PAUSE：全屏播放页此前只有 setOwnerActive、没有 registerPlayer，
  // 于是 AppBackgroundRelease.pauseForBackground() 遍历不到这个播放器 ——
  // 切到别的应用后视频还在后台放。这里补上注册（isIdle 恒 false：全屏播放器不参与回收，
  // 只借后台暂停通道停住它）。
  DisposableEffect(player) {
    val unregister = AppBackgroundRelease.registerPlayer(player) { false }
    onDispose { unregister() }
  }

  DisposableEffect(Unit) {
    // T-30：播放页整段都算「有播放任务」，退后台不回收（避免打断正在播的点播）。
    AppBackgroundRelease.setOwnerActive(PlaybackOwners.PlayerScreen, true)
    onDispose {
      AppBackgroundRelease.setOwnerActive(PlaybackOwners.PlayerScreen, false)
      playerCompletionCoordinator.dispose()
      onlineCountRequestJob?.cancel()
      onlineCountRequestJob = null
      commentsLoadJob?.cancel()
      commentsLoadJob = null
      playerExitJob?.cancel()
      playbackExitConfirmToast?.cancel()
      playbackCompletionToast?.cancel()
    }
  }

  fun showPlaybackExitConfirmToast() {
    playbackExitConfirmToast?.cancel()
    playbackExitConfirmToast = Toast.makeText(context, context.getString(R.string.player_exit_confirm_toast), Toast.LENGTH_SHORT).also { toast ->
      toast.show()
    }
  }

  fun cancelPlaybackExitConfirmToast() {
    playbackExitConfirmToast?.cancel()
    playbackExitConfirmToast = null
  }

  fun showPlaybackCompletionToast(message: String) {
    playbackExitConfirmToast?.cancel()
    playbackCompletionToast?.cancel()
    playbackCompletionToast = Toast.makeText(context, message, Toast.LENGTH_LONG).also { toast ->
      toast.show()
    }
  }

  fun cancelPlaybackCompletionToast() {
    playbackCompletionToast?.cancel()
    playbackCompletionToast = null
  }

  fun cancelPendingCompletionAction() {
    playerCompletionCoordinator.cancelPendingAction()
    completionPrompt = null
    cancelPlaybackCompletionToast()
  }

  /** 用户主动取消当前倒计时卡片：片尾前取消会把「本集不自动切走」记住到播放结束。 */
  fun cancelCompletionPromptByUser() {
    val wasPreEnd = !playerCompletionCoordinator.reported
    playerCompletionCoordinator.cancelPendingAction()
    completionPrompt = null
    cancelPlaybackCompletionToast()
    if (wasPreEnd) {
      completionCanceledForEnd = true
      completionPromptFocusPrimary = true
      Log.i(PlayerCompletionLogTag, "Pre-end completion prompt canceled by user")
    } else {
      Log.i(PlayerCompletionLogTag, "Post-end completion prompt canceled by user")
    }
  }

  /**
   * 片尾提前提示唯一入口（由进度轮询每 200ms/500ms 调用）：
   * 距片尾 lead 秒时显示右下角小卡，倒计时直接由播放进度换算，暂停/倍速/拖动进度都不会跑偏。
   */
  fun updatePreEndCompletionPrompt(positionMs: Long, durationMs: Long) {
    if (playerCompletionCoordinator.reported) return
    if (playerState !is PlayerScreenState.Ready) {
      if (completionPrompt != null) completionPrompt = null
      return
    }
    val leadSeconds = completionLeadSecondsState.value
    val leadMs = leadSeconds * 1_000L
    val remainingMs = durationMs - positionMs
    if (remainingMs <= 0L) return
    if (remainingMs > leadMs + 2_000L) {
      if (completionCanceledForEnd) {
        completionCanceledForEnd = false
        Log.i(PlayerCompletionLogTag, "Pre-end completion prompt re-armed after seek back remainingMs=$remainingMs")
      }
      if (completionPrompt != null) completionPrompt = null
      return
    }
    if (completionCanceledForEnd || completionAutoPlayModeState.value == PlaybackAutoPlayMode.Stop) {
      if (completionPrompt != null) completionPrompt = null
      return
    }
    val target = completionTarget
    if (target == null) {
      if (completionPrompt != null) completionPrompt = null
      return
    }
    val blocked = activePanel != PlayerPanel.None ||
      previewPositionMs != null ||
      showUnfollowConfirm ||
      tripleActions.menuVisible ||
      touchSeekActive
    if (blocked) {
      if (completionPrompt != null) completionPrompt = null
      return
    }
    if (remainingMs > leadMs) {
      if (completionPrompt != null) completionPrompt = null
      return
    }
    val seconds = ((remainingMs + 999L) / 1_000L).toInt().coerceIn(1, leadSeconds)
    val nextPrompt = target.copy(secondsRemaining = seconds)
    if (completionPrompt == null) {
      completionPromptFocusPrimary = true
      Log.i(
        PlayerCompletionLogTag,
        "Pre-end completion prompt shown kind=${nextPrompt.kind} title=${nextPrompt.title} remainingMs=$remainingMs seconds=$seconds",
      )
    }
    if (completionPrompt != nextPrompt) {
      completionPrompt = nextPrompt
    }
  }

  fun resetOnlineCountPolling() {
    if (onlineCountText.isNotEmpty() || onlineCountRequestJob != null || nextOnlineCountRefreshAtMs != 0L) {
      onlineCountRequestJob?.cancel()
      onlineCountRequestJob = null
      onlineCountRequestToken += 1L
      nextOnlineCountRefreshAtMs = 0L
      onlineCountText = ""
    }
  }

  fun acquirePlaybackWakeLock() {
    runCatching {
      if (playbackWakeLock?.isHeld != true) {
        playbackWakeLock?.acquire(PlayerWakeLockTimeoutMs)
      }
    }
  }

  fun releasePlaybackWakeLock() {
    runCatching {
      if (playbackWakeLock?.isHeld == true) {
        playbackWakeLock.release()
      }
    }
  }

	  fun showControls() {
	    if (!controlsVisible && activePanel == PlayerPanel.None) {
	      overlayFocusStateHolder.resetPrimaryControlFocus()
	    }
	    controlsVisible = true
	    controlsShownAtMs = SystemClock.elapsedRealtime()
	    controlsTick += 1
	    runCatching { controlsFocusRequester.requestFocus() }
	  }

  fun persistDanmakuSettings(next: DanmakuSettings) {
    danmakuSettings = next
    coroutineScope.launch {
      danmakuSettingsStore.setSettings(next)
    }
  }

  fun hideControlsForPlayback() {
	    if (showUnfollowConfirm) return
	    // vc149：三连菜单属于信息层，控制栏收起时一并收掉并恢复播放，避免留下暂停残影。
	    if (tripleActions.menuVisible) tripleActions.closeMenu()
	    activePanel = PlayerPanel.None
	    previewPositionMs = null
	    overlayFocusStateHolder.clearProgressFocus()
	    touchGestureStateHolder.clearSeek()
	    controlsVisible = false
	  }

  fun toggleControlsFromRemoteMenu() {
    if (!playbackPaused && controlsVisible && activePanel == PlayerPanel.None && previewPositionMs == null) {
      hideControlsForPlayback()
    } else {
      showControls()
    }
  }

  fun maxDurationMs(): Long {
    return player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
      ?: playbackDurationState.longValue.coerceAtLeast(0L)
  }

  fun alignPreviewTarget(targetMs: Long, currentPreviewMs: Long?, deltaMs: Long, maxDurationMs: Long): Long {
    return videoshotData.alignPreviewTarget(
      targetMs = targetMs,
      currentPreviewMs = currentPreviewMs,
      deltaMs = deltaMs,
      maxDurationMs = maxDurationMs,
      enabled = seekPreviewSpritesEnabled,
    )
  }

  /**
   * Phase 2：控件隐藏/预览态下按左右键——短按 ±10s 直接 seek 并提交，长按按
   * 10s → 30s → 60s 逐级加速；不再进入“只预览、必须再按 OK”的状态。
   */
  fun seekDirectlyFromRemote(direction: Int) {
    val maxDuration = maxDurationMs().takeIf { it > 0L } ?: Long.MAX_VALUE
    val basePosition = previewPositionMs
      ?: player.currentPosition.takeIf { it >= 0L }
      ?: playbackPositionState.longValue
    val step = seekAccelerator.nextStep(maxDurationMs(), SystemClock.elapsedRealtime())
    val signedDelta = if (direction < 0) -step.deltaMs else step.deltaMs
    val target = (basePosition + signedDelta).coerceIn(0L, maxDuration)
    player.seekTo(target)
    playbackPositionState.longValue = target
    danmakuSyncToken += 1L
    previewPositionMs = null
    activePanel = PlayerPanel.None
    if (seekLogCount++ < SeekLogLimit) {
      android.util.Log.i(
        SeekLogTag,
        "seek_direct mult=${step.multiplier} delta=${step.deltaMs} base=$basePosition target=$target",
      )
    }
  }

  fun commitPreviewSeek(revealControls: Boolean = controlsVisible || progressFocused) {
    val target = previewPositionMs ?: return
    // 一次拖动结束，加速倍数归零，下次单按回到 ×1。
    seekAccelerator.reset()
    player.seekTo(target.coerceIn(0L, maxDurationMs().takeIf { it > 0L } ?: Long.MAX_VALUE))
    playbackPositionState.longValue = target
    danmakuSyncToken += 1L
    previewPositionMs = null
	    if (revealControls) {
	      showControls()
	    } else {
	      overlayFocusStateHolder.clearProgressFocus()
	    }
	  }

  fun updatePreviewSeek(deltaMs: Long, revealControls: Boolean = controlsVisible || progressFocused) {
    val maxDuration = maxDurationMs().takeIf { it > 0L } ?: Long.MAX_VALUE
    val basePosition = previewPositionMs
      ?: player.currentPosition.takeIf { it >= 0L }
      ?: playbackPositionState.longValue
    // FIX-SEEK-HOLD-ACCEL：按住左右键时步长按持续时间逐级放大（×2→×16），
    // 基础步长随片长自适应（10s~120s）；两小时以上的片子不用再按几百下。
    val step = seekAccelerator.nextStep(maxDurationMs(), SystemClock.elapsedRealtime())
    val signedDelta = if (deltaMs < 0L) -step.deltaMs else step.deltaMs
    val target = (basePosition + signedDelta).coerceIn(0L, maxDuration)
    if (seekLogCount++ < SeekLogLimit) {
      android.util.Log.i(
        SeekLogTag,
        "seek_preview mult=${step.multiplier} delta=${step.deltaMs} base=$basePosition target=$target",
      )
    }
    previewPositionMs = alignPreviewTarget(
      targetMs = target,
      currentPreviewMs = previewPositionMs,
      deltaMs = signedDelta,
      maxDurationMs = maxDuration,
    )
    activePanel = PlayerPanel.None
	    if (revealControls) {
	      overlayFocusStateHolder.focusProgress()
	      showControls()
	    } else {
	      overlayFocusStateHolder.clearProgressFocus()
	    }
	  }

  fun updatePreviewSeekTo(
    targetMs: Long,
    revealControls: Boolean = controlsVisible || progressFocused,
    snapToVideoshot: Boolean = true,
  ) {
    val maxDuration = maxDurationMs().takeIf { it > 0L } ?: Long.MAX_VALUE
    val basePosition = previewPositionMs
      ?: player.currentPosition.takeIf { it >= 0L }
      ?: playbackPositionState.longValue
    val target = targetMs.coerceIn(0L, maxDuration)
    previewPositionMs = if (snapToVideoshot) {
      alignPreviewTarget(
        targetMs = target,
        currentPreviewMs = previewPositionMs,
        deltaMs = target - basePosition,
        maxDurationMs = maxDuration,
      )
    } else {
      target
    }
	    if (revealControls) {
	      showControls()
	    } else {
	      overlayFocusStateHolder.clearProgressFocus()
	    }
	  }

  fun handleAirJumpPosition(currentPositionMs: Long) {
    if (!airJumpAssistantEnabled || previewPositionMs != null || airJumpSegments.isEmpty()) {
      lastAirJumpPositionMs = currentPositionMs
      return
    }

    if (currentPositionMs < lastAirJumpPositionMs - AirJumpRewindResetThresholdMs) {
      val resetIds = airJumpSegments
        .filter { segment -> currentPositionMs < segment.startMs - AirJumpRewindResetLeadMs }
        .map(AirJumpSegment::id)
        .toSet()
      if (resetIds.isNotEmpty()) {
        warnedAirJumpIds = warnedAirJumpIds - resetIds
        skippedAirJumpIds = skippedAirJumpIds - resetIds
      }
    }
    lastAirJumpPositionMs = currentPositionMs

    val hitSegment = airJumpSegments.firstOrNull { segment ->
      segment.id !in skippedAirJumpIds &&
        currentPositionMs >= segment.startMs &&
        currentPositionMs < segment.endMs
    }
    if (hitSegment != null) {
      cancelPlaybackCompletionToast()
      val targetPositionMs = hitSegment.endMs.coerceIn(
        0L,
        maxDurationMs().takeIf { it > 0L } ?: hitSegment.endMs,
      )
      skippedAirJumpIds = skippedAirJumpIds + hitSegment.id
      warnedAirJumpIds = warnedAirJumpIds + hitSegment.id
      player.seekTo(targetPositionMs)
      playbackPositionState.longValue = targetPositionMs
      danmakuSyncToken += 1L
      val duration = maxDurationMs().takeIf { it > 0L } ?: 0L
      if (duration <= 0L || targetPositionMs < duration - AirJumpCompletionToastSuppressMs) {
        Toast.makeText(context, context.getString(R.string.player_air_jump_skipped), Toast.LENGTH_SHORT).show()
      }
      return
    }

    val warningSegment = airJumpSegments.firstOrNull { segment ->
      segment.id !in warnedAirJumpIds &&
        segment.id !in skippedAirJumpIds &&
        currentPositionMs >= segment.startMs - AirJumpWarningLeadMs &&
        currentPositionMs < segment.startMs
    }
    if (warningSegment != null) {
      warnedAirJumpIds = warnedAirJumpIds + warningSegment.id
      Toast.makeText(context, context.getString(R.string.player_air_jump_will_skip), Toast.LENGTH_LONG).show()
    }
  }

  suspend fun saveProgressNow() {
    val state = playerState as? PlayerScreenState.Ready ?: return
    val currentPositionMs = player.currentPosition.takeIf { it >= 0L } ?: 0L
    val currentDurationMs = player.duration.takeIf { it != C.TIME_UNSET }
      ?: playbackDurationState.longValue
    playbackRepository.saveProgress(
      bvid = state.info.bvid,
      cid = state.info.cid,
      positionMs = currentPositionMs,
      durationMs = currentDurationMs,
    )
  }

  suspend fun reportProgressNow(overrideProgressSeconds: Int? = null) {
    val state = playerState as? PlayerScreenState.Ready ?: return
    val progressSeconds = overrideProgressSeconds
      ?: ((player.currentPosition.takeIf { it >= 0L } ?: playbackPositionState.longValue).coerceAtLeast(0L) / 1000L).toInt()
    playbackRepository.reportProgress(
      bvid = state.info.bvid,
      cid = state.info.cid,
      progressSeconds = progressSeconds,
      aid = displayRequest.aid,
    )
  }

  suspend fun saveAndReportProgressNow(overrideProgressSeconds: Int? = null) {
    val progressOverride = overrideProgressSeconds ?: if (completionReported) CompletedProgressSeconds else null
    if (progressOverride == null) {
      saveProgressNow()
    }
    reportProgressNow(progressOverride)
  }

  fun saveProgress() {
    coroutineScope.launch {
      saveProgressNow()
    }
  }

  fun saveAndReportProgress(overrideProgressSeconds: Int? = null) {
    coroutineScope.launch {
      saveAndReportProgressNow(overrideProgressSeconds)
    }
  }

  fun finishPlayer(onFinished: () -> Unit) {
    if (playerExitJob?.isActive == true) {
      return
    }
    cancelPlaybackExitConfirmToast()
    cancelPendingCompletionAction()
    // vc147 问题1：退出播放不能被「进度上报」的网络请求卡住。
    // 原来在退出协程里先 await saveAndReportProgressNow()，PGC 剧集上报一慢就整页黑屏数秒，
    // 看起来就是「返回键退不出来、只能 force-stop」。现在先取走位置/时长，退出动画立即执行，
    // 上报改为退出之后再补（不影响返回与回焦点）。
    val readyInfo = (playerState as? PlayerScreenState.Ready)?.info
    val exitPositionMs = player.currentPosition.takeIf { it >= 0L } ?: 0L
    val exitDurationMs = player.duration.takeIf { it != C.TIME_UNSET }
      ?: playbackDurationState.longValue
    playerExitJob = coroutineScope.launch {
      // 抓退出帧只等最多 ExitFrameTimeoutMs，拿不到就退化成无帧退出（避免再把页面挂住）。
      val exitFrame = if (captureExitFrame) {
        withTimeoutOrNull(ExitFrameTimeoutMs) { playerView.capturePlaybackSurfaceFrame() }
      } else {
        null
      }
      onExitFrameReady(exitFrame)
      onFinished()
      if (readyInfo != null) {
        // 退出动画先走，落盘与心跳交给 PlaybackRepository 的应用级 scope；
        // 挂在 UI scope 上会在 Composable 离开时整体取消，云端就丢这一条观看记录。
        playbackRepository.saveProgressInBackground(
          bvid = readyInfo.bvid,
          cid = readyInfo.cid,
          positionMs = exitPositionMs,
          durationMs = exitDurationMs,
        )
        playbackRepository.reportProgressInBackground(
          bvid = readyInfo.bvid,
          cid = readyInfo.cid,
          progressSeconds = (exitPositionMs / 1000L).toInt(),
          aid = displayRequest.aid,
        )
      }
    }
  }

  fun exitPlayer() {
    if (playerExitJob?.isActive == true) {
      return
    }
    if (touchMode) {
      cancelPlaybackExitConfirmToast()
      cancelPendingCompletionAction()
	      activePanel = PlayerPanel.None
	      showUnfollowConfirm = false
	      unfollowConfirmFocusedConfirm = false
	      controlsVisible = false
	      previewPositionMs = null
	      overlayFocusStateHolder.clearProgressFocus()
	      touchGestureStateHolder.clearSeek()
	      touchGestureStateHolder.feedbackState.value = null
	      finishPlayer(onBack)
	      return
	    }
    finishPlayer(onBack)
  }

  fun requestExitPlayer() {
    if (!confirmPlaybackExit) {
      exitPlayer()
      return
    }
    val now = SystemClock.elapsedRealtime()
    if (now - lastPlaybackExitBackPressMs <= ExitConfirmWindowMs) {
      exitPlayer()
    } else {
      lastPlaybackExitBackPressMs = now
      showPlaybackExitConfirmToast()
    }
  }

  fun openPanel(panel: PlayerPanel) {
    if (panel != PlayerPanel.UpVideos) {
      showUnfollowConfirm = false
      unfollowConfirmFocusedConfirm = false
    }
    activePanel = panel
    focusedPanelIndex = when (panel) {
      PlayerPanel.Quality -> selectedQuality?.let { quality ->
        (playerState as? PlayerScreenState.Ready)?.info?.qualities?.indexOfFirst { it.id == quality.id }
      }?.takeIf { it >= 0 } ?: 0
      PlayerPanel.Speed -> PlayerSpeedOptions.indexOf(playbackSpeed).takeIf { it >= 0 } ?: 2
      PlayerPanel.Episodes -> metadata?.pages
        ?.indexOfFirst { episode -> episode.cid == displayRequest.cid }
        ?.takeIf { it >= 0 } ?: 0
      else -> 0
	    }
	    overlayFocusStateHolder.clearProgressFocus()
	    showControls()
	  }

  suspend fun resolveDisplayMetadata() = playerLoadStateHolder.resolveDisplayMetadata()

  fun openVideoListPanel(
    panel: PlayerPanel,
    defaultFocusedIndex: Int = 0,
    loader: suspend () -> List<VideoSummary>,
  ) {
    openPanel(panel)
    playerSidePanelStateHolder.openVideoListPanel(
      coroutineScope = coroutineScope,
      panel = panel,
      defaultFocusedIndex = defaultFocusedIndex,
      loader = loader,
      isActivePanel = { expectedPanel -> activePanel == expectedPanel },
      updateFocusedPanelIndex = { focusedIndex -> focusedPanelIndex = focusedIndex },
      showControls = ::showControls,
    )
  }

  fun openUpVideos(order: String = UpVideoOrderLatest) {
    openPanel(PlayerPanel.UpVideos)
    playerSidePanelStateHolder.openUpVideos(
      coroutineScope = coroutineScope,
      order = order,
      displayRequest = displayRequest,
      metadata = metadata,
      videoRepository = videoRepository,
      resolveDisplayMetadata = ::resolveDisplayMetadata,
      currentRequest = { displayRequest },
      isActiveUpVideosPanel = { activePanel == PlayerPanel.UpVideos },
      currentPanelDescription = { "activePanel=$activePanel" },
      currentFocusedPanelIndex = { focusedPanelIndex },
      updateFocusedPanelIndex = { focusedIndex -> focusedPanelIndex = focusedIndex },
      showControls = ::showControls,
    )
  }

  fun toggleUpOrder() {
    openUpVideos(playerSidePanelStateHolder.nextUpVideoOrder())
  }

  fun openComments() {
    openPanel(PlayerPanel.Comments)
    val knownAid = displayRequest.aid.takeIf { it > 0L } ?: metadata?.aid ?: 0L
    if (knownAid > 0L && commentsAid == knownAid && (comments.isNotEmpty() || commentsLoading)) {
      return
    }
    val loadToken = ++commentsLoadToken
    commentsLoadJob?.cancel()
    commentsLoadJob = coroutineScope.launch {
      comments = emptyList()
      commentsLoading = true
      val aid = knownAid.takeIf { it > 0L } ?: resolveDisplayMetadata()?.aid ?: 0L
      if (aid <= 0L) {
        if (commentsLoadToken == loadToken) {
          commentsAid = 0L
          commentsLoading = false
        }
        return@launch
      }
      val loadedComments = runCatching {
        playbackRepository.getComments(aid)
      }.getOrDefault(emptyList())
      if (commentsLoadToken == loadToken) {
        commentsAid = aid
        comments = loadedComments
        commentsLoading = false
        focusedPanelIndex = 0
        if (activePanel == PlayerPanel.Comments) {
          showControls()
        }
      }
    }
  }

  fun setUpFollowStatus(follow: Boolean) {
    val ownerMid = displayRequest.ownerMid.takeIf { it > 0L } ?: metadata?.ownerMid ?: 0L
    playerSidePanelStateHolder.setUpFollowStatus(
      coroutineScope = coroutineScope,
      ownerMid = ownerMid,
      follow = follow,
      videoRepository = videoRepository,
    ) {
      showUnfollowConfirm = false
      unfollowConfirmFocusedConfirm = false
      showControls()
    }
  }

  fun closePanelOrControls() {
    if (playerExitJob?.isActive == true) {
      return
    }
    if (completionReported) {
      cancelPendingCompletionAction()
    }
    when {
      playerState is PlayerScreenState.Failed -> exitPlayer()
      showUnfollowConfirm -> {
        showUnfollowConfirm = false
        unfollowConfirmFocusedConfirm = false
      }
	      previewPositionMs != null -> {
	        previewPositionMs = null
	        overlayFocusStateHolder.clearProgressFocus()
	      }
      activePanel != PlayerPanel.None -> openPanel(PlayerPanel.None)
      controlsVisible -> controlsVisible = false
      touchMode -> exitPlayer()
      else -> requestExitPlayer()
    }
  }

  fun togglePlayback() {
    if (completionReported) {
      cancelPendingCompletionAction()
    }
    if (player.isPlaying) {
      player.pause()
      playbackPaused = true
      showControls()
      saveAndReportProgress()
    } else {
      keepControlsOnNextPlay = true
      player.play()
      playbackPaused = false
      showControls()
    }
  }

	  fun startPlaybackRequest(nextRequest: PlaybackRequest, clearMetadata: Boolean) {
	    cancelPendingCompletionAction()
	    completionTarget = null
	    completionCanceledForEnd = false
	    completionPromptFocusPrimary = true
	    resetOnlineCountPolling()
	    playerSidePanelStateHolder.clearVideos()
	    commentsLoadJob?.cancel()
	    commentsLoadJob = null
	    commentsLoadToken += 1L
	    comments = emptyList()
	    commentsLoading = false
	    commentsAid = 0L
	    activePanel = PlayerPanel.None
	    overlayFocusStateHolder.clearProgressFocus()
	    previewPositionMs = null
	    playerCompletionCoordinator.clearReported()
	    latestOnPlaybackRequestChanged.value(nextRequest)
	    playerLoadStateHolder.startPlaybackRequest(nextRequest, clearMetadata)
	    controlsVisible = false
	  }

  fun replayCurrentRequest(): PlaybackRequest {
    return displayRequest.copy(
      startPositionMs = 0L,
      preferredQualityId = selectedQuality?.id,
      forceStartPosition = true,
      advanceToNextHistoryEpisode = false,
    )
  }

  fun activateCompletionPromptNow() {
    val prompt = completionPrompt ?: return
    val wasPreEnd = !playerCompletionCoordinator.reported
    completionPrompt = null
    completionPromptFocusPrimary = true
    Log.i(
      PlayerCompletionLogTag,
      "Completion prompt activated kind=${prompt.kind} title=${prompt.title} preEnd=$wasPreEnd",
    )
    if (wasPreEnd) {
      // 提前点「自动播放」时把本集进度记到当前点，再切下一集。
      saveAndReportProgress()
    }
    if (prompt.exitHome) {
      exitPlayer()
    } else {
      prompt.request?.let { nextRequest ->
        startPlaybackRequest(nextRequest, clearMetadata = prompt.clearMetadata)
      }
    }
  }

  suspend fun PlayerCompletionActionScope.awaitCompletionPrompt(prompt: PlayerCompletionPrompt) {
    val total = completionCountdownSeconds.coerceIn(5, 15)
    completionPromptFocusPrimary = true
    Log.i(
      PlayerCompletionLogTag,
      "Post-end completion prompt shown kind=${prompt.kind} title=${prompt.title} seconds=$total",
    )
    completionPrompt = prompt.copy(secondsRemaining = total)
    repeat(total) {
      if (!delayIfActive(1_000L)) return
      val latest = completionPrompt ?: return
      completionPrompt = latest.copy(secondsRemaining = (latest.secondsRemaining - 1).coerceAtLeast(0))
    }
    val ready = completionPrompt ?: return
    if (ready.secondsRemaining > 0) return
    completionPrompt = null
    Log.i(
      PlayerCompletionLogTag,
      "Post-end completion prompt auto-activated kind=${ready.kind} title=${ready.title}",
    )
    if (ready.exitHome) {
      exitPlayer()
    } else {
      ready.request?.let { nextRequest ->
        startPlaybackRequest(nextRequest, clearMetadata = ready.clearMetadata)
      }
    }
  }

  fun scheduleCompletionAction() {
    playerCompletionCoordinator.launchAction(coroutineScope) {
      if (autoPlayMode == PlaybackAutoPlayMode.Stop) {
        showPlaybackCompletionToast(context.getString(R.string.player_completion_stopped))
        return@launchAction
      }
      if (autoPlayMode == PlaybackAutoPlayMode.SingleLoop) {
        awaitCompletionPrompt(
          PlayerCompletionPrompt(
            kind = PlayerCompletionKind.Replay,
            title = displayRequest.title.ifBlank { context.getString(R.string.player_completion_replay) },
            request = replayCurrentRequest(),
            replay = true,
          ),
        )
        return@launchAction
      }

      val videoMetadata = resolveDisplayMetadata()
      if (!isActive()) return@launchAction
      val pages = videoMetadata?.pages.orEmpty()
      val nextEpisode = displayRequest.nextEpisodeCompletion(
        metadata = videoMetadata,
        selectedQualityId = selectedQuality?.id,
      )

      if (autoPlayMode == PlaybackAutoPlayMode.ListLoop) {
        val canLoopSeries = videoMetadata?.pgcMultiVersion != true && pages.isNotEmpty()
        val loopRequest = when {
          nextEpisode != null -> nextEpisode.request
          canLoopSeries -> displayRequest.withPlaybackEpisode(
            episode = pages.first(),
            metadata = videoMetadata,
            selectedQualityId = selectedQuality?.id,
          )
          else -> replayCurrentRequest()
        }
        val loopTitle = when {
          nextEpisode != null -> nextEpisode.title
          canLoopSeries -> pages.first().title.ifBlank { displayRequest.title }
          else -> displayRequest.title
        }
        awaitCompletionPrompt(
          PlayerCompletionPrompt(
            kind = when {
              nextEpisode != null -> PlayerCompletionKind.NextEpisode
              canLoopSeries -> PlayerCompletionKind.LoopStart
              else -> PlayerCompletionKind.Replay
            },
            title = loopTitle.ifBlank { context.getString(R.string.player_completion_replay) },
            request = loopRequest,
          ),
        )
        return@launchAction
      }

      // Smart：优先下一集，其次相关推荐，最后按设置回首页。
      if (nextEpisode != null) {
        awaitCompletionPrompt(
          PlayerCompletionPrompt(
            kind = PlayerCompletionKind.NextEpisode,
            title = nextEpisode.title.ifBlank { displayRequest.title },
            request = nextEpisode.request,
          ),
        )
        return@launchAction
      }

      val relatedVideo = runCatching {
        videoRepository.getRelatedVideos(displayRequest.bvid)
          .firstCompletionRelatedVideo(displayRequest.bvid)
      }.getOrNull()
      if (!isActive()) return@launchAction
      if (relatedVideo != null) {
        awaitCompletionPrompt(
          PlayerCompletionPrompt(
            kind = PlayerCompletionKind.NextVideo,
            title = relatedVideo.title,
            request = relatedVideo.toPlaybackRequest(),
            clearMetadata = true,
          ),
        )
        return@launchAction
      }

      if (autoReturnHomeOnCompletion) {
        awaitCompletionPrompt(
          PlayerCompletionPrompt(
            kind = PlayerCompletionKind.Home,
            title = context.getString(R.string.player_completion_home_toast),
            exitHome = true,
          ),
        )
      } else {
        showPlaybackCompletionToast(context.getString(R.string.player_completion_stopped))
      }
    }
  }

  fun reportPlaybackCompleted() {
    if (!playerCompletionCoordinator.markReported()) return
    val completedDurationMs = maxDurationMs()
    if (completedDurationMs > 0L) {
      playbackPositionState.longValue = completedDurationMs
      playbackDurationState.longValue = completedDurationMs
    }
    controlsVisible = true
    playbackPaused = true
    saveAndReportProgress(CompletedProgressSeconds)
    if (completionCanceledForEnd) {
      completionPrompt = null
      completionPromptFocusPrimary = true
      Log.i(PlayerCompletionLogTag, "Playback completed with pre-end autoplay canceled; stay at end")
      showPlaybackCompletionToast(context.getString(R.string.player_completion_canceled))
      return
    }
    val target = completionTarget
    if (target != null) {
      // 片尾前提示已经解析好目标：不等待，直接切到下一集/下一部（或回首页）。
      completionPrompt = null
      Log.i(
        PlayerCompletionLogTag,
        "Playback completed; auto-start pre-end target kind=${target.kind} title=${target.title}",
      )
      if (target.exitHome) {
        exitPlayer()
      } else {
        target.request?.let { nextRequest ->
          startPlaybackRequest(nextRequest, clearMetadata = target.clearMetadata)
        }
      }
      return
    }
    scheduleCompletionAction()
  }

  val latestPlayerState = rememberUpdatedState(playerState)
  val latestReportPlaybackCompleted = rememberUpdatedState { reportPlaybackCompleted() }

  fun panelItemCount(): Int {
    val info = (playerState as? PlayerScreenState.Ready)?.info
    return when (activePanel) {
      PlayerPanel.Main -> PlayerMainRow.SettingsOnly.size
      PlayerPanel.Content -> PlayerMainRow.Content.size
      PlayerPanel.Quality -> info?.qualities?.size?.coerceAtLeast(1) ?: 1
      PlayerPanel.Danmaku -> 7
      PlayerPanel.Speed -> PlayerSpeedOptions.size
      PlayerPanel.Episodes -> metadata?.pages?.size ?: 0
      PlayerPanel.UpVideos -> UpPanelHeaderItemCount + sidePanelVideos.size
      PlayerPanel.RelatedVideos -> if (sidePanelLoading) 0 else sidePanelVideos.size
      PlayerPanel.Comments -> if (commentsLoading) 0 else comments.size
      PlayerPanel.None -> 0
    }
  }

  fun changePanelFocus(delta: Int) {
    val count = panelItemCount()
    if (count <= 0) return
    focusedPanelIndex = if (activePanel == PlayerPanel.UpVideos) {
      when {
        delta > 0 && focusedPanelIndex < UpPanelHeaderItemCount -> {
          if (sidePanelVideos.isNotEmpty()) UpPanelHeaderItemCount else focusedPanelIndex
        }
        delta < 0 && focusedPanelIndex == UpPanelHeaderItemCount -> UpFocusSort
        else -> (focusedPanelIndex + delta).coerceIn(0, count - 1)
      }
    } else {
      (focusedPanelIndex + delta).coerceIn(0, count - 1)
    }
    showControls()
  }

  fun activateFocusedPanelItem() {
    val info = (playerState as? PlayerScreenState.Ready)?.info ?: return
    when (activePanel) {
      PlayerPanel.Main -> when (focusedPanelIndex) {
        0 -> openPanel(PlayerPanel.Quality)
        1 -> openPanel(PlayerPanel.Danmaku)
        2 -> openPanel(PlayerPanel.Speed)
        3 -> openPanel(PlayerPanel.Episodes)
        4 -> openUpVideos(UpVideoOrderLatest)
        5 -> openVideoListPanel(
          panel = PlayerPanel.RelatedVideos,
          defaultFocusedIndex = 0,
        ) {
          videoRepository.getRelatedVideos(displayRequest.bvid)
        }
      }
      // UIUX-02：内容入口两行 = 选集 / UP主视频，与设置面板的画质/倍速分开。
      PlayerPanel.Content -> when (focusedPanelIndex) {
        0 -> openPanel(PlayerPanel.Episodes)
        1 -> openUpVideos(UpVideoOrderLatest)
      }
      PlayerPanel.Quality -> {
        val quality = info.qualities.getOrNull(focusedPanelIndex) ?: return
        playerLoadStateHolder.selectQuality(
          quality = quality,
          startPositionMs = player.currentPosition.takeIf { it > 0L } ?: playbackPositionState.longValue,
        )
        latestOnPlaybackRequestChanged.value(playerLoadStateHolder.viewState.activeRequest)
      }
      PlayerPanel.Danmaku -> {
        when (focusedPanelIndex) {
          0 -> persistDanmakuSettings(danmakuSettings.copy(enabled = !danmakuSettings.enabled))
          5 -> persistDanmakuSettings(danmakuSettings.copy(allowTop = !danmakuSettings.allowTop))
          6 -> persistDanmakuSettings(danmakuSettings.copy(allowBottom = !danmakuSettings.allowBottom))
          else -> Unit
        }
      }
      PlayerPanel.Speed -> {
        playbackSpeed = PlayerSpeedOptions.getOrNull(focusedPanelIndex) ?: playbackSpeed
        player.setPlaybackSpeed(playbackSpeed)
      }
      PlayerPanel.Episodes -> {
        val episode = metadata?.pages?.getOrNull(focusedPanelIndex) ?: return
        coroutineScope.launch {
          saveAndReportProgressNow()
          val nextRequest = displayRequest.withPlaybackEpisode(
            episode = episode,
            metadata = metadata,
            selectedQualityId = selectedQuality?.id,
          )
          startPlaybackRequest(nextRequest, clearMetadata = false)
        }
        return
      }
      PlayerPanel.UpVideos -> {
        when (focusedPanelIndex) {
          UpFocusSort -> toggleUpOrder()
          UpFocusFollow -> {
            if (upFollowed) {
              showUnfollowConfirm = true
              unfollowConfirmFocusedConfirm = false
            } else {
              setUpFollowStatus(true)
            }
          }
          else -> {
            val video = sidePanelVideos.getOrNull(focusedPanelIndex - UpPanelHeaderItemCount) ?: return
            coroutineScope.launch {
              saveAndReportProgressNow()
              startPlaybackRequest(video.toPlaybackRequest(), clearMetadata = true)
            }
            return
          }
        }
      }
      PlayerPanel.RelatedVideos -> {
        val video = sidePanelVideos.getOrNull(focusedPanelIndex) ?: return
        coroutineScope.launch {
          saveAndReportProgressNow()
          startPlaybackRequest(video.toPlaybackRequest(), clearMetadata = true)
        }
        return
      }
      PlayerPanel.Comments -> Unit
      PlayerPanel.None -> Unit
    }
    showControls()
  }

  fun adjustFocusedDanmakuSetting(delta: Int): Boolean {
    if (activePanel != PlayerPanel.Danmaku) return false
    val next = adjustDanmakuSettings(danmakuSettings, focusedPanelIndex, delta) ?: return false
    persistDanmakuSettings(next)
    showControls()
    return true
  }

  fun activateTouchSettingsRow(index: Int) {
    focusedPanelIndex = index
    if (activePanel == PlayerPanel.Danmaku && adjustFocusedDanmakuSetting(1)) {
      return
    }
    activateFocusedPanelItem()
  }

  fun adjustTouchSettingsRow(index: Int, delta: Int) {
    focusedPanelIndex = index
    if (!adjustFocusedDanmakuSetting(delta)) {
      activateFocusedPanelItem()
    }
  }

  fun activateTouchEpisode(index: Int) {
    focusedPanelIndex = index
    activateFocusedPanelItem()
  }

  fun activateTouchVideo(index: Int) {
    focusedPanelIndex = if (activePanel == PlayerPanel.UpVideos) {
      index + UpPanelHeaderItemCount
    } else {
      index
    }
    activateFocusedPanelItem()
  }

  fun activateTouchUpSort() {
    focusedPanelIndex = UpFocusSort
    activateFocusedPanelItem()
  }

  fun activateTouchUpFollow() {
    focusedPanelIndex = UpFocusFollow
    activateFocusedPanelItem()
  }

  fun dismissTouchPanel() {
    if (showUnfollowConfirm) {
      showUnfollowConfirm = false
      unfollowConfirmFocusedConfirm = false
      showControls()
      return
    }
    hideControlsForPlayback()
  }

  fun cancelTouchUnfollow() {
    showUnfollowConfirm = false
    unfollowConfirmFocusedConfirm = false
    showControls()
  }

	  fun moveFocusedControl(delta: Int) {
	    overlayFocusStateHolder.moveFocusedControl(delta)
	    showControls()
	  }

  /** 倍速一键循环：与精选页同一档位表、同一取整口径，1.0x 起按 0.5/0.75/1.0/1.25/1.5/2.0 轮转。 */
  fun cyclePlaybackSpeed() {
    val currentIndex = PlayerSpeedOptions
      .indexOfFirst { speed -> abs(speed - playbackSpeed) < SpeedMatchTolerance }
      .takeIf { index -> index >= 0 }
      ?: PlayerSpeedOptions.indexOf(1f)
    playbackSpeed = PlayerSpeedOptions[(currentIndex + 1) % PlayerSpeedOptions.size]
    player.setPlaybackSpeed(playbackSpeed)
    showControls()
  }

  /** V3：底部「下一部」主控件，手动跳到同剧下一集；没有下一集时明确提示。 */
  fun playNextEpisodeManually() {
    showControls()
    coroutineScope.launch {
      val nextEpisode = displayRequest.nextEpisodeCompletion(
        metadata = resolveDisplayMetadata(),
        selectedQualityId = selectedQuality?.id,
      )
      if (nextEpisode == null) {
        Toast.makeText(context, "没有下一部了", Toast.LENGTH_SHORT).show()
        return@launch
      }
      saveAndReportProgressNow()
      startPlaybackRequest(nextEpisode.request, clearMetadata = false)
    }
  }

  fun activateFocusedControl() {
    when (focusedControl) {
      // Phase 2：三个互动动作全部单击直接执行，长按不再承载隐藏功能。
      PlayerControl.Like -> tripleActions.toggleLike()
      PlayerControl.Coin -> tripleActions.openCoinPanel()
      PlayerControl.Favorite -> tripleActions.toggleFavorite()
      PlayerControl.PlayPause -> togglePlayback()
      // UIUX-02：第 3 项弹幕开关。
      PlayerControl.Danmaku -> {
        persistDanmakuSettings(danmakuSettings.copy(enabled = !danmakuSettings.enabled))
        showControls()
      }
      // UIUX-02：第 4 项内容入口，进入「选集 / UP主视频」面板。
      PlayerControl.Content -> openPanel(PlayerPanel.Content)
      // UIUX-02：最后一项保留设置（画质、倍速仍在这里调）。
      PlayerControl.Settings -> openPanel(PlayerPanel.Main)
      PlayerControl.Next -> playNextEpisodeManually()
    }
  }

  /** 触摸/鼠标直接点某颗控件：先把焦点落到它，再走与遥控器完全同一条激活路径。 */
  fun activateControlFromUi(control: PlayerControl) {
    progressFocused = false
    focusedControl = control
    activateFocusedControl()
    showControls()
  }

  fun openTouchPanel(panel: PlayerPanel) {
    if (activePanel == panel) {
      activePanel = PlayerPanel.None
      showControls()
      return
    }
    when (panel) {
      PlayerPanel.Main,
      PlayerPanel.Danmaku,
      PlayerPanel.Episodes -> openPanel(panel)
      PlayerPanel.Content -> openPanel(PlayerPanel.Content)
      PlayerPanel.UpVideos -> openUpVideos(UpVideoOrderLatest)
      PlayerPanel.RelatedVideos -> {
        openVideoListPanel(
          panel = PlayerPanel.RelatedVideos,
          defaultFocusedIndex = 0,
        ) {
          videoRepository.getRelatedVideos(displayRequest.bvid)
        }
      }
      PlayerPanel.Comments -> openComments()
      PlayerPanel.Quality,
      PlayerPanel.Speed,
      PlayerPanel.None -> Unit
    }
  }

  fun activateFocusedOverlay() {
    when {
      previewPositionMs != null -> commitPreviewSeek()
      activePanel != PlayerPanel.None -> activateFocusedPanelItem()
      controlsVisible -> activateFocusedControl()
      playbackPaused && !completionReported -> togglePlayback()
      else -> showControls()
    }
  }

  BackHandler(onBack = ::closePanelOrControls)

  DisposableEffect(activity, rootView, playbackWakeLock) {
    val previousKeepScreenOn = rootView.keepScreenOn
    activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    rootView.keepScreenOn = true
    acquirePlaybackWakeLock()

    onDispose {
      rootView.keepScreenOn = previousKeepScreenOn
      activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      releasePlaybackWakeLock()
    }
  }

  DisposableEffect(player) {
    val listener = object : Player.Listener {
      override fun onPlayerError(error: PlaybackException) {
        val sourceCause = generateSequence(error.cause) { cause -> cause.cause }
          .filterIsInstance<HttpDataSource.HttpDataSourceException>()
          .firstOrNull()
        val failedUri = sourceCause?.dataSpec?.uri
        val httpCode = (sourceCause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        Log.e(
          "BiliTVNative:Playback",
          "playback failed type=${error.errorCodeName}/${error.errorCode} cause=${error.cause?.javaClass?.name} host=${failedUri?.host} path=${failedUri?.path} http=$httpCode",
          error,
        )
        playerLoadStateHolder.fail(error.message.orEmpty())
      }

      override fun onTracksChanged(tracks: Tracks) {
        // 真机验证用：确认 4K/HDR/杜比视界/120fps 以及杜比 E-AC-3 / Hi-Res FLAC 真的被选中。
        val video = player.videoFormat
        val audio = player.audioFormat
        Log.i(
          "BiliTVNative:Playback",
          "tracks changed video=" +
            (video?.let { format ->
              "${format.width}x${format.height}@${format.frameRate}fps mime=${format.sampleMimeType} codecs=${format.codecs} " +
                "bitrate=${format.bitrate} hdr=${format.colorInfo?.colorSpace}/${format.colorInfo?.colorTransfer}"
            } ?: "none") +
            " audio=" +
            (audio?.let { format ->
              "mime=${format.sampleMimeType} codecs=${format.codecs} ch=${format.channelCount} " +
                "sampleRate=${format.sampleRate} bitrate=${format.bitrate} pcm=${format.pcmEncoding}"
            } ?: "none"),
        )
      }

      override fun onIsPlayingChanged(isPlaying: Boolean) {
        playerActuallyPlaying = isPlaying
        val pausedByUser = !isPlaying && !player.playWhenReady && player.playbackState != Player.STATE_ENDED
        playbackPaused = pausedByUser
        when {
          pausedByUser -> showControls()
          isPlaying -> if (keepControlsOnNextPlay) {
            keepControlsOnNextPlay = false
            showControls()
          } else {
            hideControlsForPlayback()
          }
        }
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED && latestPlayerState.value is PlayerScreenState.Ready && player.mediaItemCount > 0) {
          latestReportPlaybackCompleted.value()
        }
      }
    }
    player.addListener(listener)
    onDispose {
      player.removeListener(listener)
      player.release()
    }
  }

  DisposableEffect(lifecycleOwner, player, playerState) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_PAUSE -> {
          checkpointPlaybackSession(
            player.currentPosition.takeIf { position -> position >= 0L }
              ?: playbackPositionState.longValue,
          )
          saveAndReportProgress()
          releasePlaybackWakeLock()
          player.pause()
        }
        Lifecycle.Event.ON_RESUME -> {
          acquirePlaybackWakeLock()
          if (playerState is PlayerScreenState.Ready) {
            player.play()
          }
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  LaunchedEffect(activeRequest, playbackCodecPreference, playbackQualityPreference, loadRetryToken) {
	    cancelPendingCompletionAction()
	    completionTarget = null
	    completionCanceledForEnd = false
	    completionPromptFocusPrimary = true
	    previewPositionMs = null
	    touchGestureStateHolder.clearSeek()
	    playbackPositionState.longValue = 0L
    playbackDurationState.longValue = 0L
    playbackBufferedPercentageState.longValue = 0L
    playbackPaused = false
    currentCodecText = ""
    danmakuEntries = emptyList()
    commentsLoadJob?.cancel()
    commentsLoadJob = null
    commentsLoadToken += 1L
    comments = emptyList()
    commentsLoading = false
    commentsAid = 0L
    airJumpSegments = emptyList()
    warnedAirJumpIds = emptySet()
    skippedAirJumpIds = emptySet()
    lastAirJumpPositionMs = 0L
    playerActuallyPlaying = false
    player.clearMediaItems()
    playerCompletionCoordinator.clearReported()
    val readyState = playerLoadStateHolder.load(
      codecPreference = playbackCodecPreference,
      qualityPreference = playbackQualityPreference,
      missingCidMessage = context.getString(R.string.player_error_missing_cid),
      emptyTracksMessage = context.getString(R.string.player_error_empty_tracks),
    ) ?: return@LaunchedEffect
    checkpointPlaybackSession(readyState.startPositionMs)
    try {
      val info = readyState.info
      currentCodecText = info.videoTracks.firstOrNull()?.codecLabel().orEmpty()
      val dataSourceFactory = DefaultDataSource.Factory(
        context,
        BiliMediaDataSourceFactory(
          client = playbackHttpClient,
          headers = info.headers,
        ).create(),
      )
      // 2026-12-25：PGC 试看片源只有 durl 直链（mp4），没有 DASH 轨；这时改走 ProgressiveMediaSource。
      val mediaSource = if (info.progressiveUrl.isNotBlank()) {
        ProgressiveMediaSource.Factory(dataSourceFactory)
          .createMediaSource(MediaItem.fromUri(info.progressiveUrl))
      } else {
        DashMediaSource.Factory(dataSourceFactory).createMediaSource(buildDashMediaItem(info))
      }
      player.setMediaSource(mediaSource)
      player.prepare()
      player.setPlaybackSpeed(playbackSpeed)
      if (readyState.startPositionMs > 0L) {
        player.seekTo(readyState.startPositionMs)
        playbackPositionState.longValue = readyState.startPositionMs
        danmakuSyncToken += 1L
      }
      player.playWhenReady = true
      playbackPaused = false
    } catch (error: CancellationException) {
      throw error
    } catch (error: Exception) {
      playerLoadStateHolder.fail(error.message.orEmpty())
    }
  }

  // 2026-12-25：PGC 付费/会员片在当前账号无完整观看权限时，接口只回试看片源（is_preview=1）。
  // 试看能正常播，但要用一句提示说明「为什么不是全片」，避免用户以为播放器又坏了。
  LaunchedEffect(playerState) {
    val ready = playerState as? PlayerScreenState.Ready ?: return@LaunchedEffect
    if (ready.info.isPreview) {
      Toast.makeText(context, context.getString(R.string.player_pgc_preview_toast), Toast.LENGTH_LONG).show()
    }
  }

  // 片尾提前提示的目标解析：有下一集时纯本地计算；没有下一集时在片尾前约 10 秒预取相关推荐，
  // 这样剩余 5 秒弹卡时标题和切换目标都已就绪，播完可以立刻切走。
  LaunchedEffect(
    playerState,
    displayRequest,
    metadata,
    autoPlayMode,
    completionCountdownSeconds,
    autoReturnHomeOnCompletion,
  ) {
    completionTarget = null
    completionCanceledForEnd = false
    completionPrompt = null
    if (playerState !is PlayerScreenState.Ready) return@LaunchedEffect
    if (autoPlayMode == PlaybackAutoPlayMode.Stop) return@LaunchedEffect
    when (autoPlayMode) {
      PlaybackAutoPlayMode.SingleLoop -> {
        val target = PlayerCompletionPrompt(
          kind = PlayerCompletionKind.Replay,
          title = displayRequest.title.ifBlank { context.getString(R.string.player_completion_replay) },
          request = replayCurrentRequest(),
          replay = true,
        )
        completionTarget = target
        Log.i(
          PlayerCompletionLogTag,
          "Prepared completion target kind=${target.kind} title=${target.title} bvid=${displayRequest.bvid}",
        )
      }
      PlaybackAutoPlayMode.ListLoop -> {
        val videoMetadata = resolveDisplayMetadata()
        if (!isActive) return@LaunchedEffect
        val pages = videoMetadata?.pages.orEmpty()
        val nextEpisode = displayRequest.nextEpisodeCompletion(
          metadata = videoMetadata,
          selectedQualityId = selectedQuality?.id,
        )
        val canLoopSeries = videoMetadata?.pgcMultiVersion != true && pages.isNotEmpty()
        val loopRequest = when {
          nextEpisode != null -> nextEpisode.request
          canLoopSeries -> displayRequest.withPlaybackEpisode(
            episode = pages.first(),
            metadata = videoMetadata,
            selectedQualityId = selectedQuality?.id,
          )
          else -> replayCurrentRequest()
        }
        val loopTitle = when {
          nextEpisode != null -> nextEpisode.title
          canLoopSeries -> pages.first().title.ifBlank { displayRequest.title }
          else -> displayRequest.title
        }
        val kind = when {
          nextEpisode != null -> PlayerCompletionKind.NextEpisode
          canLoopSeries -> PlayerCompletionKind.LoopStart
          else -> PlayerCompletionKind.Replay
        }
        val target = PlayerCompletionPrompt(
          kind = kind,
          title = loopTitle.ifBlank { context.getString(R.string.player_completion_replay) },
          request = loopRequest,
          replay = kind == PlayerCompletionKind.Replay,
        )
        completionTarget = target
        Log.i(
          PlayerCompletionLogTag,
          "Prepared completion target kind=${target.kind} title=${target.title} bvid=${displayRequest.bvid}",
        )
      }
      PlaybackAutoPlayMode.Smart -> {
        val videoMetadata = resolveDisplayMetadata()
        if (!isActive) return@LaunchedEffect
        val nextEpisode = displayRequest.nextEpisodeCompletion(
          metadata = videoMetadata,
          selectedQualityId = selectedQuality?.id,
        )
        if (nextEpisode != null) {
          val target = PlayerCompletionPrompt(
            kind = PlayerCompletionKind.NextEpisode,
            title = nextEpisode.title.ifBlank { displayRequest.title },
            request = nextEpisode.request,
          )
          completionTarget = target
          Log.i(
            PlayerCompletionLogTag,
            "Prepared completion target kind=${target.kind} title=${target.title} bvid=${displayRequest.bvid}",
          )
          return@LaunchedEffect
        }
        // 没有下一集/列表目标：等到快结束再取相关推荐，避免每条视频一开播就多打一次接口。
        val preloadLeadMs = completionCountdownSeconds.coerceIn(5, 15) * 1_000L + RelatedPreloadBufferMs
        while (isActive) {
          val durationMs = playbackDurationState.longValue
          val remainingMs = durationMs - playbackPositionState.longValue
          if (durationMs > 0L && remainingMs <= 0L) return@LaunchedEffect
          if (durationMs > 0L && remainingMs <= preloadLeadMs) break
          delay(PreEndPromptPollMs)
        }
        if (!isActive) return@LaunchedEffect
        val relatedVideo = runCatching {
          videoRepository.getRelatedVideos(displayRequest.bvid)
            .firstCompletionRelatedVideo(displayRequest.bvid)
        }.getOrNull()
        if (!isActive) return@LaunchedEffect
        if (relatedVideo != null) {
          val target = PlayerCompletionPrompt(
            kind = PlayerCompletionKind.NextVideo,
            title = relatedVideo.title,
            request = relatedVideo.toPlaybackRequest(),
            clearMetadata = true,
          )
          completionTarget = target
          Log.i(
            PlayerCompletionLogTag,
            "Prepared completion target kind=${target.kind} title=${target.title} bvid=${displayRequest.bvid}",
          )
        } else if (autoReturnHomeOnCompletion) {
          val target = PlayerCompletionPrompt(
            kind = PlayerCompletionKind.Home,
            title = context.getString(R.string.player_completion_home_toast),
            exitHome = true,
          )
          completionTarget = target
          Log.i(
            PlayerCompletionLogTag,
            "Prepared completion target kind=${target.kind} title=${target.title} bvid=${displayRequest.bvid}",
          )
        } else {
          Log.i(PlayerCompletionLogTag, "No completion target resolved bvid=${displayRequest.bvid}")
        }
      }
      PlaybackAutoPlayMode.Stop -> Unit
    }
  }

  val shouldPollOnlineCount = playerState is PlayerScreenState.Ready &&
    playerActuallyPlaying &&
    previewPositionMs == null &&
    !completionReported
  val shouldPollOnlineCountState = rememberUpdatedState(shouldPollOnlineCount)
  val displayRequestState = rememberUpdatedState(displayRequest)
  val controlsVisiblePollState = rememberUpdatedState(controlsVisible)

  LaunchedEffect(player, playerState) {
    while (isActive) {
      val nowMs = SystemClock.elapsedRealtime()
      val mostlyHidden = !controlsVisiblePollState.value
      val currentPositionMs = player.currentPosition.takeIf { it >= 0L } ?: 0L
      playbackPositionState.longValue = currentPositionMs
      playbackDurationState.longValue = player.duration.takeIf { it != C.TIME_UNSET }
        ?: playbackDurationState.longValue
      playbackBufferedPercentageState.longValue = player.bufferedPercentage.toLong()
      // A3：片源真实高度解出来后只做记录（media3 不暴露 setLoadControl，无法热切换档位）。
      // A8：控件隐藏时不再每轮重算编码文本（它只在信息层可见时有用）。
      if (!mostlyHidden) {
        currentCodecText = player.videoFormat?.codecs?.codecLabelFromCodecs()
          ?: (playerState as? PlayerScreenState.Ready)?.info?.videoTracks?.firstOrNull()?.codecLabel().orEmpty()
      }
      if (showClockState.value) {
        val nextClockMinuteKey = currentClockMinuteKey()
        if (clockMinuteKey != nextClockMinuteKey) {
          clockMinuteKey = nextClockMinuteKey
          clockText = currentClockText()
        }
      }
      val onlineRequest = displayRequestState.value
      val canPollOnlineCount = shouldPollOnlineCountState.value &&
        lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
        onlineRequest.aid > 0L &&
        onlineRequest.cid > 0L
      if (!canPollOnlineCount) {
        resetOnlineCountPolling()
      } else if (nowMs >= nextOnlineCountRefreshAtMs && onlineCountRequestJob?.isActive != true) {
        val aid = onlineRequest.aid
        val cid = onlineRequest.cid
        val requestToken = ++onlineCountRequestToken
        nextOnlineCountRefreshAtMs = nowMs + OnlineCountRefreshMs
        onlineCountRequestJob = coroutineScope.launch {
          try {
            val countText = runCatching {
              playbackRepository.getOnlineCount(aid, cid).orEmpty()
            }.getOrDefault("")
            val currentRequest = displayRequestState.value
            if (
              onlineCountRequestToken == requestToken &&
              shouldPollOnlineCountState.value &&
              lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
              currentRequest.aid == aid &&
              currentRequest.cid == cid
            ) {
              onlineCountText = countText
            }
          } finally {
            if (onlineCountRequestToken == requestToken) {
              onlineCountRequestJob = null
            }
          }
        }
      }
      if (playerState is PlayerScreenState.Ready) {
        handleAirJumpPosition(currentPositionMs)
        updatePreEndCompletionPrompt(currentPositionMs, playbackDurationState.longValue)
      }
      val completionLeadMs = completionLeadSecondsState.value * 1_000L
      val nearEndPoll = playerState is PlayerScreenState.Ready &&
        playbackDurationState.longValue > 0L &&
        (playbackDurationState.longValue - currentPositionMs) in 1L..(completionLeadMs + 2_000L)
      // A8：控件隐藏时降频到 1000ms；片尾前 5 秒窗口升频到 200ms，让倒计时和弹出时刻更准。
      delay(
        when {
          nearEndPoll -> PreEndPromptPollMs
          mostlyHidden -> HiddenProgressPollMs
          else -> BiliMotion.PlayerProgressUpdateMs
        },
      )
    }
  }

  LaunchedEffect(airJumpAssistantEnabled, displayRequest.bvid, displayRequest.cid) {
    airJumpSegments = emptyList()
    warnedAirJumpIds = emptySet()
    skippedAirJumpIds = emptySet()
    lastAirJumpPositionMs = 0L
    if (!airJumpAssistantEnabled || displayRequest.bvid.isBlank()) {
      return@LaunchedEffect
    }
    airJumpSegments = runCatching {
      playbackRepository.getAirJumpSegments(displayRequest.bvid)
    }.getOrDefault(emptyList())
  }

  LaunchedEffect(danmakuSettings.enabled, displayRequest.cid) {
    danmakuEntries = emptyList()
    val cid = displayRequest.cid
    if (!danmakuSettings.enabled || cid <= 0L) {
      return@LaunchedEffect
    }
    val result = runCatching {
      playbackRepository.getDanmaku(cid)
    }
    result.onFailure { error ->
      Log.w(PlayerDanmakuLogTag, "Failed to load danmaku cid=$cid", error)
    }
    danmakuEntries = result.getOrDefault(emptyList())
    Log.i(PlayerDanmakuLogTag, "Loaded danmaku cid=$cid count=${danmakuEntries.size}")
  }

  LaunchedEffect(seekPreviewSpritesEnabled, displayRequest.bvid, displayRequest.cid) {
    videoshotData = null
    videoshotSprites = emptyMap()
    if (!seekPreviewSpritesEnabled || displayRequest.bvid.isBlank()) {
      return@LaunchedEffect
    }
    videoshotData = runCatching {
      playbackRepository.getVideoshot(displayRequest.bvid, displayRequest.cid)
    }.getOrNull()
  }

  LaunchedEffect(seekPreviewSpritesEnabled, videoshotData?.images, previewPositionMs, playbackDurationState.longValue) {
    val data = videoshotData ?: return@LaunchedEffect
    if (!seekPreviewSpritesEnabled) return@LaunchedEffect
    val targetUrls = data.previewSpriteUrls(
      previewPositionMs = previewPositionMs,
      playbackPositionMs = playbackPositionState.longValue,
      durationMs = playbackDurationState.longValue,
      cachedUrls = videoshotSprites.keys,
    )

    targetUrls.forEach { url ->
      val image = runCatching {
        playbackRepository.getVideoshotImageBytes(url)?.decodeImageBitmapOrNull()
      }.getOrNull() ?: return@forEach
      videoshotSprites = videoshotSprites.withBoundedSprite(url, image)
    }
  }

  LaunchedEffect(Unit) {
    withFrameNanos { }
    runCatching { controlsFocusRequester.requestFocus() }
  }

  LaunchedEffect(controlsVisible, playerState, activePanel, previewPositionMs, playbackPaused, touchSeekActive, controlsTick) {
    if (controlsVisible && playerState is PlayerScreenState.Ready) {
      runCatching { controlsFocusRequester.requestFocus() }
      if (!playbackPaused && !touchSeekActive) {
        val remainingMs = (controlsShownAtMs + BiliMotion.PlayerControlsAutoHideMs - SystemClock.elapsedRealtime())
          .coerceIn(0L, BiliMotion.PlayerControlsAutoHideMs)
        delay(remainingMs)
        if (activePanel == PlayerPanel.None && previewPositionMs == null && !playbackPaused && !touchSeekActive) {
          controlsVisible = false
        }
      }
    }
  }

  LaunchedEffect(previewPositionMs, seekPreviewSpritesEnabled, touchSeekActive) {
    // Phase 2：拖动/预览无论雪碧图是否开启都在 300ms 后自动提交，避免预览态停住不走。
    if (previewPositionMs != null && !touchSeekActive) {
      delay(BiliMotion.PlayerSeekPreviewAutoCommitMs)
      commitPreviewSeek()
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(BiliColors.VideoBlack)
      .focusRequester(controlsFocusRequester)
      .focusable()
      .onPreviewKeyEvent { event ->
        // Phase 2：长按三连已移除，确认键不再需要 KeyUp 配对；把长按/重复 KeyDown 当作一次普通点击处理。
        if (event.type != KeyEventType.KeyDown) {
          return@onPreviewKeyEvent false
        }
        if (event.key == Key.Menu && tripleActions.canUndoNotice) {
          tripleActions.undoNotice()
          return@onPreviewKeyEvent true
        }
        if (completionPrompt != null) {
          return@onPreviewKeyEvent when (event.key) {
            Key.Back -> {
              cancelCompletionPromptByUser()
              true
            }
            Key.DirectionLeft,
            Key.DirectionRight -> {
              completionPromptFocusPrimary = !completionPromptFocusPrimary
              Log.i(
                PlayerCompletionLogTag,
                "Completion prompt focus moved to ${if (completionPromptFocusPrimary) "auto" else "cancel"}",
              )
              true
            }
            Key.DirectionUp,
            Key.DirectionDown -> true
            Key.DirectionCenter,
            Key.Enter,
            Key.NumPadEnter -> {
              if (completionPromptFocusPrimary) {
                activateCompletionPromptNow()
              } else {
                cancelCompletionPromptByUser()
              }
              true
            }
            else -> false
          }
        }
        if (showUnfollowConfirm) {
          return@onPreviewKeyEvent when (event.key) {
            Key.Back -> {
              showUnfollowConfirm = false
              unfollowConfirmFocusedConfirm = false
              true
            }
            Key.DirectionLeft,
            Key.DirectionRight -> {
              unfollowConfirmFocusedConfirm = !unfollowConfirmFocusedConfirm
              showControls()
              true
            }
            Key.DirectionCenter,
            Key.Enter,
            Key.NumPadEnter -> {
              if (unfollowConfirmFocusedConfirm) {
                setUpFollowStatus(false)
              } else {
                showUnfollowConfirm = false
                unfollowConfirmFocusedConfirm = false
              }
              showControls()
              true
            }
            else -> true
          }
        }
        if (playerState !is PlayerScreenState.Ready && event.key != Key.Back) {
          return@onPreviewKeyEvent false
        }
        // 投币选择面板打开时，左右只切 1/2 枚，确认提交，返回取消。
        if (tripleActions.menuVisible) {
          return@onPreviewKeyEvent when (event.key) {
            Key.Back -> {
              tripleActions.closeCoinPanel()
              true
            }
            Key.DirectionLeft -> {
              tripleActions.onCoinPanelMove(-1)
              true
            }
            Key.DirectionRight -> {
              tripleActions.onCoinPanelMove(1)
              true
            }
            Key.DirectionUp,
            Key.DirectionDown -> {
              tripleActions.closeCoinPanel()
              true
            }
            Key.DirectionCenter,
            Key.Enter,
            Key.NumPadEnter -> {
              tripleActions.confirmCoinPanel()
              true
            }
            else -> true
          }
        }
        when (event.key) {
          Key.Back -> {
            closePanelOrControls()
            true
          }
          Key.Menu -> {
            // Phase 2：菜单键唤起上下文操作面板（画质 / 弹幕 / 倍速 / 选集 / UP主 / 相关）；已打开时返回收起。
            if (activePanel == PlayerPanel.None) {
              previewPositionMs = null
              controlsVisible = true
              openPanel(PlayerPanel.Main)
            } else {
              closePanelOrControls()
            }
            true
          }
          Key.DirectionCenter,
          Key.Enter,
          Key.NumPadEnter -> {
            // Phase 2：OK 键语义唯一——控制层激活当前焦点项；视频区切换播放/暂停。
            if (controlsVisible || activePanel != PlayerPanel.None || previewPositionMs != null) {
              activateFocusedOverlay()
              // 点赞/收藏等不改变控件显隐的点击，也要按“刚操作过”重新计时 4s。
              if (controlsVisible && activePanel == PlayerPanel.None && previewPositionMs == null) {
                showControls()
              }
            } else {
              togglePlayback()
            }
            true
          }
          Key.DirectionLeft -> {
            when {
              activePanel != PlayerPanel.None -> {
                when (activePanel) {
                  PlayerPanel.Quality,
                  PlayerPanel.Speed -> openPanel(PlayerPanel.Main)
                  PlayerPanel.Danmaku -> {
                    if (!adjustFocusedDanmakuSetting(-1)) {
                      openPanel(PlayerPanel.Main)
                    }
                  }
                  PlayerPanel.UpVideos -> {
                    if (focusedPanelIndex == UpFocusFollow) {
                      focusedPanelIndex = UpFocusSort
                      showControls()
                    } else {
                      closePanelOrControls()
                    }
                  }
                  else -> closePanelOrControls()
                }
              }
              previewPositionMs != null -> seekDirectlyFromRemote(-1)
              progressFocused -> updatePreviewSeek(-SeekStepMs, revealControls = true)
              controlsVisible -> moveFocusedControl(-1)
              else -> seekDirectlyFromRemote(-1)
            }
            true
          }
          Key.DirectionRight -> {
            when {
              activePanel != PlayerPanel.None -> {
                when {
                  activePanel == PlayerPanel.Main -> activateFocusedPanelItem()
                  activePanel == PlayerPanel.Content -> activateFocusedPanelItem()
                  activePanel == PlayerPanel.Danmaku -> adjustFocusedDanmakuSetting(1)
                  activePanel == PlayerPanel.UpVideos && focusedPanelIndex == UpFocusSort -> {
                    focusedPanelIndex = UpFocusFollow
                    showControls()
                  }
                }
              }
              previewPositionMs != null -> seekDirectlyFromRemote(1)
              progressFocused -> updatePreviewSeek(SeekStepMs, revealControls = true)
              controlsVisible -> moveFocusedControl(1)
              else -> seekDirectlyFromRemote(1)
            }
            true
          }
          Key.DirectionUp -> {
            when {
              activePanel != PlayerPanel.None -> changePanelFocus(-1)
              controlsVisible && !progressFocused -> {
                overlayFocusStateHolder.focusProgress()
                showControls()
              }
              else -> Unit
            }
            true
          }
          Key.DirectionDown -> {
            when {
              activePanel != PlayerPanel.None -> changePanelFocus(1)
	              playbackPaused && controlsVisible && progressFocused -> {
	                overlayFocusStateHolder.clearProgressFocus()
	                showControls()
	              }
              else -> toggleControlsFromRemoteMenu()
            }
            true
          }
          Key.MediaPlayPause -> {
            togglePlayback()
            true
          }
          else -> false
        }
      },
  ) {
    AndroidView(
      factory = { viewContext ->
        PlayerView(viewContext).apply {
          useController = false
          keepScreenOn = true
          resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
          setShutterBackgroundColor(android.graphics.Color.BLACK)
          this.player = player
          playerView = this
        }
      },
      update = { view ->
        view.keepScreenOn = true
        view.player = player
        playerView = view
      },
      modifier = Modifier.fillMaxSize(),
    )

    Box(
      modifier = Modifier
        .fillMaxSize(),
    ) {
      when (val state = playerState) {
        PlayerScreenState.Loading -> PlayerLoadingOverlay()
        is PlayerScreenState.Failed -> PlayerFailedOverlay(
          message = stringResource(R.string.player_failed_with_message, state.message),
          touchMode = touchMode,
          onRetry = {
            playerLoadStateHolder.retry()
          },
          onBack = ::exitPlayer,
        )
        is PlayerScreenState.Ready -> {
          PlayerDanmakuLayer(
            entries = danmakuEntries,
            settings = danmakuSettings,
            positionState = playbackPositionState,
            syncToken = danmakuSyncToken,
            isPlaying = playerActuallyPlaying && previewPositionMs == null && !completionReported,
            playbackSpeed = playbackSpeed,
            lowSpecMode = performancePolicy.lowSpecMode,
            modifier = Modifier.fillMaxSize(),
          )
          PlayerTouchGestureLayer(
            enabled = interactionMode == InteractionMode.Touch && playerExitJob?.isActive != true,
            activePanel = activePanel,
            controlsVisible = controlsVisible,
            previewPositionMs = previewPositionMs,
            completionReported = completionReported,
            showUnfollowConfirm = showUnfollowConfirm,
            playbackSpeed = playbackSpeed,
            player = player,
            audioManager = audioManager,
            activity = activity,
            onSingleTap = {
              if (activePanel != PlayerPanel.None || previewPositionMs != null || controlsVisible) {
                hideControlsForPlayback()
              } else {
                showControls()
              }
            },
            onDoubleTap = {
              togglePlayback()
            },
	            onSpeedBoostStart = {
	              cancelPendingCompletionAction()
	              player.setPlaybackSpeed(TouchSpeedBoostRate)
	              touchGestureStateHolder.showFeedback(PlayerTouchFeedbackType.SpeedBoost)
	            },
	            onSpeedBoostEnd = {
	              player.setPlaybackSpeed(playbackSpeed)
	              touchGestureStateHolder.clearFeedback()
	            },
	            onTouchSeekStart = {
	              touchGestureStateHolder.beginGestureSeek()
	              controlsVisible = false
	              overlayFocusStateHolder.clearProgressFocus()
	              cancelPendingCompletionAction()
	            },
	            onTouchSeekPreview = { targetMs, deltaMs ->
	              touchGestureStateHolder.updateGestureSeekDelta(deltaMs)
	              updatePreviewSeekTo(
	                targetMs = targetMs,
	                revealControls = false,
                snapToVideoshot = false,
              )
            },
	            onTouchSeekEnd = {
	              commitPreviewSeek(revealControls = false)
	              touchGestureStateHolder.clearSeek()
	              controlsVisible = false
	            },
	            onTouchSeekCancel = {
	              previewPositionMs = null
	              overlayFocusStateHolder.clearProgressFocus()
	              touchGestureStateHolder.clearSeek()
	            },
            onExitGesture = {
              exitPlayer()
            },
	            onBrightnessChanged = { percent ->
	              touchGestureStateHolder.showFeedback(PlayerTouchFeedbackType.Brightness, percent)
	            },
	            onVolumeChanged = { percent ->
	              touchGestureStateHolder.showFeedback(PlayerTouchFeedbackType.Volume, percent)
	            },
	            onTouchAdjustmentEnd = {
	              touchGestureStateHolder.clearFeedbackUnlessSpeedBoost()
	            },
            modifier = Modifier.fillMaxSize(),
          )
        if (touchMode) {
          PlayerPassiveStatusChrome(
            positionState = playbackPositionState,
            durationState = playbackDurationState,
            airJumpSegments = airJumpSegments,
            showClock = showClock && !controlsVisible,
            clockText = clockText,
            showMiniProgressBar = showMiniProgressBar && !controlsVisible,
          )
        } else {
          PlayerTvChrome(
            request = displayRequest,
            info = state.info,
            onlineCountText = onlineCountText,
            currentCodecText = currentCodecText,
            controlsVisible = controlsVisible,
            playing = playerActuallyPlaying,
            playbackSpeed = playbackSpeed,
            onControlActivated = { control -> activateControlFromUi(control) },
            focusedControl = focusedControl,
            progressFocused = progressFocused,
            danmakuSettings = danmakuSettings,
            positionState = playbackPositionState,
            durationState = playbackDurationState,
            bufferedPercentageState = playbackBufferedPercentageState,
            airJumpSegments = airJumpSegments,
            previewPositionMs = previewPositionMs,
            showClock = showClock,
            clockText = clockText,
            showMiniProgressBar = showMiniProgressBar,
            tripleActions = tripleActions,
            autoPlayLabel = when (autoPlayMode) {
              PlaybackAutoPlayMode.Smart -> "智能连播"
              PlaybackAutoPlayMode.ListLoop -> "列表循环"
              PlaybackAutoPlayMode.SingleLoop -> "单集循环"
              PlaybackAutoPlayMode.Stop -> "播完暂停"
            },
            qualityQuickLabel = state.info.qualitySummaryLabel,
            completionCountdownSeconds = completionCountdownSeconds,
          )
        }
        PlayerSharedOverlay(
          request = displayRequest,
          info = state.info,
          metadata = metadata,
          sidePanelVideos = sidePanelVideos,
          sidePanelLoading = sidePanelLoading,
          comments = comments,
          commentsLoading = commentsLoading,
          upVideoOrder = upVideoOrder,
          upFollowed = upFollowed,
          upFollowLoading = upFollowLoading,
          playbackPaused = playbackPaused,
          seekPreviewSpritesEnabled = seekPreviewSpritesEnabled,
          videoshotData = videoshotData,
          videoshotSprites = videoshotSprites,
          currentCodecText = currentCodecText,
          showUnfollowConfirm = showUnfollowConfirm,
          unfollowConfirmFocusedConfirm = unfollowConfirmFocusedConfirm,
          activePanel = activePanel,
          focusedPanelIndex = focusedPanelIndex,
          playbackSpeed = playbackSpeed,
          danmakuSettings = danmakuSettings,
          durationState = playbackDurationState,
          previewPositionMs = previewPositionMs,
          previewDeltaMs = if (touchGestureSeekActive) touchGestureSeekDeltaMs else null,
          onDismissPanel = if (touchMode) ::dismissTouchPanel else null,
          onSettingsRowClick = if (touchMode) ::activateTouchSettingsRow else null,
          onSettingsRowAdjust = if (touchMode) ::adjustTouchSettingsRow else null,
          onEpisodeClick = if (touchMode) ::activateTouchEpisode else null,
          onVideoClick = if (touchMode) ::activateTouchVideo else null,
          onUpSortClick = if (touchMode) ::activateTouchUpSort else null,
          onUpFollowClick = if (touchMode) ::activateTouchUpFollow else null,
          onUnfollowCancel = if (touchMode) ::cancelTouchUnfollow else null,
          onUnfollowConfirm = if (touchMode) {
            { setUpFollowStatus(false) }
          } else {
            null
          },
        )
        if (touchMode) {
          PlayerTouchOverlay(
            request = displayRequest,
            info = state.info,
            controlsVisible = controlsVisible,
            activePanel = activePanel,
            positionState = playbackPositionState,
            durationState = playbackDurationState,
            bufferedPercentageState = playbackBufferedPercentageState,
            airJumpSegments = airJumpSegments,
            previewPositionMs = previewPositionMs,
            showClock = showClock,
            clockText = clockText,
            onBack = {
              exitPlayer()
            },
	            onSeekStart = {
	              touchGestureStateHolder.beginSeek()
	              cancelPendingCompletionAction()
	            },
            onSeekPreview = { targetMs ->
              updatePreviewSeekTo(targetMs, revealControls = true)
            },
            onSeekCommit = { targetMs ->
	              updatePreviewSeekTo(targetMs, revealControls = false)
	              commitPreviewSeek(revealControls = false)
	              touchGestureStateHolder.endSeek()
	              controlsVisible = false
	            },
	            onSeekCancel = {
	              previewPositionMs = null
	              overlayFocusStateHolder.clearProgressFocus()
	              touchGestureStateHolder.endSeek()
	            },
            onPanelSelected = { panel ->
              openTouchPanel(panel)
            },
            modifier = Modifier.fillMaxSize(),
          )
        }
        touchGestureFeedback?.let { feedback ->
          if (feedback.type == PlayerTouchFeedbackType.SpeedBoost) {
            PlayerTouchSpeedBoostOverlay(
              modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = BiliSizing.PlayerTouchSpeedBoostTopPadding),
            )
          } else {
            PlayerTouchFeedbackOverlay(
              feedback = feedback,
              modifier = Modifier.align(Alignment.Center),
            )
          }
        }
        // vc151：三连菜单/结果提示画在所有浮层之后（最顶层 z 序）。
        // 菜单打开会暂停播放，而暂停图标在 PlayerSharedOverlay 里居中绘制；放在它之后才不会被盖住。
        PlayerTripleOverlay(tripleActions)
        completionPrompt?.let { prompt ->
          PlayerCompletionCountdownOverlay(
            prompt = prompt,
            primaryFocused = completionPromptFocusPrimary,
            onCancel = ::cancelCompletionPromptByUser,
            onPlayNow = ::activateCompletionPromptNow,
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(end = 28.dp, bottom = 92.dp),
          )
        }
      }
    }
    if (showClock && playerState !is PlayerScreenState.Ready) {
      ClockOverlay(
        clockText = clockText,
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(
            top = BiliSizing.ClockOverlayTopPadding,
            end = BiliSizing.ClockOverlayEndPadding,
          ),
        )
    }
    }
  }
}

private enum class PlayerCompletionKind {
  NextEpisode,
  NextVideo,
  Replay,
  Home,
  LoopStart,
}

private data class PlayerCompletionPrompt(
  val kind: PlayerCompletionKind = PlayerCompletionKind.NextVideo,
  val title: String,
  val request: PlaybackRequest? = null,
  val clearMetadata: Boolean = false,
  val exitHome: Boolean = false,
  val replay: Boolean = false,
  val secondsRemaining: Int = 0,
)

@Composable
private fun PlayerCompletionCountdownOverlay(
  prompt: PlayerCompletionPrompt,
  primaryFocused: Boolean,
  onCancel: () -> Unit,
  onPlayNow: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(20.dp)
  val headerRes = when (prompt.kind) {
    PlayerCompletionKind.NextEpisode -> R.string.player_completion_up_next_episode
    PlayerCompletionKind.NextVideo -> R.string.player_completion_up_next_video
    PlayerCompletionKind.Replay -> R.string.player_completion_replay_title
    PlayerCompletionKind.Home -> R.string.player_completion_home_title
    PlayerCompletionKind.LoopStart -> R.string.player_completion_loop_start_title
  }
  Column(
    modifier = modifier
      .width(400.dp)
      .clip(shape)
      .background(Color(0xF21A1A20))
      .border(1.dp, Color(0x40FB7299), shape)
      .padding(horizontal = 18.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier = Modifier
          .size(7.dp)
          .clip(RoundedCornerShape(50))
          .background(BiliColors.BiliPink),
      )
      Spacer(Modifier.width(8.dp))
      Text(
        text = stringResource(headerRes),
        color = BiliColors.BiliPink,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
      )
      Spacer(Modifier.weight(1f))
      if (!prompt.exitHome) {
        Text(
          text = stringResource(R.string.player_completion_countdown_wait, prompt.secondsRemaining),
          color = BiliColors.TextSecondary,
          fontSize = 13.sp,
        )
      }
    }
    Text(
      text = prompt.title,
      color = BiliColors.TextPrimary,
      fontSize = 18.sp,
      fontWeight = FontWeight.Bold,
      maxLines = 2,
      overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.End,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      CompletionActionButton(
        text = stringResource(R.string.player_completion_cancel),
        primary = false,
        focused = !primaryFocused,
        onClick = onCancel,
      )
      Spacer(Modifier.width(10.dp))
      CompletionActionButton(
        text = stringResource(R.string.player_completion_auto_play),
        primary = true,
        focused = primaryFocused,
        onClick = onPlayNow,
      )
    }
  }
}

@Composable
private fun CompletionActionButton(
  text: String,
  primary: Boolean,
  focused: Boolean,
  onClick: () -> Unit,
) {
  val shape = RoundedCornerShape(BiliRadius.Pill)
  val background = when {
    primary -> BiliColors.BiliPink
    focused -> Color(0x33FFFFFF)
    else -> Color(0x14FFFFFF)
  }
  val borderColor = when {
    focused && primary -> BiliColors.TextPrimary
    focused -> BiliColors.BiliPink
    primary -> Color(0x66FFFFFF)
    else -> Color(0x26FFFFFF)
  }
  val textColor = if (primary || focused) BiliColors.TextPrimary else BiliColors.TextSecondary
  Box(
    modifier = Modifier
      .clip(shape)
      .background(background)
      .border(if (focused) 2.dp else 1.dp, borderColor, shape)
      .clickable(onClick = onClick)
      .padding(horizontal = 18.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      color = textColor,
      fontSize = 14.sp,
      fontWeight = FontWeight.Bold,
    )
  }
}

@Composable
private fun PlayerLoadingOverlay() {
  Box(
    modifier = Modifier.fillMaxSize(),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(BiliSpacing.Lg),
    ) {
      CircularProgressIndicator(color = BiliColors.BiliPink)
      Text(
        text = stringResource(R.string.player_loading),
        color = BiliColors.TextPrimary,
        fontSize = BiliTypography.Body,
      )
    }
  }
}

@Composable
private fun PlayerFailedOverlay(
  message: String,
  touchMode: Boolean,
  onRetry: () -> Unit,
  onBack: () -> Unit,
) {
  Box(modifier = Modifier.fillMaxSize()) {
    FeedStatusScreen(
      message = message,
      actionLabel = stringResource(R.string.action_retry),
      onAction = onRetry,
    )
    if (touchMode) {
      PlayerFailedBackButton(
        onClick = onBack,
        modifier = Modifier
          .align(Alignment.TopStart)
          .padding(
            start = BiliSizing.PlayerTouchOverlayHorizontalPadding,
            top = BiliSizing.PlayerTouchTopPadding,
          ),
      )
    }
  }
}

@Composable
private fun PlayerFailedBackButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(BiliRadius.Pill)
  Box(
    modifier = modifier
      .size(BiliSizing.PlayerTouchBackButtonSize)
      .clip(shape)
      .background(BiliColors.PlayerPanel.copy(alpha = BiliFocus.PlayerTouchChromeBalancedSurfaceAlpha), shape)
      .border(
        width = BiliFocus.RestingBorderWidth,
        color = BiliColors.TextPrimary.copy(alpha = BiliFocus.PlayerTouchChromeBalancedBorderAlpha),
        shape = shape,
      )
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(R.drawable.ic_player_chevron_left),
      contentDescription = stringResource(R.string.player_control_back),
      tint = BiliColors.TextPrimary,
      modifier = Modifier.size(BiliSizing.PlayerTouchBackIconSize),
    )
  }
}

internal fun buildDashMediaItem(info: PlaybackInfo): MediaItem {
  return MediaItem.Builder()
    .setUri(buildDashManifest(info))
    .setMimeType(MimeTypes.APPLICATION_MPD)
    .build()
}

private fun buildDashManifest(info: PlaybackInfo): String {
  // 2026-12-27：MPD 只放「实际选中的那一条」视频轨和音轨。
  // 旧实现把同画质的 H.264/H.265/AV1 全塞进一个 AdaptationSet、把 AAC/杜比/FLAC 混在
  // 同一个 mimeType=audio/mp4 的 AdaptationSet：ExoPlayer 会按带宽自行挑，可能绕过我们的
  // 最高音质/首选编码，跨 codecs 混装也不符合 DASH 规范。
  val videoTrack = info.selectedVideoTrack
  val audioTrack = info.selectedAudioTrack
  val videoRepresentations = listOfNotNull(videoTrack).joinToString(separator = "\n") { track ->
    track.toRepresentation(adaptationSetId = "0", contentType = "video")
  }
  val audioRepresentations = listOfNotNull(audioTrack).joinToString(separator = "\n") { track ->
    track.toRepresentation(adaptationSetId = "1", contentType = "audio")
  }
  val durationSeconds = (info.durationMs / 1000L).coerceAtLeast(1L)
  val videoMimeType = videoTrack?.mimeType.orEmpty().ifBlank { "video/mp4" }
  val audioMimeType = audioTrack?.mimeType.orEmpty().ifBlank { "audio/mp4" }
  val audioSamplingRate = audioTrack?.audioSampleRate ?: 0
  val audioSamplingRateAttr = if (audioSamplingRate > 0) """ audioSamplingRate="$audioSamplingRate"""" else ""
  val audioChannelConfiguration = audioTrack?.audioChannelCount?.takeIf { channels -> channels > 0 }?.let { channels ->
    """<AudioChannelConfiguration schemeIdUri="urn:mpeg:dash:23003:3:audio_channel_configuration:2011" value="$channels" />"""
  }.orEmpty()
  return """
    <MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" mediaPresentationDuration="PT${durationSeconds}S" minBufferTime="PT1.5S" profiles="urn:mpeg:dash:profile:isoff-on-demand:2011">
      <Period duration="PT${durationSeconds}S">
        <AdaptationSet id="0" contentType="video" mimeType="$videoMimeType" segmentAlignment="true">
          $videoRepresentations
        </AdaptationSet>
        <AdaptationSet id="1" contentType="audio" mimeType="$audioMimeType" segmentAlignment="true"$audioSamplingRateAttr>
          $audioChannelConfiguration
          $audioRepresentations
        </AdaptationSet>
      </Period>
    </MPD>
  """.trimIndent()
    .toByteArray(Charsets.UTF_8)
    .let { bytes -> "data:application/dash+xml;base64,${android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)}" }
}

private fun PlaybackTrack.toRepresentation(adaptationSetId: String, contentType: String): String {
  val escapedUrl = baseUrl.escapeXml()
  val dimensions = if (contentType == "video") {
    """ width="$width" height="$height""""
  } else {
    ""
  }
  val frameRateAttr = if (contentType == "video" && frameRate > 0.0) {
    String.format(Locale.US, " frameRate=\"%.3f\"", frameRate)
  } else {
    ""
  }
  val sampleRateAttr = if (contentType == "audio" && audioSampleRate > 0) {
    """ audioSamplingRate="$audioSampleRate""""
  } else {
    ""
  }
  return """
    <Representation id="${adaptationSetId}_$id" bandwidth="$bandwidth" codecs="${codecs.escapeXml()}"$dimensions$frameRateAttr$sampleRateAttr>
      <BaseURL>$escapedUrl</BaseURL>
      <SegmentBase indexRange="${segmentBase.indexRange.escapeXml()}">
        <Initialization range="${segmentBase.initializationRange.escapeXml()}" />
      </SegmentBase>
    </Representation>
  """.trimIndent()
}

private fun String.escapeXml(): String {
  return replace("&", "&amp;")
    .replace("\"", "&quot;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
}

private fun VideoSummary.toPlaybackRequest(): PlaybackRequest {
  val advanceToNextEpisode = shouldAdvanceToNextHistoryEpisode()
  return PlaybackRequest(
    bvid = bvid,
    cid = cid,
    title = title,
    startPositionMs = progress
      .takeIf { progress -> progress > 0 && !isWatchCompleted() && !advanceToNextEpisode }
      ?.times(1000L) ?: 0L,
    ownerName = ownerName,
    ownerFace = ownerFace,
    ownerMid = ownerMid,
    viewCount = view,
    danmakuCount = danmaku,
    pubdate = pubdate,
    historyPage = historyPage,
    advanceToNextHistoryEpisode = advanceToNextEpisode,
    pgcEpId = pgcEpId,
  )
}

private suspend fun View?.capturePlaybackSurfaceFrame(): ImageBitmap? {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
    return null
  }
  val surfaceView = (this as? PlayerView)?.videoSurfaceView as? SurfaceView ?: return null
  val width = surfaceView.width.takeIf { it > 0 } ?: return null
  val height = surfaceView.height.takeIf { it > 0 } ?: return null
  // T-27：退出截帧只为转场过渡用，1920x1080 的 ARGB_8888≈8MB；RGB_565 直接砍半（4MB）。
  val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
  val copyResult = suspendCancellableCoroutine { continuation ->
    PixelCopy.request(
      surfaceView,
      bitmap,
      { result ->
        if (continuation.isActive) {
          continuation.resume(result)
        }
      },
      Handler(Looper.getMainLooper()),
    )
  }
  return bitmap
    .takeIf { copyResult == PixelCopy.SUCCESS && it.hasVisibleSamples() }
    ?.asImageBitmap()
}

private fun Bitmap.hasVisibleSamples(): Boolean {
  val columns = 16
  val rows = 9
  repeat(rows) { row ->
    val y = ((row + 0.5f) * height / rows).toInt().coerceIn(0, height - 1)
    repeat(columns) { column ->
      val x = ((column + 0.5f) * width / columns).toInt().coerceIn(0, width - 1)
      val pixel = getPixel(x, y)
      val red = pixel shr 16 and 0xFF
      val green = pixel shr 8 and 0xFF
      val blue = pixel and 0xFF
      if (maxOf(red, green, blue) > 8) {
        return true
      }
    }
  }
  return false
}

private tailrec fun Context.findActivity(): Activity? {
  return when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }
}

@Composable
private fun PlayerTouchGestureLayer(
  enabled: Boolean,
  activePanel: PlayerPanel,
  controlsVisible: Boolean,
  previewPositionMs: Long?,
  completionReported: Boolean,
  showUnfollowConfirm: Boolean,
  playbackSpeed: Float,
  player: ExoPlayer,
  audioManager: AudioManager?,
  activity: Activity?,
  onSingleTap: () -> Unit,
  onDoubleTap: () -> Unit,
  onSpeedBoostStart: () -> Unit,
  onSpeedBoostEnd: () -> Unit,
  onTouchSeekStart: () -> Unit,
  onTouchSeekPreview: (Long, Long) -> Unit,
  onTouchSeekEnd: () -> Unit,
  onTouchSeekCancel: () -> Unit,
  onExitGesture: () -> Unit,
  onBrightnessChanged: (Int) -> Unit,
  onVolumeChanged: (Int) -> Unit,
  onTouchAdjustmentEnd: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!enabled) return

  val density = LocalDensity.current
  val edgeSwipeWidthPx = with(density) { BiliSizing.PlayerTouchEdgeSwipeWidth.toPx() }
  val bottomGestureIgnoreHeightPx = with(density) { BiliSizing.PlayerTouchBottomGestureIgnoreHeight.toPx() }
  var speedBoostActive by remember { mutableStateOf(false) }

  fun endSpeedBoostIfNeeded() {
    if (speedBoostActive) {
      speedBoostActive = false
      onSpeedBoostEnd()
    }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .pointerInput(
        activePanel,
        controlsVisible,
        previewPositionMs,
        completionReported,
        showUnfollowConfirm,
        playbackSpeed,
      ) {
        detectTapGestures(
          onTap = {
            if (!showUnfollowConfirm) {
              onSingleTap()
            }
          },
          onDoubleTap = {
            if (!showUnfollowConfirm && activePanel == PlayerPanel.None && previewPositionMs == null && !completionReported) {
              endSpeedBoostIfNeeded()
              onDoubleTap()
            }
          },
          onLongPress = {
            if (
              !showUnfollowConfirm &&
              activePanel == PlayerPanel.None &&
              previewPositionMs == null &&
              !completionReported &&
              player.isPlaying
            ) {
              speedBoostActive = true
              onSpeedBoostStart()
            }
          },
          onPress = {
            try {
              tryAwaitRelease()
            } finally {
              endSpeedBoostIfNeeded()
            }
          },
        )
      }
      .pointerInput(
        activePanel,
        completionReported,
        showUnfollowConfirm,
        edgeSwipeWidthPx,
        bottomGestureIgnoreHeightPx,
        speedBoostActive,
      ) {
        var dragStart = Offset.Zero
        var dragTotal = Offset.Zero
        var dragMode: PlayerTouchDragMode? = null
        var initialSeekPositionMs = 0L
        var seekDurationMs = 0L
        var seekTargetMs = -1L
        var initialBrightness = TouchDefaultBrightness
        var initialVolume = 0
        var maxVolume = 1

        detectDragGestures(
          onDragStart = { offset ->
            dragStart = offset
            dragTotal = Offset.Zero
            dragMode = null
            initialSeekPositionMs = 0L
            seekDurationMs = 0L
            seekTargetMs = -1L
            initialBrightness = currentWindowBrightness(activity)
            maxVolume = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 1
            initialVolume = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC)?.coerceIn(0, maxVolume) ?: 0
            if (
              showUnfollowConfirm ||
              activePanel != PlayerPanel.None ||
              completionReported ||
              speedBoostActive ||
              offset.y > size.height - bottomGestureIgnoreHeightPx
            ) {
              dragMode = PlayerTouchDragMode.Ignored
            }
          },
          onDrag = { change, dragAmount ->
            if (dragMode == PlayerTouchDragMode.Ignored) {
              return@detectDragGestures
            }

            dragTotal += dragAmount
            val width = size.width.toFloat().coerceAtLeast(1f)
            val height = size.height.toFloat().coerceAtLeast(1f)
            if (dragMode == null) {
              val deltaX = abs(dragTotal.x)
              val deltaY = abs(dragTotal.y)
              dragMode = when {
                deltaX > deltaY -> {
                  if (dragStart.x > width - edgeSwipeWidthPx) {
                    PlayerTouchDragMode.EdgeBack
                  } else {
                    initialSeekPositionMs = player.currentPosition.takeIf { it >= 0L } ?: 0L
                    seekDurationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                    seekTargetMs = initialSeekPositionMs
                    onTouchSeekStart()
                    PlayerTouchDragMode.Seek
                  }
                }
                deltaY > deltaX -> {
                  if (dragStart.x < width / 2f) {
                    PlayerTouchDragMode.Brightness
                  } else {
                    PlayerTouchDragMode.Volume
                  }
                }
                else -> null
              }
            }

            when (dragMode) {
              PlayerTouchDragMode.Seek -> {
                change.consume()
                val seekChangeMs = ((dragTotal.x / width) * TouchSeekRangeMs).roundToLong()
                val maxSeek = seekDurationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                val nextTargetMs = (initialSeekPositionMs + seekChangeMs).coerceIn(0L, maxSeek)
                if (nextTargetMs != seekTargetMs) {
                  seekTargetMs = nextTargetMs
                  onTouchSeekPreview(nextTargetMs, nextTargetMs - initialSeekPositionMs)
                }
              }
              PlayerTouchDragMode.Brightness -> {
                change.consume()
                val nextBrightness = (initialBrightness + (-dragTotal.y / height))
                  .coerceIn(TouchMinimumBrightness, 1f)
                setWindowBrightness(activity, nextBrightness)
                onBrightnessChanged((nextBrightness * 100f).roundToInt().coerceIn(0, 100))
              }
              PlayerTouchDragMode.Volume -> {
                change.consume()
                val nextVolume = (initialVolume + ((-dragTotal.y / height) * maxVolume))
                  .roundToInt()
                  .coerceIn(0, maxVolume)
                audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, nextVolume, 0)
                val percent = ((nextVolume.toFloat() / maxVolume.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
                onVolumeChanged(percent)
              }
              PlayerTouchDragMode.EdgeBack -> {
                change.consume()
              }
              PlayerTouchDragMode.Ignored,
              null -> Unit
            }
          },
          onDragEnd = {
            val width = size.width.toFloat().coerceAtLeast(1f)
            when (dragMode) {
              PlayerTouchDragMode.Seek -> onTouchSeekEnd()
              PlayerTouchDragMode.Brightness,
              PlayerTouchDragMode.Volume -> onTouchAdjustmentEnd()
              PlayerTouchDragMode.EdgeBack -> {
                val commitDistancePx = edgeSwipeWidthPx * TouchEdgeBackCommitRatio
                val rightEdgeBack = dragStart.x > width - edgeSwipeWidthPx && dragTotal.x < -commitDistancePx
                if (rightEdgeBack) {
                  onExitGesture()
                }
              }
              PlayerTouchDragMode.Ignored,
              null -> Unit
            }
            dragMode = null
          },
          onDragCancel = {
            when (dragMode) {
              PlayerTouchDragMode.Seek -> onTouchSeekCancel()
              PlayerTouchDragMode.Brightness,
              PlayerTouchDragMode.Volume -> onTouchAdjustmentEnd()
              PlayerTouchDragMode.EdgeBack,
              PlayerTouchDragMode.Ignored,
              null -> Unit
            }
            dragMode = null
          },
        )
      },
  )
}

@Composable
private fun PlayerTouchFeedbackOverlay(
  feedback: PlayerTouchFeedback,
  modifier: Modifier = Modifier,
) {
  val performancePolicy = LocalBiliPerformancePolicy.current
  val refined = performancePolicy.cinematicVisualEffectsEnabled
  val shape = RoundedCornerShape(BiliRadius.Panel)
  val feedbackSize = when {
    performancePolicy.lowSpecMode -> BiliSizing.PlayerTouchFeedbackCompactSize
    refined -> BiliSizing.PlayerTouchFeedbackRefinedSize
    else -> BiliSizing.PlayerTouchFeedbackSize
  }
  val iconSize = if (refined) {
    BiliSizing.PlayerTouchFeedbackRefinedIconSize
  } else {
    BiliSizing.PlayerTouchFeedbackIconSize
  }
  val surfaceAlpha = when {
    performancePolicy.lowSpecMode -> BiliFocus.PlayerTouchFeedbackSmoothSurfaceAlpha
    refined -> BiliFocus.PlayerTouchFeedbackRefinedSurfaceAlpha
    else -> BiliFocus.PlayerTouchFeedbackBalancedSurfaceAlpha
  }
  val borderAlpha = when {
    performancePolicy.lowSpecMode -> BiliFocus.PlayerTouchFeedbackSmoothBorderAlpha
    refined -> BiliFocus.PlayerTouchFeedbackRefinedBorderAlpha
    else -> BiliFocus.PlayerTouchFeedbackBalancedBorderAlpha
  }
  val iconRes = when (feedback.type) {
    PlayerTouchFeedbackType.Brightness -> R.drawable.ic_player_brightness
    PlayerTouchFeedbackType.Volume -> R.drawable.ic_player_volume
    PlayerTouchFeedbackType.SpeedBoost -> R.drawable.ic_player_speed_boost
  }
  val contentDescription = when (feedback.type) {
    PlayerTouchFeedbackType.Brightness -> stringResource(R.string.player_touch_brightness, feedback.percent)
    PlayerTouchFeedbackType.Volume -> stringResource(R.string.player_touch_volume, feedback.percent)
    PlayerTouchFeedbackType.SpeedBoost -> stringResource(R.string.player_touch_speed_boost)
  }

  Box(
    modifier = modifier
      .size(feedbackSize)
      .clip(shape)
      .biliLiquidGlassSurface(
        enabled = refined && performancePolicy.liquidGlassCardsEnabled,
        shape = shape,
        surfaceColor = BiliColors.PlayerPanel.copy(alpha = surfaceAlpha),
        borderColor = BiliColors.TextPrimary.copy(alpha = borderAlpha),
        borderWidth = BiliFocus.RestingBorderWidth,
      )
      .background(
        color = BiliColors.Transparent,
        shape = RoundedCornerShape(BiliRadius.Panel),
      ),
    contentAlignment = Alignment.Center,
  ) {
    if (feedback.type != PlayerTouchFeedbackType.SpeedBoost) {
      PlayerTouchFeedbackProgressRing(
        percent = feedback.percent,
        modifier = Modifier
          .fillMaxSize()
          .padding(BiliSpacing.Sm),
      )
    }
    Icon(
      painter = painterResource(iconRes),
      contentDescription = contentDescription,
      tint = BiliColors.TextPrimary,
      modifier = Modifier.size(iconSize),
    )
  }
}

@Composable
private fun PlayerTouchSpeedBoostOverlay(
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(BiliSizing.PlayerTouchSpeedBoostHeight / 2)
  Row(
    modifier = modifier
      .size(
        width = BiliSizing.PlayerTouchSpeedBoostWidth,
        height = BiliSizing.PlayerTouchSpeedBoostHeight,
      )
      .background(
        color = BiliColors.PlayerPanel.copy(alpha = BiliFocus.PlayerTouchFeedbackBalancedSurfaceAlpha),
        shape = shape,
      )
      .border(
        width = BiliFocus.RestingBorderWidth,
        color = BiliColors.BiliPink.copy(alpha = BiliFocus.PlayerTouchFeedbackTrackAlpha),
        shape = shape,
      )
      .padding(
        horizontal = BiliSizing.PlayerTouchSpeedBoostHorizontalPadding,
        vertical = BiliSizing.PlayerTouchSpeedBoostVerticalPadding,
      ),
    horizontalArrangement = Arrangement.spacedBy(
      space = BiliSpacing.Sm,
      alignment = Alignment.CenterHorizontally,
    ),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      painter = painterResource(R.drawable.ic_player_speed_boost),
      contentDescription = stringResource(R.string.player_touch_speed_boost),
      tint = BiliColors.BiliPink,
      modifier = Modifier.size(BiliSizing.PlayerTouchSpeedBoostIconSize),
    )
    Text(
      text = stringResource(R.string.player_touch_speed_boost_badge),
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.PlayerStatus,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
    )
  }
}

@Composable
private fun PlayerTouchFeedbackProgressRing(
  percent: Int,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    val strokeWidth = BiliSizing.PlayerTouchFeedbackRingStroke.toPx()
    val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
    drawArc(
      color = BiliColors.TextPrimary.copy(alpha = BiliFocus.PlayerTouchFeedbackTrackAlpha),
      startAngle = -90f,
      sweepAngle = 360f,
      useCenter = false,
      style = stroke,
    )
    drawArc(
      color = BiliColors.BiliPink,
      startAngle = -90f,
      sweepAngle = percent.coerceIn(0, 100) * 3.6f,
      useCenter = false,
      style = stroke,
    )
  }
}

private fun currentWindowBrightness(activity: Activity?): Float {
  val brightness = activity?.window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
  return brightness.takeIf { value -> value >= 0f } ?: TouchDefaultBrightness
}

private fun setWindowBrightness(activity: Activity?, brightness: Float) {
  val window = activity?.window ?: return
  val attributes = window.attributes
  attributes.screenBrightness = brightness.coerceIn(TouchMinimumBrightness, 1f)
  window.attributes = attributes
}

private enum class PlayerTouchDragMode {
  Seek,
  Brightness,
  Volume,
  EdgeBack,
  Ignored,
}

private const val SeekStepMs = 10_000L

/** 拖动加速诊断日志（只在每次播放的头几条打）。 */
private const val SeekLogTag = "BiliTVNative:Seek"
private const val SeekLogLimit = 40
private const val SpeedMatchTolerance = 0.001f
private const val TouchSeekRangeMs = 90_000L
private const val TouchSpeedBoostRate = 2.0f
private const val TouchDefaultBrightness = 0.5f
private const val TouchMinimumBrightness = 0.02f
private const val TouchEdgeBackCommitRatio = 0.625f
private const val OnlineCountRefreshMs = 60_000L
private const val HiddenProgressPollMs = 1_000L
private const val ExitConfirmWindowMs = 3_000L
private const val ExitFrameTimeoutMs = 350L
private const val CompletedProgressSeconds = -1
private const val CompletionActionDelayMs = 3_000L
private const val PlayerWakeLockTimeoutMs = 10 * 60 * 1000L
private const val AirJumpWarningLeadMs = 3_500L
private const val AirJumpCompletionToastSuppressMs = 1_500L
private const val AirJumpRewindResetThresholdMs = 2_000L
private const val AirJumpRewindResetLeadMs = 1_000L
private const val PlayerDanmakuLogTag = "BiliTVNative:Danmaku"
private const val PlayerCompletionLogTag = "BiliTVNative:Completion"
private const val PreEndPromptPollMs = 200L

/** 无下一集时，提前这么多毫秒预取相关推荐，保证片尾前 5 秒弹卡时目标已就绪。 */
private const val RelatedPreloadBufferMs = 5_000L
