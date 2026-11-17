package com.kirin.bilitv.ui.featured

import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.kirin.bilitv.R
import com.kirin.bilitv.core.image.BiliImageSizing
import com.kirin.bilitv.core.image.buildVideoThumbnailRequest
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.model.durationText
import com.kirin.bilitv.core.player.AirJumpSegment
import com.kirin.bilitv.core.player.DanmakuEntry
import com.kirin.bilitv.core.player.DanmakuSettings
import com.kirin.bilitv.core.player.DanmakuSettingsStore
import com.kirin.bilitv.core.player.PlaybackCodecPreference
import com.kirin.bilitv.core.player.PlaybackQualityPreference
import com.kirin.bilitv.core.player.PlaybackRepository
import com.kirin.bilitv.core.settings.FeaturedCompletionBehavior
import com.kirin.bilitv.core.social.VideoInteractionRepository
import com.kirin.bilitv.ui.common.FeedStatusScreen
import com.kirin.bilitv.ui.i18n.convertChineseText
import com.kirin.bilitv.ui.player.MiniProgressBar
import com.kirin.bilitv.ui.player.PlayerDanmakuLayer
import com.kirin.bilitv.ui.player.PlayerPanel
import com.kirin.bilitv.ui.player.PlayerSettingsPanel
import com.kirin.bilitv.ui.player.PlayerTripleActions
import com.kirin.bilitv.ui.player.PlayerTripleOverlay
import com.kirin.bilitv.ui.player.PlayerSpeedOptions
import com.kirin.bilitv.ui.player.TripleMenuLikeIndex
import com.kirin.bilitv.ui.player.TvProgressBar
import com.kirin.bilitv.ui.player.toPlayerTime
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliMotion
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.LocalHomeColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlin.math.abs

@Stable
internal class FeaturedFocusState {
  var focusedVideoIndex by mutableIntStateOf(0)
  var focusedVideoKey by mutableStateOf("")

  fun clear() {
    focusedVideoIndex = 0
    focusedVideoKey = ""
  }
}

@Composable
internal fun FeaturedScreen(
  viewModel: FeaturedViewModel,
  focusState: FeaturedFocusState,
  firstItemFocusRequester: FocusRequester,
  manualRefreshKey: Int,
  restoreFocusRequestKey: Int,

  onRestoreFocusHandled: (Int) -> Unit,
  playbackRepository: PlaybackRepository,
  interactionRepository: VideoInteractionRepository,
  playbackHttpClient: OkHttpClient,
  codecPreference: PlaybackCodecPreference,
  qualityPreference: PlaybackQualityPreference,
  completionBehavior: FeaturedCompletionBehavior,
  danmakuSettingsStore: DanmakuSettingsStore,
  onMoveLeftToNav: () -> Boolean,
  sidebarRevealed: Boolean,
  onCollapseSidebar: () -> Unit,
  contentFocusRequestKey: Int,
  stopPlaybackKey: Int = 0,
) {
  val viewState by viewModel.viewState.collectAsStateWithLifecycle()

  LaunchedEffect(viewModel) {
    viewModel.loadFirstPageIfEmpty()
  }

  LaunchedEffect(viewModel, manualRefreshKey) {
    if (viewModel.refreshForManualKey(manualRefreshKey)) {
      focusState.clear()
    }
  }

  if (viewState.loading) {
    FeedStatusScreen(message = stringResource(R.string.featured_loading))
    return
  }
  if (viewState.failedMessage.isNotEmpty() && viewState.videos.isEmpty()) {
    FeedStatusScreen(
      message = stringResource(R.string.featured_failed_with_message, viewState.failedMessage),
      actionLabel = stringResource(R.string.action_retry),
      onAction = {
        focusState.clear()
        viewModel.retry()
      },
    )
    return
  }
  if (viewState.videos.isEmpty()) {
    FeedStatusScreen(message = stringResource(R.string.featured_empty))
    return
  }

  FeaturedInlineFeed(
    videos = viewState.videos,
    endReached = viewState.endReached,
    focusState = focusState,
    firstItemFocusRequester = firstItemFocusRequester,
    restoreFocusRequestKey = restoreFocusRequestKey,

    onRestoreFocusHandled = onRestoreFocusHandled,
    onLoadMore = viewModel::loadNextPage,
    playbackRepository = playbackRepository,
    interactionRepository = interactionRepository,
    playbackHttpClient = playbackHttpClient,
    codecPreference = codecPreference,
    qualityPreference = qualityPreference,
    completionBehavior = completionBehavior,
    danmakuSettingsStore = danmakuSettingsStore,
    onMoveLeftToNav = onMoveLeftToNav,
    sidebarRevealed = sidebarRevealed,
    onCollapseSidebar = onCollapseSidebar,
    contentFocusRequestKey = contentFocusRequestKey,
    stopPlaybackKey = stopPlaybackKey,
  )
}

@Composable
private fun FeaturedInlineFeed(
  videos: List<VideoSummary>,
  endReached: Boolean,
  focusState: FeaturedFocusState,
  firstItemFocusRequester: FocusRequester,
  restoreFocusRequestKey: Int,

  onRestoreFocusHandled: (Int) -> Unit,
  onLoadMore: () -> Unit,
  playbackRepository: PlaybackRepository,
  interactionRepository: VideoInteractionRepository,
  playbackHttpClient: OkHttpClient,
  codecPreference: PlaybackCodecPreference,
  qualityPreference: PlaybackQualityPreference,
  completionBehavior: FeaturedCompletionBehavior,
  danmakuSettingsStore: DanmakuSettingsStore,
  onMoveLeftToNav: () -> Boolean,
  sidebarRevealed: Boolean,
  onCollapseSidebar: () -> Unit,
  contentFocusRequestKey: Int,
  stopPlaybackKey: Int,
) {
  var activeIndex by rememberSaveable { mutableIntStateOf(0) }
  var manualNextToken by remember { mutableIntStateOf(0) }
  var stateText by remember { mutableStateOf("") }
  val contentFocusRequester = remember { FocusRequester() }

  // T-26：控件层状态。controlsVisible=信息层/进度条可见；menuOpen=遥控器菜单键钉住的控件层；
  // previewPositionMs=正在拖进度（非空时屏蔽上下切视频）。
  var controlsVisible by remember { mutableStateOf(false) }
  var menuOpen by remember { mutableStateOf(false) }
  var previewPositionMs by remember { mutableStateOf<Long?>(null) }
  var controlsTick by remember { mutableIntStateOf(0) }
  // 控件层亮起的单调时钟时刻：自动隐藏按「亮起后 4000ms」计时，而不是按协程启动时刻，
  // 避免换片卡顿让 recomposition 迟到、实际停留时间被拖长。
  var controlsShownAtMs by remember { mutableLongStateOf(0L) }
  var previewTick by remember { mutableIntStateOf(0) }
  val playerHandle = remember { FeaturedPlayerHandle() }

  // vc149：精选页同样支持一键三连。精选信息层没有控制栏可停靠点赞键，
  // 所以这里用「长按确认键 = 弹三连菜单」的等价手势，短按确认键仍然是播放/暂停（F4-B 终验行为不变）。
  val interactionScope = rememberCoroutineScope()
  val tripleContext = LocalContext.current
  val tripleActions = remember(interactionRepository, tripleContext) {
    PlayerTripleActions(
      context = tripleContext,
      scope = interactionScope,
      repository = interactionRepository,
      isPlaying = { playerHandle.player?.isPlaying == true },
      pausePlayback = { playerHandle.player?.pause() },
      resumePlayback = { playerHandle.player?.play() },
    )
  }
  var confirmPressArmed by remember { mutableStateOf(false) }

  val danmakuSettings by danmakuSettingsStore.settings.collectAsState(initial = DanmakuSettings())
  var danmakuEntries by remember { mutableStateOf<List<DanmakuEntry>>(emptyList()) }
  var danmakuSyncToken by remember { mutableLongStateOf(0L) }

  val performancePolicy = LocalBiliPerformancePolicy.current
  val airJumpSegments = remember { emptyList<AirJumpSegment>() }

  val restoredIndex = videos
    .indexOfFirst { video -> video.bvid == focusState.focusedVideoKey }
    .takeIf { index -> index >= 0 }
    ?: focusState.focusedVideoIndex.coerceIn(0, videos.lastIndex)
  LaunchedEffect(videos.size, restoreFocusRequestKey) {
    if (activeIndex > videos.lastIndex) {
      activeIndex = videos.lastIndex.coerceAtLeast(0)
    }
    if (restoreFocusRequestKey > 0) {
      activeIndex = restoredIndex.coerceIn(0, videos.lastIndex)
      onRestoreFocusHandled(restoreFocusRequestKey)
    }
  }

  // vc146 Bug3：精选页第 1 次返回 = 退出播放态（暂停并收起控件，停在当前帧），页面与焦点都不动。
  LaunchedEffect(stopPlaybackKey) {
    if (stopPlaybackKey > 0) {
      runCatching { playerHandle.player?.pause() }
      controlsVisible = false
      menuOpen = false
      previewPositionMs = null
      controlsShownAtMs = 0L
    }
  }

  // 首次进入即定位到内容区并开播；从设置返回时按记录的位置恢复。
  LaunchedEffect(Unit) {
    runCatching { contentFocusRequester.requestFocus() }
  }
  // F5：外壳要求把焦点收回内容区（进精选 / 侧栏收起），等一帧让侧栏动画与布局就位后再请求。
  LaunchedEffect(contentFocusRequestKey) {
    if (contentFocusRequestKey <= 0) {
      return@LaunchedEffect
    }
    withFrameNanos { }
    runCatching { contentFocusRequester.requestFocus() }
  }
  LaunchedEffect(firstItemFocusRequester) {
    focusState.focusedVideoIndex = activeIndex
  }

  val currentVideo = videos.getOrNull(activeIndex) ?: videos.first()
  val currentIndex = videos.indexOf(currentVideo).coerceAtLeast(0)

  // vc149：换片即刷新三连状态；离开精选页时取消在飞的充能/提示协程。
  LaunchedEffect(currentVideo.bvid) {
    tripleActions.sync(currentVideo.bvid)
  }
  DisposableEffect(tripleActions) {
    onDispose { tripleActions.dispose() }
  }

  // vc151 精选信息页（主人要求与普通播放页同逻辑）：
  // 未调出信息页时上下键直接切条；调出信息页（暂停 / 菜单键）后按下键把焦点送进控件行。
  var focusArea by remember { mutableStateOf(FeaturedFocusArea.Video) }
  var focusedControl by remember { mutableStateOf(FeaturedControl.Like) }
  var qualityPanelOpen by remember { mutableStateOf(false) }
  var qualityFocusIndex by remember { mutableIntStateOf(0) }
  // 精选里临时选的清晰度：只作用于本条视频，绝不写进用户画质偏好。
  var sessionQualityId by remember(currentVideo.bvid) { mutableStateOf<Int?>(null) }
  var playbackSpeed by remember(currentVideo.bvid) { mutableFloatStateOf(1f) }

  val playerPaused = playerHandle.player?.let { player ->
    !player.playWhenReady && player.playbackState != Player.STATE_IDLE
  } ?: false
  // 「信息页已调出」= 暂停中或菜单键常驻；自动亮起的那 4 秒不算，此时上下键仍是切条。
  val infoPinned = menuOpen || playerPaused

  fun showControls(stickyMenu: Boolean = false) {
    controlsVisible = true
    controlsShownAtMs = SystemClock.elapsedRealtime()
    if (stickyMenu) {
      menuOpen = true
    }
    controlsTick += 1
    if (DiagControlLogs) {
      Log.i(DiagControlLogTag, "show sticky=$stickyMenu t=${SystemClock.elapsedRealtime()} ms")
    }
  }

  fun hideControls() {
    // vc149：信息层收起时把三连菜单一起收掉（菜单自己会把暂停恢复），不留暂停残影。
    if (tripleActions.menuVisible) tripleActions.closeMenu()
    controlsVisible = false
    menuOpen = false
    previewPositionMs = null
    controlsShownAtMs = 0L
    // vc151：信息层收起即把焦点还给视频区，下次亮起不会残留在控件行上。
    focusArea = FeaturedFocusArea.Video
    if (DiagControlLogs) {
      Log.i(DiagControlLogTag, "hide t=${SystemClock.elapsedRealtime()} ms")
    }
  }

  // 长按在信息层隐藏时也能触发，菜单一出现就把信息层亮出来，避免「有菜单没遮挡层」。
  LaunchedEffect(tripleActions.menuVisible) {
    if (tripleActions.menuVisible) showControls()
  }

  fun commitPreviewSeek() {
    val preview = previewPositionMs ?: return
    previewPositionMs = null
    val player = playerHandle.player ?: return
    player.seekTo(preview.coerceAtLeast(0L))
    player.play()
    danmakuSyncToken += 1
    controlsShownAtMs = SystemClock.elapsedRealtime()
    controlsTick += 1
  }

  fun updatePreviewSeek(deltaMs: Long) {
    val player = playerHandle.player ?: return
    val duration = playerHandle.durationState.value.coerceAtLeast(0L)
    val base = previewPositionMs ?: player.currentPosition.coerceAtLeast(0L)
    val next = if (duration > 0L) {
      (base + deltaMs).coerceIn(0L, duration)
    } else {
      (base + deltaMs).coerceAtLeast(0L)
    }
    previewPositionMs = next
    previewTick += 1
    controlsVisible = true
    if (DiagControlLogs) {
      Log.i(
        DiagControlLogTag,
        "seekPreview delta=$deltaMs from=$base to=$next t=${SystemClock.elapsedRealtime()} ms",
      )
    }
  }

  fun togglePlayPause() {
    val player = playerHandle.player ?: return
    val wasPlaying = player.isPlaying
    if (wasPlaying) {
      player.pause()
    } else {
      player.play()
    }
    if (DiagControlLogs) {
      Log.i(
        DiagControlLogTag,
        "toggle request=${if (wasPlaying) "pause" else "play"} wasPlaying=$wasPlaying t=${SystemClock.elapsedRealtime()} ms",
      )
    }
  }

  fun moveFocusedControl(delta: Int) {
    val entries = FeaturedControl.entries
    val index = (entries.indexOf(focusedControl).coerceAtLeast(0) + delta)
      .coerceIn(0, entries.lastIndex)
    focusedControl = entries[index]
  }

  fun moveQualityFocus(delta: Int) {
    val count = playerHandle.infoState.value?.qualities?.size ?: 0
    if (count <= 0) return
    qualityFocusIndex = (qualityFocusIndex + delta).coerceIn(0, count - 1)
  }

  fun openQualityPanel() {
    // 取流还没回来就没有候选档位，别开一个空面板把按键全吃掉。
    val info = playerHandle.infoState.value ?: return
    qualityFocusIndex = info.qualities
      .indexOfFirst { it.id == info.selectedQuality.id }
      .coerceAtLeast(0)
    qualityPanelOpen = true
  }

  fun pickFocusedQuality() {
    val info = playerHandle.infoState.value ?: return
    val quality = info.qualities.getOrNull(qualityFocusIndex) ?: return
    sessionQualityId = quality.id
    qualityPanelOpen = false
  }

  /** 控件行确认：点赞/收藏是「按一次切换」，播/暂停、清晰度、弹幕、倍速直接生效。 */
  fun activateControl(control: FeaturedControl) {
    when (control) {
      FeaturedControl.Like -> tripleActions.toggleLike()
      FeaturedControl.Favorite -> tripleActions.toggleFavorite()
      FeaturedControl.PlayPause -> togglePlayPause()
      FeaturedControl.Quality -> openQualityPanel()
      FeaturedControl.Danmaku -> interactionScope.launch {
        danmakuSettingsStore.setEnabled(!danmakuSettings.enabled)
      }
      FeaturedControl.Speed -> {
        val currentIndex = PlayerSpeedOptions
          .indexOfFirst { abs(it - playbackSpeed) < SpeedMatchTolerance }
          .takeIf { it >= 0 } ?: 0
        playbackSpeed = PlayerSpeedOptions[(currentIndex + 1) % PlayerSpeedOptions.size]
        playerHandle.player?.setPlaybackSpeed(playbackSpeed)
      }
    }
    showControls()
  }

  fun moveBy(delta: Int) {
    val target = (currentIndex + delta).coerceIn(0, videos.lastIndex)
    if (target != currentIndex) {
      activeIndex = target
      focusState.focusedVideoIndex = target
      focusState.focusedVideoKey = videos[target].bvid
      // 切条解除菜单钉住；信息层交给新片首帧回调重新亮起（不在这里隐藏，避免旧片信息残留两套时序）。
      menuOpen = false
      if (DiagControlLogs) {
        Log.i(DiagControlLogTag, "switch delta=$delta from=$currentIndex to=$target t=${SystemClock.elapsedRealtime()} ms")
      }
    }
    if (delta > 0 && target >= videos.lastIndex - FeaturedLoadMoreFocusThreshold && !endReached) {
      onLoadMore()
    }
  }

  // 控件自动隐藏：4000ms（BiliMotion.PlayerControlsAutoHideMs）；菜单钉住或拖进度时不隐藏。
  // vc151：暂停时也不隐藏——主人要求「暂停 = 调出信息页」，此时按下键要能进控件行。
  LaunchedEffect(controlsVisible, menuOpen, previewPositionMs, controlsTick, playerPaused) {
    if (!controlsVisible || menuOpen || previewPositionMs != null || tripleActions.menuVisible || playerPaused) {
      return@LaunchedEffect
    }
    if (DiagControlLogs) {
      Log.i(DiagControlLogTag, "timer start tick=$controlsTick t=${SystemClock.elapsedRealtime()} ms")
    }
    val remainingMs = (controlsShownAtMs + BiliMotion.PlayerControlsAutoHideMs - SystemClock.elapsedRealtime())
      .coerceIn(0L, BiliMotion.PlayerControlsAutoHideMs)
    delay(remainingMs)
    controlsVisible = false
    if (DiagControlLogs) {
      Log.i(DiagControlLogTag, "autohide t=${SystemClock.elapsedRealtime()} ms")
    }
  }

  // 拖动后 1200ms 自动提交（BiliMotion.PlayerSeekPreviewAutoCommitMs）。
  LaunchedEffect(previewPositionMs, previewTick) {
    if (previewPositionMs == null) {
      return@LaunchedEffect
    }
    delay(BiliMotion.PlayerSeekPreviewAutoCommitMs)
    commitPreviewSeek()
  }

  // 弹幕：cid 变化 / 开关切换时重新拉取，并重置同步 token。
  LaunchedEffect(playerHandle.resolvedCidState.value, danmakuSettings.enabled, currentVideo.bvid) {
    val cid = playerHandle.resolvedCidState.value
    danmakuEntries = if (!danmakuSettings.enabled || cid <= 0L) {
      emptyList()
    } else {
      runCatching { playbackRepository.getDanmaku(cid) }.getOrDefault(emptyList())
    }
    danmakuSyncToken += 1
  }

  // 返回键：A 态（侧栏收起）唯一唤出侧栏的方式；B 态（侧栏已浮出）改为收起侧栏 + 焦点回视频，不退出应用。
  fun backToSidebar() {
    previewPositionMs = null
    hideControls()
    onMoveLeftToNav()
  }

  BackHandler {
    if (sidebarRevealed) {
      onCollapseSidebar()
    } else {
      backToSidebar()
    }
  }

  val featuredPlayerAreaDescription = stringResource(R.string.featured_player_area)
  Box(
    modifier = Modifier
      .fillMaxSize()
      .focusRequester(contentFocusRequester)
      .focusable()
      .semantics { contentDescription = featuredPlayerAreaDescription }
      .onPreviewKeyEvent { event ->
        val isConfirmKey = event.key == Key.DirectionCenter ||
          event.key == Key.Enter ||
          event.key == Key.NumPadEnter
        // vc149：长按确认键弹三连菜单，短按确认键仍是播放/暂停——差别只在「松手时执行」。
        // vc151：焦点在控件行的点赞键上时，松手改为「短按点赞/取消点赞」，不再动播放。
        if (event.type == KeyEventType.KeyUp) {
          if (isConfirmKey) {
            if (tripleActions.menuVisible) {
              confirmPressArmed = false
              tripleActions.onPressEnd(armShortLike = false)
              return@onPreviewKeyEvent true
            }
            if (confirmPressArmed) {
              confirmPressArmed = false
              val likeControlPress =
                focusArea == FeaturedFocusArea.Control && focusedControl == FeaturedControl.Like
              tripleActions.onPressEnd(armShortLike = likeControlPress)
              if (!likeControlPress) {
                togglePlayPause()
                showControls()
              }
              return@onPreviewKeyEvent true
            }
          }
          return@onPreviewKeyEvent false
        }
        if (event.type != KeyEventType.KeyDown) {
          return@onPreviewKeyEvent false
        }
        // vc151：清晰度面板打开时接管按键（同普通播放页的设置面板操作口径）。
        if (qualityPanelOpen) {
          return@onPreviewKeyEvent when (event.key) {
            Key.Back, Key.Menu, Key.DirectionLeft -> {
              qualityPanelOpen = false
              showControls()
              true
            }
            Key.DirectionUp -> {
              moveQualityFocus(-1)
              true
            }
            Key.DirectionDown -> {
              moveQualityFocus(1)
              true
            }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
              pickFocusedQuality()
              showControls()
              true
            }
            else -> true
          }
        }
        // vc149：三连菜单打开时接管全部方向键；上下/返回/确认以外的键一律吞掉，避免穿透到 seek/切条。
        if (tripleActions.menuVisible) {
          return@onPreviewKeyEvent when (event.key) {
            Key.Back -> {
              tripleActions.closeMenu()
              showControls()
              true
            }
            Key.DirectionLeft -> {
              tripleActions.onMenuMove(-1)
              true
            }
            Key.DirectionRight -> {
              tripleActions.onMenuMove(1)
              true
            }
            Key.DirectionUp,
            Key.DirectionDown -> {
              tripleActions.closeMenu()
              showControls()
              true
            }
            Key.DirectionCenter,
            Key.Enter,
            Key.NumPadEnter -> {
              if (tripleActions.menuIndex == TripleMenuLikeIndex) {
                tripleActions.onPressStart(armShortLike = true)
              } else {
                tripleActions.activateMenuItem()
              }
              true
            }
            else -> true
          }
        }
        if (DiagControlLogs && (event.key == Key.DirectionUp || event.key == Key.DirectionDown)) {
          // 注入时刻用系统 KeyEvent.eventTime（设备时钟域），用来量「按键→切条生效」的真实延迟。
          Log.i(
            DiagControlLogTag,
            "keyDown key=${event.key} eventTime=${event.nativeKeyEvent.eventTime} " +
              "now=${SystemClock.elapsedRealtime()} ms",
          )
        }
        when (event.key) {
          Key.Menu -> {
            if (menuOpen) {
              hideControls()
              focusArea = FeaturedFocusArea.Video
            } else {
              showControls(stickyMenu = true)
            }
            true
          }
          Key.DirectionUp -> {
            // vc151 主人原话：未调出信息页（未暂停/未菜单键）时上下键直接上滑下滑；
            // 调出信息页后，方向键在信息页内部走：控件 → 进度条 → 视频区。
            when {
              focusArea == FeaturedFocusArea.Control -> {
                focusArea = FeaturedFocusArea.Progress
                showControls()
                true
              }
              focusArea == FeaturedFocusArea.Progress -> {
                focusArea = FeaturedFocusArea.Video
                showControls()
                true
              }
              else -> {
                moveBy(-1)
                true
              }
            }
          }
          Key.DirectionDown -> {
            when {
              focusArea == FeaturedFocusArea.Control -> {
                // 控件行再往下 = 退出控件，回视频区（信息页保持）。
                focusArea = FeaturedFocusArea.Video
                showControls()
                true
              }
              infoPinned -> {
                // 信息页已调出：按下键把焦点跳进「点赞 / 暂停」这些功能上（主人要求的确切行为）。
                focusArea = FeaturedFocusArea.Control
                showControls()
                true
              }
              else -> {
                moveBy(1)
                true
              }
            }
          }
          Key.MediaPlayPause -> {
            togglePlayPause()
            showControls()
            true
          }
          Key.Back -> {
            // F5：侧栏已浮出时返回 = 收起侧栏 + 焦点回视频；未浮出时返回 = 唤出侧栏（唯一唤出方式）。
            if (sidebarRevealed) {
              onCollapseSidebar()
            } else {
              backToSidebar()
            }
            true
          }
          Key.DirectionLeft -> {
            // 控件行内左右移动焦点；其余情况仍是 ±10s seek（F5 的左右对称 seek 口径不变）。
            if (focusArea == FeaturedFocusArea.Control) {
              moveFocusedControl(-1)
              showControls()
            } else {
              updatePreviewSeek(-FeaturedSeekStepMs)
            }
            true
          }
          Key.DirectionRight -> {
            if (focusArea == FeaturedFocusArea.Control) {
              moveFocusedControl(1)
              showControls()
            } else {
              updatePreviewSeek(FeaturedSeekStepMs)
            }
            true
          }
          Key.DirectionCenter,
          Key.NumPadEnter,
          Key.Enter -> {
            when {
              focusArea == FeaturedFocusArea.Control -> {
                if (focusedControl == FeaturedControl.Like) {
                  // 点赞键同样支持长按开三连：按下先挂判定，松手执行短按点赞。
                  confirmPressArmed = true
                  tripleActions.onPressStart(armShortLike = true)
                } else {
                  activateControl(focusedControl)
                }
                true
              }
              previewPositionMs != null -> {
                commitPreviewSeek()
                true
              }
              // F4-B：确认键 = 播放/暂停，并把信息层亮出来。
              // 例外：手动确认模式下本条已播完（endedPendingConfirm），确认键优先吃「播下一条」的既有语义。
              playerHandle.endedPendingConfirm.value &&
                completionBehavior == FeaturedCompletionBehavior.Manual -> {
                playerHandle.endedPendingConfirm.value = false
                manualNextToken += 1
                true
              }
              else -> {
                // vc149：按下先挂长按判定，松手才执行播放/暂停——按满 380ms 则改为弹出三连菜单。
                confirmPressArmed = true
                tripleActions.onPressStart(armShortLike = false)
                true
              }
            }
          }
          else -> false
        }
      },
  ) {
    // 视频：整屏铺满（精选页由 AppShell 走沉浸态，侧栏改成浮层，不再占位、不再有内容内边距）。
    val videoSize = playerHandle.videoSizeState.value
    val videoAspect = if (videoSize.width > 0 && videoSize.height > 0) {
      videoSize.width.toFloat() / videoSize.height.toFloat()
    } else {
      FeaturedDefaultAspect
    }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      // SurfaceView 本体不裁切、不缩放、不做变换（AGENTS.md），所以片源比例等于整屏比例时直接铺满；
      // 只有比例不一致（4:3 / 竖屏 / 超宽）时才等比缩到片源比例居中，剩下的区域用封面静态暗化延展补满，
      // 这样既不会拉伸变形，也不会再出现一圈纯黑幕布。
      val boxAspect = maxWidth.value / maxHeight.value
      val aspectMismatch = kotlin.math.abs(videoAspect - boxAspect) > FeaturedAspectTolerance
      val widthLimited = maxWidth.value / videoAspect <= maxHeight.value
      val videoWidth = if (widthLimited) maxWidth else (maxHeight.value * videoAspect).dp
      val videoHeight = if (widthLimited) (maxWidth.value / videoAspect).dp else maxHeight
      if (aspectMismatch) {
        FeaturedVideoBackdrop(pic = currentVideo.pic, modifier = Modifier.fillMaxSize())
      }
      Box(
        modifier = Modifier
          .align(Alignment.Center)
          .then(
            if (aspectMismatch) {
              Modifier.size(width = videoWidth, height = videoHeight)
            } else {
              Modifier.fillMaxSize()
            },
          ),
      ) {
        FeaturedInlinePlayer(
          video = currentVideo,
          playbackRepository = playbackRepository,
          playbackHttpClient = playbackHttpClient,
          codecPreference = codecPreference,
          qualityPreference = qualityPreference,
          completionBehavior = completionBehavior,
          manualNextToken = manualNextToken,
          handle = playerHandle,
          onAutoNext = { moveBy(1) },
          onStateText = { text -> stateText = text },
          // 首帧即亮出标题信息层，之后交给 4s 自动隐藏；菜单键可钉住重看。
          onVideoStarted = { showControls() },
          qualityOverrideId = sessionQualityId,
        )

        // 弹幕：与全屏同一个 PlayerDanmakuLayer，开关沿用现有设置。
        PlayerDanmakuLayer(
          entries = danmakuEntries,
          settings = danmakuSettings,
          positionState = playerHandle.positionState,
          syncToken = danmakuSyncToken,
          isPlaying = playerHandle.isPlayingState.value,
          playbackSpeed = 1f,
          lowSpecMode = performancePolicy.lowSpecMode,
        )
      }

      // 控件层：隐藏时只剩极简 mini 进度条（与全屏一致）。
      if (!controlsVisible) {
        MiniProgressBar(
          positionState = playerHandle.positionState,
          durationState = playerHandle.durationState,
          airJumpSegments = airJumpSegments,
          modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(horizontal = BiliSpacing.Xxl),
        )
      }

      // 信息层：只有一套渲染分支，自动亮起 / 菜单钉住 / 切条 / 播完共用；
      // 淡入淡出走 AnimatedVisibility（动画结束直接不组合内容，不用 graphicsLayer alpha 离屏层）。
      AnimatedVisibility(
        visible = controlsVisible,
        enter = fadeIn(animationSpec = tween(durationMillis = BiliMotion.OverlayMs)),
        exit = fadeOut(animationSpec = tween(durationMillis = BiliMotion.OverlayMs)),
      ) {
        Box(modifier = Modifier.fillMaxSize()) {
          // 顶部信息层：标题 + UP主/时长/播放量，两行封顶（第三行状态行已删，3 米外读不出）。
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .align(Alignment.TopStart)
              .background(
                // 顶部 scrim：前 72% 保持 OverlayStrong 不衰减，保证标题压得住视频大字号字幕与弹幕。
                Brush.verticalGradient(
                  colorStops = arrayOf(
                    0.0f to BiliColors.OverlayStrong,
                    0.72f to BiliColors.OverlayStrong,
                    1.0f to BiliColors.OverlayTransparent,
                  ),
                ),
              )
              .padding(horizontal = BiliSpacing.Xxl, vertical = BiliSpacing.Xxl),
          ) {
            Text(
              text = convertChineseText(currentVideo.title),
              color = LocalHomeColors.current.textPrimary,
              fontSize = BiliTypography.ScreenTitle,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(BiliSpacing.Sm))
            Text(
              text = listOf(
                convertChineseText(currentVideo.ownerName),
                currentVideo.durationText(),
                stringResource(R.string.featured_info_views, currentVideo.view),
              ).filter { text -> text.isNotBlank() }.joinToString(separator = MetaSeparator),
              color = LocalHomeColors.current.textSecondary,
              fontSize = BiliTypography.PlayerMeta,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          // 底部操作层：进度条 + 时间 / 控件行 / 提示（vc151：与普通播放页同一套控件语义）
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .align(Alignment.BottomStart)
              .background(
                Brush.verticalGradient(
                  colorStops = arrayOf(
                    0.0f to BiliColors.OverlayTransparent,
                    0.28f to BiliColors.OverlayStrong,
                    1.0f to BiliColors.OverlayStrong,
                  ),
                ),
              )
              .padding(horizontal = BiliSpacing.Xxl, vertical = BiliSpacing.Xxl),
          ) {
            Column {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                  text = formatFeaturedTime(previewPositionMs ?: playerHandle.positionState.value),
                  color = LocalHomeColors.current.textPrimary,
                  fontSize = BiliTypography.Body,
                  fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.width(BiliSpacing.Sm))
                TvProgressBar(
                  positionState = playerHandle.positionState,
                  durationState = playerHandle.durationState,
                  bufferedPercentageState = playerHandle.bufferedState,
                  airJumpSegments = airJumpSegments,
                  isFocused = focusArea == FeaturedFocusArea.Progress,
                  previewPositionMs = previewPositionMs,
                  modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(BiliSpacing.Sm))
                Text(
                  text = formatFeaturedTime(playerHandle.durationState.value),
                  color = LocalHomeColors.current.textSecondary,
                  fontSize = BiliTypography.Body,
                )
              }
              Spacer(modifier = Modifier.height(BiliSpacing.Md))
              FeaturedControlBar(
                playing = playerHandle.isPlayingState.value,
                liked = tripleActions.liked,
                favorited = tripleActions.favorited,
                chargeProgress = tripleActions.chargeProgress,
                danmakuEnabled = danmakuSettings.enabled,
                speed = playbackSpeed,
                focusedControl = if (focusArea == FeaturedFocusArea.Control) focusedControl else null,
                onActivate = { control -> activateControl(control) },
              )
              Spacer(modifier = Modifier.height(BiliSpacing.Sm))
              Text(
                text = buildHintText(
                  completionBehavior = completionBehavior,
                  index = currentIndex,
                  total = videos.size,
                  stateText = stateText,
                ),
                color = LocalHomeColors.current.textSecondary,
                fontSize = BiliTypography.Body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      // vc151：清晰度面板与普通播放页同一个组件（同一个视觉、同一套操作），只把数据源换成精选内嵌播放器。
      if (qualityPanelOpen) {
        val playbackInfo = playerHandle.infoState.value
        if (playbackInfo != null) {
          PlayerSettingsPanel(
            activePanel = PlayerPanel.Quality,
            focusedIndex = qualityFocusIndex,
            info = playbackInfo,
            currentCodecText = "",
            playbackSpeed = playbackSpeed,
            danmakuSettings = danmakuSettings,
            onRowClick = { index ->
              qualityFocusIndex = index
              pickFocusedQuality()
              showControls()
            },
            modifier = Modifier.align(Alignment.CenterEnd),
          )
        }
      }

      // vc149：三连菜单/结果提示独立于信息层显隐——菜单打开即把信息层顶起来，成功提示还能留在画面上。
      PlayerTripleOverlay(tripleActions)
    }
  }
}

/**
 * 非 16:9 片源的背景延展：把片源封面按比例铺满整屏再叠一层静态暗化。
 *
 * 只在片源比例与整屏不一致时才组合，且是一次性静态图层（不模糊、不每帧重算、不留纯黑），
 * 用来替代主人骂的那圈黑幕布。
 */
@Composable
private fun FeaturedVideoBackdrop(pic: String, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  Box(modifier = modifier.background(BiliColors.Background)) {
    if (pic.isNotBlank()) {
      AsyncImage(
        model = remember(pic) {
          buildVideoThumbnailRequest(
            context = context,
            url = pic,
            widthPx = BiliImageSizing.FeaturedVideoThumbnailWidthPx,
            heightPx = BiliImageSizing.FeaturedVideoThumbnailHeightPx,
          )
        },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alpha = BiliColors.VideoBackdropAlpha,
        // 封面自带的暗边（竖屏片源的左右留黑最明显）会被 50% alpha 变成近纯黑竖带，
        // 这里静态放大一点把暗边裁出屏幕，避免「细黑边又回来」。
        modifier = Modifier
          .fillMaxSize()
          .graphicsLayer {
            scaleX = BiliColors.VideoBackdropCoverScale
            scaleY = BiliColors.VideoBackdropCoverScale
          },
      )
    }
  }
}

@Composable
private fun buildHintText(  completionBehavior: FeaturedCompletionBehavior,
  index: Int,
  total: Int,
  stateText: String,
): String {
  val position = "${index + 1}/$total"
  return when (completionBehavior) {
    FeaturedCompletionBehavior.Loop ->
      stringResource(R.string.featured_hint_loop, position)
    FeaturedCompletionBehavior.AutoNext ->
      stringResource(R.string.featured_hint_auto_next, position)
    FeaturedCompletionBehavior.Manual ->
      stringResource(R.string.featured_hint_manual, position)
  } + stateText.takeIf { text -> text.isNotBlank() }?.let { text -> "  ·  $text" }.orEmpty()
}

/** 位置/时长显示：mm:ss / h:mm:ss，与全屏播放器同一格式。 */
private fun formatFeaturedTime(positionMs: Long): String {
  val totalSeconds = (positionMs.coerceAtLeast(0L) / 1000L)
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  return if (hours > 0L) {
    "%d:%02d:%02d".format(hours, minutes, seconds)
  } else {
    "%02d:%02d".format(minutes, seconds)
  }
}

private const val FeaturedLoadMoreFocusThreshold = 2
private const val FeaturedSeekStepMs = 10_000L
private const val MetaSeparator = "  ·  "

/** 片源比例未知时按 16:9 处理：避免首帧前后多一次 SurfaceView 尺寸跳变。 */
private const val FeaturedDefaultAspect = 16f / 9f

/** 片源比例与整屏比例差小于该值视为同比例（16:9 的浮点舍入不会触发重排）。 */
private const val FeaturedAspectTolerance = 0.02f
/** vc151：倍速档位的浮点比较容差（1.0x/1.25x 这类值不能被 0.01 的误差判成不同档）。 */
private const val SpeedMatchTolerance = 0.001f

/**
 * 控件层时间戳诊断：只在 logcat 打 show/hide 时间，用于核对 4000ms 自动隐藏与 Menu 钉住，
 * 不改任何可见行为；排查完可置 false。
 */
private const val DiagControlLogs = false
private const val DiagControlLogTag = "FeaturedControlsDiag"
