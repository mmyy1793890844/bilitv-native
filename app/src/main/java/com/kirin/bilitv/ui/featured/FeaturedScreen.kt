package com.kirin.bilitv.ui.featured

import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.SideEffect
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
import com.kirin.bilitv.core.player.PlaybackRequest
import com.kirin.bilitv.core.player.PlaybackVideoMetadata
import com.kirin.bilitv.core.settings.FeaturedCompletionBehavior
import com.kirin.bilitv.core.social.VideoInteractionRepository
import com.kirin.bilitv.ui.common.ClockOverlay
import com.kirin.bilitv.ui.common.FeedStatusScreen
import com.kirin.bilitv.ui.common.currentClockMinuteKey
import com.kirin.bilitv.ui.common.currentClockText
import com.kirin.bilitv.ui.i18n.convertChineseText
import com.kirin.bilitv.ui.player.DanmakuSettingsRowCount
import com.kirin.bilitv.ui.player.MiniProgressBar
import com.kirin.bilitv.ui.player.PlayerControl
import com.kirin.bilitv.ui.player.PlayerControlRow
import com.kirin.bilitv.ui.player.SeekAccelerator
import com.kirin.bilitv.ui.player.PlayerDanmakuLayer
import com.kirin.bilitv.ui.player.PlayerEpisodesPanel
import com.kirin.bilitv.ui.player.PlayerKeyHint
import com.kirin.bilitv.ui.player.PlayerMainRow
import com.kirin.bilitv.ui.player.PlayerMetaItem
import com.kirin.bilitv.ui.player.PlayerPanel
import com.kirin.bilitv.ui.player.PlayerProgressRow
import com.kirin.bilitv.ui.player.PlayerSettingsPanel
import com.kirin.bilitv.ui.player.PlayerTripleActions
import com.kirin.bilitv.ui.player.PlayerTripleOverlay
import com.kirin.bilitv.ui.player.PlayerVideoListPanel
import com.kirin.bilitv.ui.player.UpVideoOrderLatest
import com.kirin.bilitv.ui.player.PlayerSpeedOptions
import com.kirin.bilitv.ui.player.TripleMenuLikeIndex
import com.kirin.bilitv.ui.player.adjustDanmakuSettings
import com.kirin.bilitv.ui.player.formatCompactCountText
import com.kirin.bilitv.ui.player.pubdateText
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliMotion
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlin.math.abs

/**
 * UIUX-01：精选页覆盖层（设置面板 / 三连菜单）对返回键的优先拦截。
 * 壳层根节点的 onPreviewKeyEvent 比页面更早拿到 Back，所以在它调用 handleShellBack 之前先问这里：
 * 返回 true = 覆盖层已消费（只关面板，不退页）；false = 没有覆盖层，走壳层原有退出逻辑。
 */
@Stable
internal class FeaturedBackInterceptor {
  var handler: (() -> Boolean)? = null
}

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
  videoRepository: com.kirin.bilitv.core.network.VideoRepository,
  interactionRepository: VideoInteractionRepository,
  /** UIUX-02：从精选内容入口跳到普通播放页（UP主视频不在推荐流里时）。 */
  onOpenVideo: (VideoSummary) -> Unit,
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
  /** 设置里的「显示时钟」：精选页右上角常驻时间沿用同一开关。 */
  showClock: Boolean = true,
  /** 长按菜单键换一批：由壳层把 featuredManualRefreshKey 自增，复用既有的刷新链路。 */
  onRequestRefresh: () -> Unit = {},
  backInterceptor: FeaturedBackInterceptor? = null,
) {
  val viewState by viewModel.viewState.collectAsStateWithLifecycle()

  LaunchedEffect(viewModel) {
    // 以前只在「首屏为空」时拉一次，导致 ViewModel 存活期间永远是同一批 20 条。
    // 现在按陈旧阈值静默换一批，主人重新点开精选能看到新内容。
    viewModel.refreshIfStale(FeaturedAutoRefreshStaleMs)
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
    videoRepository = videoRepository,
    interactionRepository = interactionRepository,
    onOpenVideo = onOpenVideo,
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
    showClock = showClock,
    onRequestRefresh = onRequestRefresh,
    backInterceptor = backInterceptor,
    onWatchFeedback = viewModel::onWatchFeedback,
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
  videoRepository: com.kirin.bilitv.core.network.VideoRepository,
  interactionRepository: VideoInteractionRepository,
  /** UIUX-02：从精选内容入口跳到普通播放页（UP主视频不在推荐流里时）。 */
  onOpenVideo: (VideoSummary) -> Unit,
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
  showClock: Boolean = true,
  onRequestRefresh: () -> Unit = {},
  backInterceptor: FeaturedBackInterceptor? = null,
  /** 口味回流：这一条播了多久，切条/退出时交回 ViewModel 更新本地口味档案。 */
  onWatchFeedback: (bvid: String, ownerMid: Long, title: String, watchedMs: Long, durationMs: Long) -> Unit =
    { _, _, _, _, _ -> },
) {
  var activeIndex by rememberSaveable { mutableIntStateOf(0) }
  var manualNextToken by remember { mutableIntStateOf(0) }
  var stateText by remember { mutableStateOf("") }
  // 拖动加速的诊断计数：只在本次页面存活的头几条打日志。
  var seekLogCount by remember { mutableIntStateOf(0) }
  // 意外暂停自愈的打点次数（每次进页面只打前几条，避免刷满 logcat）。
  var pauseWatchLogCount by remember { mutableIntStateOf(0) }
  val contentFocusRequester = remember { FocusRequester() }

  // T-26：控件层状态。controlsVisible=信息层/进度条可见；menuOpen=遥控器菜单键钉住的控件层；
  // previewPositionMs=正在拖进度（非空时屏蔽上下切视频）。
  var controlsVisible by remember { mutableStateOf(false) }
  var menuOpen by remember { mutableStateOf(false) }
  var previewPositionMs by remember { mutableStateOf<Long?>(null) }
  // 左右键长按加速（与全屏播放器同一套算法）：单按 10s 级别，按住最多 ×16。
  val seekAccelerator = remember { SeekAccelerator() }
  // UIUX-01：精选也走与普通播放完全同一套设置面板（Main / Quality / Danmaku / Speed）。
  var activePanel by remember { mutableStateOf(PlayerPanel.None) }
  var panelFocusIndex by remember { mutableIntStateOf(0) }
  var controlsTick by remember { mutableIntStateOf(0) }
  // 控件层亮起的单调时钟时刻：自动隐藏按「亮起后 4000ms」计时，而不是按协程启动时刻，
  // 避免换片卡顿让 recomposition 迟到、实际停留时间被拖长。
  var controlsShownAtMs by remember { mutableLongStateOf(0L) }
  var controlsHideDelayMs by remember { mutableLongStateOf(BiliMotion.PlayerControlsAutoHideMs) }
  var previewTick by remember { mutableIntStateOf(0) }
  // 右上角常驻时间：不走信息层显隐，与全屏播放器同一套分钟轮转。
  var clockText by remember { mutableStateOf(currentClockText()) }
  var clockMinuteKey by remember { mutableLongStateOf(currentClockMinuteKey()) }
  LaunchedEffect(showClock) {
    if (!showClock) return@LaunchedEffect
    while (true) {
      val nextClockMinuteKey = currentClockMinuteKey()
      if (nextClockMinuteKey != clockMinuteKey) {
        clockMinuteKey = nextClockMinuteKey
        clockText = currentClockText()
      }
      delay(ClockTickIntervalMs)
    }
  }
  // 菜单键长按 = 换一批（刷新推荐首屏）。短按仍是原来的信息层开关，松手时才判定按住时长。
  var menuHoldArmed by remember { mutableStateOf(false) }
  var menuHoldStartMs by remember { mutableLongStateOf(0L) }
  // UIUX-01：首次进入精选的 3 秒轻提示（控件层亮起后由信息层内的 hint 接管）。
  var firstEntryHintVisible by remember { mutableStateOf(true) }
  val playerHandle = remember { FeaturedPlayerHandle() }

  LaunchedEffect(Unit) {
    delay(BiliMotion.PlayerHintFirstEntryMs)
    firstEntryHintVisible = false
  }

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
      // FIX-TRIPLE-PAUSE-MARK（2026-11-24）：三连暂停必须带 userPaused 标记。
      // 旧写法裸调 player.pause()，面板被切条/返回键顶掉时配对的 resume 丢失，
      // 只能靠每秒自愈在 1~2 秒后把画面拉回来——主人看到的「播着播着自己停一下又继续」。
      // 现在 pause 即置位：自愈不会误救；closeMenu 的正常配对 resume 走 playByUser 清标记；
      // 切条时装载链路也会清标记并 play()，所以菜单被顶掉也不会永久停住。
      pausePlayback = { playerHandle.pauseByUser() },
      resumePlayback = { playerHandle.playByUser() },
    )
  }
  var confirmPressArmed by remember { mutableStateOf(false) }
  // vc152 问题C4：正常播放态返回只弹「再按一次退出」，不暂停、不亮信息页。
  var exitConfirmToast by remember { mutableStateOf<Toast?>(null) }
  DisposableEffect(Unit) {
    onDispose { exitConfirmToast?.cancel() }
  }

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
      // 这是用户主动停的，标记后自愈不会把它拉回播放。
      playerHandle.pauseByUser()
      controlsVisible = false
      menuOpen = false
      previewPositionMs = null
      controlsShownAtMs = 0L
      activePanel = PlayerPanel.None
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
  var focusedControl by remember { mutableStateOf(PlayerControl.PlayPause) }
  // 控件行末尾的「换一批」按钮（第 6 个位置）。它是可见的刷新键，不依赖长按菜单这种隐藏手势。
  var refreshControlFocused by remember { mutableStateOf(false) }
  // 精选里临时选的清晰度：只作用于本条视频，绝不写进用户画质偏好。
  var sessionQualityId by remember(currentVideo.bvid) { mutableStateOf<Int?>(null) }
  var playbackSpeed by remember(currentVideo.bvid) { mutableFloatStateOf(1f) }
  // UIUX-02：内容入口的数据与选中项。切条时清空，保证上下切条仍是精选的核心交互。
  var contentMetadata by remember { mutableStateOf<PlaybackVideoMetadata?>(null) }
  var episodeCidOverride by remember { mutableLongStateOf(0L) }
  var contentVideos by remember { mutableStateOf<List<VideoSummary>>(emptyList()) }
  var contentLoading by remember { mutableStateOf(false) }
  var contentRequestGeneration by remember { mutableIntStateOf(0) }
  var upVideoOrder by remember { mutableStateOf(UpVideoOrderLatest) }

  val playerPaused = playerHandle.player?.let { player ->
    !player.playWhenReady && player.playbackState != Player.STATE_IDLE
  } ?: false
  // 「信息页已调出」= 暂停中或菜单键常驻；自动亮起的那 4 秒不算，此时上下键仍是切条。
  val infoPinned = menuOpen || playerPaused

  fun showControls(stickyMenu: Boolean = false, shortAuto: Boolean = false) {
    controlsVisible = true
    controlsShownAtMs = SystemClock.elapsedRealtime()
    controlsHideDelayMs = when {
      stickyMenu -> BiliMotion.FeaturedMenuAutoHideMs
      shortAuto -> BiliMotion.FeaturedControlsAutoHideMs
      else -> BiliMotion.PlayerControlsAutoHideMs
    }
    if (stickyMenu) {
      menuOpen = true
    }
    controlsTick += 1
  }

  fun showExitConfirmToast() {
    exitConfirmToast?.cancel()
    exitConfirmToast = Toast.makeText(
      tripleContext,
      tripleContext.getString(R.string.featured_exit_confirm_toast),
      Toast.LENGTH_SHORT,
    ).also { it.show() }
  }

  fun hideControls() {
    // vc149：信息层收起时把三连菜单一起收掉（菜单自己会把暂停恢复），不留暂停残影。
    if (tripleActions.menuVisible) tripleActions.closeMenu()
    controlsVisible = false
    menuOpen = false
    previewPositionMs = null
    controlsShownAtMs = 0L
    activePanel = PlayerPanel.None
    // vc151：信息层收起即把焦点还给视频区，下次亮起不会残留在控件行上。
    focusArea = FeaturedFocusArea.Video
  }

  // 长按在信息层隐藏时也能触发，菜单一出现就把信息层亮出来，避免「有菜单没遮挡层」。
  LaunchedEffect(tripleActions.menuVisible) {
    if (tripleActions.menuVisible) showControls()
  }

  fun commitPreviewSeek() {
    val preview = previewPositionMs ?: return
    previewPositionMs = null
    // 一次拖动结束，加速倍数归零。
    seekAccelerator.reset()
    stateText = ""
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
    // 时长未知（刚换片的那几百毫秒）就不累加：没有上界会把位置顶到总时长之外
    // （实测出现过 11:19 / 11:04 这种进度条越界）。
    if (duration <= 0L) return
    val base = previewPositionMs ?: player.currentPosition.coerceAtLeast(0L)
    // FIX-SEEK-HOLD-ACCEL：按住左右键时步长逐级放大，长片不必一路狂按。
    val step = seekAccelerator.nextStep(duration, SystemClock.elapsedRealtime())
    val signedDelta = if (deltaMs < 0L) -step.deltaMs else step.deltaMs
    val next = (base + signedDelta).coerceIn(0L, duration)
    previewPositionMs = next
    previewTick += 1
    controlsVisible = true
    // 倍速生效时给一行明确反馈，主人不用猜现在一下跳多远。
    stateText = if (step.multiplier > 1) "快进 ×${step.multiplier}" else ""
    if (seekLogCount++ < SeekLogLimit) {
      android.util.Log.i(
        SeekLogTag,
        "seek_preview mult=${step.multiplier} delta=${step.deltaMs} base=$base target=$next duration=$duration",
      )
    }
  }

  fun togglePlayPause() {
    val player = playerHandle.player ?: return
    if (player.isPlaying) {
      playerHandle.pauseByUser()
    } else {
      playerHandle.playByUser()
    }
  }

  fun moveFocusedControl(delta: Int) {
    val entries = PlayerControl.LegacyControls
    if (delta > 0) {
      // 已经在「换一批」上就是最后一格，右移不再动。
      if (refreshControlFocused) return
      val next = entries.indexOf(focusedControl).coerceAtLeast(0) + 1
      if (next > entries.lastIndex) {
        refreshControlFocused = true
      } else {
        focusedControl = entries[next]
      }
      return
    }
    if (refreshControlFocused) {
      refreshControlFocused = false
      return
    }
    val index = (entries.indexOf(focusedControl).coerceAtLeast(0) - 1)
      .coerceIn(0, entries.lastIndex)
    focusedControl = entries[index]
  }

  /** 「换一批」：清掉已看进度后重拉首页推荐，并把提示写进信息层状态位。 */
  fun requestRefreshBatch() {
    refreshControlFocused = false
    stateText = "已换一批推荐"
    onRequestRefresh()
    showControls()
  }

  // 焦点离开控件行后不再保留「换一批」高亮，避免回来时莫名停在最后一格。
  LaunchedEffect(focusArea) {
    if (focusArea != FeaturedFocusArea.Control) refreshControlFocused = false
  }

  fun panelRowCount(): Int {
    return when (activePanel) {
      PlayerPanel.Main -> FeaturedMainRows.size
      PlayerPanel.Content -> PlayerMainRow.Content.size
      PlayerPanel.Quality -> (playerHandle.infoState.value?.qualities?.size ?: 0).coerceAtLeast(1)
      PlayerPanel.Danmaku -> DanmakuSettingsRowCount
      PlayerPanel.Speed -> PlayerSpeedOptions.size
      PlayerPanel.Episodes -> contentMetadata?.pages?.size ?: 0
      PlayerPanel.UpVideos -> contentVideos.size
      else -> 0
    }
  }

  /** UIUX-02：内容入口拉当前视频的分 P，用 view 接口；取流参数与 mcdn 回退一律不动。 */
  fun loadContentMetadata() {
    val bvid = currentVideo.bvid
    if (contentMetadata?.bvid == bvid) return
    val generation = ++contentRequestGeneration
    contentLoading = true
    interactionScope.launch {
      val cid = playerHandle.resolvedCidState.value.takeIf { it > 0L }
      val request = currentVideo.toFeaturedPlaybackRequest(cid = cid)
      val metadata = runCatching { playbackRepository.getVideoMetadata(request) }.getOrNull()
      // 切条/重新拉数据会让旧请求作废，绝不把上一条的选集写回新视频。
      if (generation != contentRequestGeneration) return@launch
      contentMetadata = metadata
      contentLoading = false
      showControls()
    }
  }

  /** UIUX-02：内容入口拉该 UP 主的视频，复用首页同一份 space 接口。 */
  fun loadUpVideos() {
    val mid = currentVideo.ownerMid
    if (mid <= 0L) {
      contentVideos = emptyList()
      return
    }
    contentLoading = true
    val generation = ++contentRequestGeneration
    interactionScope.launch {
      val videos = runCatching {
        videoRepository.getSpaceVideos(mid = mid, page = 1, order = upVideoOrder)
      }.getOrDefault(emptyList())
      if (generation != contentRequestGeneration) return@launch
      contentVideos = videos.filter { it.bvid != currentVideo.bvid }
      contentLoading = false
      showControls()
    }
  }

  fun openPanel(panel: PlayerPanel) {
    // 取流还没回来就没有候选档位，别开一个空面板把按键全吃掉。
    // UIUX-02：内容入口不依赖取流信息，取流中也能打开选集 / UP 主视频。
    if (panel == PlayerPanel.Main || panel == PlayerPanel.Quality || panel == PlayerPanel.Speed) {
      if (playerHandle.infoState.value == null) return
    }
    panelFocusIndex = when (panel) {
      PlayerPanel.Quality -> playerHandle.infoState.value?.let { info ->
        info.qualities.indexOfFirst { it.id == info.selectedQuality.id }.coerceAtLeast(0)
      } ?: 0
      PlayerPanel.Speed -> PlayerSpeedOptions
        .indexOfFirst { speed -> abs(speed - playbackSpeed) < SpeedMatchTolerance }
        .takeIf { index -> index >= 0 } ?: 0
      PlayerPanel.Episodes -> contentMetadata?.pages
        ?.indexOfFirst { page -> page.cid == episodeCidOverride }
        ?.takeIf { it >= 0 } ?: 0
      else -> 0
    }
    activePanel = panel
    if (panel == PlayerPanel.Episodes) loadContentMetadata()
    if (panel == PlayerPanel.UpVideos) loadUpVideos()
    showControls()
  }

  fun movePanelFocus(delta: Int) {
    val count = panelRowCount()
    if (count <= 0) return
    panelFocusIndex = (panelFocusIndex + delta).coerceIn(0, count - 1)
    showControls()
  }

  fun persistDanmakuSettings(next: DanmakuSettings) {
    interactionScope.launch { danmakuSettingsStore.setSettings(next) }
  }

  fun activatePanelItem() {
    when (activePanel) {
      PlayerPanel.Main -> when (panelFocusIndex) {
        0 -> openPanel(PlayerPanel.Quality)
        1 -> openPanel(PlayerPanel.Danmaku)
        2 -> openPanel(PlayerPanel.Speed)
      }
      PlayerPanel.Quality -> {
        val info = playerHandle.infoState.value ?: return
        val quality = info.qualities.getOrNull(panelFocusIndex) ?: return
        sessionQualityId = quality.id
        activePanel = PlayerPanel.None
      }
      PlayerPanel.Danmaku -> when (panelFocusIndex) {
        0 -> persistDanmakuSettings(danmakuSettings.copy(enabled = !danmakuSettings.enabled))
        5 -> persistDanmakuSettings(danmakuSettings.copy(allowTop = !danmakuSettings.allowTop))
        6 -> persistDanmakuSettings(danmakuSettings.copy(allowBottom = !danmakuSettings.allowBottom))
        else -> Unit
      }
      PlayerPanel.Speed -> {
        playbackSpeed = PlayerSpeedOptions.getOrNull(panelFocusIndex) ?: playbackSpeed
        playerHandle.player?.setPlaybackSpeed(playbackSpeed)
        activePanel = PlayerPanel.None
      }
      // UIUX-02：内容入口两行 = 选集 / UP主视频。
      PlayerPanel.Content -> when (panelFocusIndex) {
        0 -> openPanel(PlayerPanel.Episodes)
        1 -> openPanel(PlayerPanel.UpVideos)
      }
      PlayerPanel.Episodes -> {
        val page = contentMetadata?.pages?.getOrNull(panelFocusIndex) ?: return
        episodeCidOverride = page.cid
        activePanel = PlayerPanel.None
        showControls()
      }
      PlayerPanel.UpVideos -> {
        val video = contentVideos.getOrNull(panelFocusIndex) ?: return
        activePanel = PlayerPanel.None
        onOpenVideo(video)
      }
      else -> Unit
    }
    showControls()
  }

  fun adjustPanelItem(delta: Int): Boolean {
    if (activePanel != PlayerPanel.Danmaku) return false
    val next = adjustDanmakuSettings(danmakuSettings, panelFocusIndex, delta) ?: return false
    persistDanmakuSettings(next)
    showControls()
    return true
  }

  /** UIUX-02：与首页同一套五项控件语义（播放 / 点赞三连 / 弹幕 / 内容入口 / 设置）。 */
  fun activateControl(control: PlayerControl) {
    when (control) {
      PlayerControl.PlayPause -> togglePlayPause()
      PlayerControl.Like -> tripleActions.toggleLike()
      PlayerControl.Danmaku -> persistDanmakuSettings(danmakuSettings.copy(enabled = !danmakuSettings.enabled))
      // UIUX-02：第 4 项内容入口（选集 / UP主视频），与设置面板分开。
      PlayerControl.Content -> openPanel(PlayerPanel.Content)
      PlayerControl.Settings -> openPanel(PlayerPanel.Main)
      // V3 的「下一部」只挂在 TV 播放器上，精选页仍保持原五项。
      PlayerControl.Next -> Unit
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
      // UIUX-02：切条清空内容入口状态，选集/UP数据不跨条污染，上下切条仍是核心交互。
      contentRequestGeneration += 1
      contentMetadata = null
      episodeCidOverride = 0L
      contentVideos = emptyList()
      contentLoading = false
      activePanel = PlayerPanel.None
    }
    if (delta > 0 && target >= videos.lastIndex - FeaturedLoadMoreFocusThreshold && !endReached) {
      onLoadMore()
    }
  }

  // FIX-FEATURED-AUTOPAUSE：意外暂停自愈。
  //
  // 精选页有三处会调 pause：换片装载、三连面板打开、返回键退出播放态。后两处都该自动恢复，
  // 但面板一旦被返回键/切条顶掉，配对的 resume 就丢了，画面永久停在那一帧——这就是主人说的
  // 「刷着刷着莫名其妙自己暂停」。这里每秒查一次，只救「没有用户暂停标记」的那种：
  // 用户按过的暂停（播放键/返回键）带标记，永远不会被自动拉回。
  LaunchedEffect(playerHandle, playerHandle.player) {
    while (true) {
      delay(PauseWatchIntervalMs)
      val player = playerHandle.player ?: continue
      val state = player.playbackState
      if (
        player.playWhenReady ||
          state == Player.STATE_IDLE ||
          state == Player.STATE_ENDED ||
          player.mediaItemCount == 0 ||
          playerHandle.userPaused ||
          // FIX-BG-PAUSE：退后台时播放器是被 AppBackgroundRelease 暂停的，
          // 自愈不能把它当成「意外暂停」救回来，否则切走后仍在后台响。
          !com.kirin.bilitv.core.app.AppBackgroundRelease.appForeground ||
          tripleActions.menuVisible ||
          activePanel != PlayerPanel.None ||
          previewPositionMs != null
      ) {
        continue
      }
      // 再等一拍才动手：换片装载与面板收尾都在百毫秒级，等等能避免和正常链路抢播放键。
      delay(PauseWatchConfirmMs)
      if (player.playWhenReady || playerHandle.userPaused || tripleActions.menuVisible) {
        continue
      }
      if (pauseWatchLogCount++ < PauseWatchLogLimit) {
        android.util.Log.i(
          FeaturedPauseLogTag,
          "pause_auto_resume state=$state pos=${player.currentPosition} dur=${player.duration}",
        )
      }
      player.play()
    }
  }

  // 控件自动隐藏：自动亮起 2s、普通交互 4s、菜单键 5s；面板打开、拖进度、
  // 三连菜单或暂停时不隐藏。
  LaunchedEffect(controlsVisible, menuOpen, previewPositionMs, controlsTick, playerPaused, activePanel) {
    if (
      !controlsVisible ||
        menuOpen ||
        previewPositionMs != null ||
        tripleActions.menuVisible ||
        playerPaused ||
        activePanel != PlayerPanel.None
    ) {
      return@LaunchedEffect
    }
    val remainingMs = (controlsShownAtMs + controlsHideDelayMs - SystemClock.elapsedRealtime())
      .coerceIn(0L, controlsHideDelayMs)
    delay(remainingMs)
    hideControls()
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

  // 壳层根节点的 Back 预览比页面更早触发，覆盖层要靠 FeaturedBackInterceptor 在壳层退出逻辑之前拦下来。
  var lastBackAtMs by remember { mutableLongStateOf(0L) }
  // B10：只有「第一次返回暂停并亮信息层」才武装退出，避免菜单/自动亮层按返回误退。
  var exitBackArmed by remember { mutableStateOf(false) }
  SideEffect {
    backInterceptor?.handler = {
      val now = SystemClock.elapsedRealtime()
      when {
        sidebarRevealed -> false
        activePanel != PlayerPanel.None -> {
          activePanel = PlayerPanel.None
          exitBackArmed = false
          showControls()
          true
        }
        tripleActions.menuVisible -> {
          tripleActions.closeMenu()
          exitBackArmed = false
          showControls()
          true
        }
        // C1：信息页（菜单钉住 / 已暂停 / 自动亮起的短提示层）打开时，返回只关层，绝不暂停视频。
        // 必须先于二次返回判断，否则 exitBackArmed 窗口会把「关层」抢走。
        controlsVisible -> {
          exitBackArmed = false
          hideControls()
          true
        }
        // B10：第一次返回只提示并武装，2 秒内第二次返回交给壳层退出；
        // C4：正常播放态不暂停、不亮信息页，只弹「再按一次退出」。
        exitBackArmed && now - lastBackAtMs <= BiliMotion.PlayerBackConfirmWindowMs -> false
        playerHandle.player != null -> {
          showExitConfirmToast()
          lastBackAtMs = now
          exitBackArmed = true
          true
        }
        else -> false
      }
    }
  }

  // 兜底：无覆盖层时两次返回才离开精选（B10）。壳层根节点会先处理普通返回，
  // 这里保留一份页面内状态，保证手势返回/预测性返回同样不会单次误退。
  BackHandler {
    val now = SystemClock.elapsedRealtime()
    when {
      sidebarRevealed -> onCollapseSidebar()
      activePanel != PlayerPanel.None -> {
        activePanel = PlayerPanel.None
        exitBackArmed = false
        showControls()
      }
      tripleActions.menuVisible -> {
        tripleActions.closeMenu()
        exitBackArmed = false
        showControls()
      }
      // C1：信息页打开 → 只关层，不暂停、不武装退出。
      controlsVisible -> {
        exitBackArmed = false
        hideControls()
      }
      // B10：二次返回窗口内第二次返回 → 退出精选（先于其它分支判断）。
      exitBackArmed && now - lastBackAtMs <= BiliMotion.PlayerBackConfirmWindowMs -> {
        exitBackArmed = false
        lastBackAtMs = 0L
        backToSidebar()
      }
      else -> {
        // C4：正常播放态返回只提示「再按一次退出」，不暂停、不亮信息页。
        showExitConfirmToast()
        lastBackAtMs = now
        exitBackArmed = true
      }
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
          // 长按菜单键 = 换一批推荐（短按仍是信息层开/关，见下方 KeyDown 只打标记）。
          if (event.key == Key.Menu && menuHoldArmed) {
            menuHoldArmed = false
            val heldMs = SystemClock.elapsedRealtime() - menuHoldStartMs
            if (heldMs >= FeaturedRefreshHoldMs) {
              stateText = "已换一批推荐"
              onRequestRefresh()
            } else if (controlsVisible) {
              hideControls()
            } else {
              showControls(stickyMenu = true)
            }
            return@onPreviewKeyEvent true
          }
          if (isConfirmKey) {
            if (tripleActions.menuVisible) {
              confirmPressArmed = false
              tripleActions.onPressEnd(armShortLike = false)
              return@onPreviewKeyEvent true
            }
            if (confirmPressArmed) {
              confirmPressArmed = false
              val likeControlPress =
                focusArea == FeaturedFocusArea.Control && focusedControl == PlayerControl.Like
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
        // UIUX-01：设置面板打开时接管按键，规则与普通播放页逐条一致（左=回上级，右=进下一级/调整）。
        if (activePanel != PlayerPanel.None) {
          return@onPreviewKeyEvent when (event.key) {
            // Back 交给 BackHandler（预测性返回下它同样会被调用），这里不消费，避免「关面板 + 退页」双触发。
            Key.Back -> false
            Key.Menu -> {
              activePanel = PlayerPanel.None
              showControls()
              true
            }
            Key.DirectionLeft -> {
              when (activePanel) {
                PlayerPanel.Quality,
                PlayerPanel.Speed -> {
                  panelFocusIndex = 0
                  activePanel = PlayerPanel.Main
                  showControls()
                }
                PlayerPanel.Danmaku -> {
                  if (!adjustPanelItem(-1)) {
                    panelFocusIndex = 0
                    activePanel = PlayerPanel.Main
                    showControls()
                  }
                }
                // UIUX-02：内容入口的两个子面板，左键回内容入口；内容入口本身左键关层。
                PlayerPanel.Episodes,
                PlayerPanel.UpVideos -> {
                  panelFocusIndex = 0
                  activePanel = PlayerPanel.Content
                  showControls()
                }
                else -> {
                  activePanel = PlayerPanel.None
                  showControls()
                }
              }
              true
            }
            Key.DirectionRight -> {
              when {
                activePanel == PlayerPanel.Main -> activatePanelItem()
                activePanel == PlayerPanel.Content -> activatePanelItem()
                activePanel == PlayerPanel.Danmaku -> adjustPanelItem(1)
              }
              true
            }
            Key.DirectionUp -> {
              movePanelFocus(-1)
              true
            }
            Key.DirectionDown -> {
              movePanelFocus(1)
              true
            }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
              activatePanelItem()
              true
            }
            else -> true
          }
        }
        // vc149：三连菜单打开时接管全部方向键；上下/返回/确认以外的键一律吞掉，避免穿透到 seek/切条。
        if (tripleActions.menuVisible) {
          return@onPreviewKeyEvent when (event.key) {
            Key.Back -> false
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
        when (event.key) {
          Key.Menu -> {
            // C1：信息页的开关改到「松手时」判定（见 KeyUp）——按下只记时刻，
            // 这样长按菜单键可以被复用成「换一批推荐」，短按行为保持原样。
            menuHoldArmed = true
            menuHoldStartMs = SystemClock.elapsedRealtime()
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
                // UIUX-01：信息层已调出（菜单钉住/暂停）时，重按上不再切条，避免「以为在翻信息层却换了视频」。
                if (infoPinned) {
                  showControls()
                } else {
                  moveBy(-1)
                }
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
            // 同上：不消费，统一由 BackHandler 处理（侧栏收起 → 退出都走那里）。
            false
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
                if (refreshControlFocused) {
                  requestRefreshBatch()
                } else if (focusedControl == PlayerControl.Like) {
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
          onVideoStarted = { showControls(shortAuto = true) },
          qualityOverrideId = sessionQualityId,
          // UIUX-02：内容入口选中分 P 后按该 cid 取流；切条时已清零。
          episodeCidOverride = episodeCidOverride,
          // 口味回流：这一条看了多久，切条/退出时交回 ViewModel 更新本地口味档案。
          onWatchFeedback = onWatchFeedback,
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
        // UIUX-01：首次进入 3 秒内的按键提示（与普通播放同一组件），3 秒后自动退场。
        if (firstEntryHintVisible) {
          PlayerKeyHint(
            text = stringResource(R.string.player_hint_featured_idle),
            floating = true,
            modifier = Modifier
              .align(Alignment.BottomCenter)
              .padding(bottom = BiliSizing.PlayerHintFloatingBottom),
          )
        }
      }

      // 信息层：只有一套渲染分支，自动亮起 / 菜单钉住 / 切条 / 播完共用；
      // 淡入淡出走 AnimatedVisibility（动画结束直接不组合内容，不用 graphicsLayer alpha 离屏层）。
      AnimatedVisibility(
        visible = controlsVisible,
        enter = fadeIn(animationSpec = tween(durationMillis = BiliMotion.OverlayMs)),
        exit = fadeOut(animationSpec = tween(durationMillis = BiliMotion.OverlayMs)),
      ) {
        Box(modifier = Modifier.fillMaxSize()) {
          // 顶部信息层：标题 + UP主/时长/发布日期/播放量，两行封顶（第三行状态行已删，3 米外读不出）。
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .align(Alignment.TopStart)
              .background(
                // 顶部 scrim：前 60% 保持 OverlayStrong，再用 OverlayMedium 接一段，标题压得住视频又不切硬边。
                Brush.verticalGradient(
                  colorStops = arrayOf(
                    0.0f to BiliColors.OverlayStrong,
                    0.60f to BiliColors.OverlayStrong,
                    0.85f to BiliColors.OverlayMedium,
                    1.0f to BiliColors.OverlayTransparent,
                  ),
                ),
              )
              .padding(
                start = BiliSizing.PlayerOverlayHorizontalPadding,
                top = BiliSizing.PlayerTopPadding,
                end = BiliSizing.PlayerOverlayHorizontalPadding,
              ),
          ) {
            // UIUX-01：切条时标题/meta 做 160ms crossfade（视频画面本身保持硬切，不加转场开销）。
            Crossfade(
              targetState = currentVideo,
              animationSpec = tween(durationMillis = BiliMotion.PlayerMediaSwitchFadeMs),
              label = "featured-info",
            ) { video ->
              Column {
                Text(
                  text = convertChineseText(video.title),
                  color = BiliColors.TextPrimary,
                  fontSize = BiliTypography.PlayerTitle,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(BiliSpacing.Sm))
                // UIUX-01：meta 行与普通播放同一套玩家信息条目（UP 主 / 时长 / 发布日期 / 播放量，
                // 同一图标尺寸与字级）。FIX-META-01：发布日期读推荐接口真实的 pubdate；
                // 字段为 0 时跳过，不显示 1970，也不伪造日期。
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  val owner = convertChineseText(video.ownerName)
                  if (owner.isNotBlank()) {
                    PlayerMetaItem(
                      iconRes = R.drawable.ic_player_up,
                      text = owner,
                      modifier = Modifier.weight(1f, fill = false),
                    )
                  }
                  PlayerMetaItem(iconRes = R.drawable.ic_player_duration, text = video.durationText())
                  val pubdate = video.pubdateText()
                  if (pubdate.isNotBlank()) {
                    PlayerMetaItem(
                      iconRes = R.drawable.ic_player_calendar,
                      text = stringResource(R.string.player_meta_pubdate, pubdate),
                    )
                  }
                  if (video.view > 0) {
                    PlayerMetaItem(
                      iconRes = R.drawable.ic_video_play_count,
                      text = stringResource(
                        R.string.player_meta_view_count,
                        video.view.formatCompactCountText(),
                      ),
                    )
                  }
                }
              }
            }
          }

          // 底部操作层：进度条 + 时间 / 控件行 / 提示（vc151：与普通播放页同一套控件语义）
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .align(Alignment.BottomStart)
              .background(
                // 与普通播放同一条底部 scrim，控件行始终压在足够暗的一层上（文字对比度 ≥4.5:1）。
                Brush.verticalGradient(
                  colorStops = arrayOf(
                    0.0f to BiliColors.OverlayTransparent,
                    0.16f to BiliColors.OverlayMedium,
                    0.42f to BiliColors.OverlayStrong,
                    1.0f to BiliColors.OverlayStrong,
                  ),
                ),
              )
              .padding(
                start = BiliSizing.PlayerOverlayHorizontalPadding,
                top = BiliSpacing.Xl,
                end = BiliSizing.PlayerOverlayHorizontalPadding,
                bottom = BiliSizing.PlayerBottomPadding,
              ),
          ) {
            Column {
              PlayerProgressRow(
                positionState = playerHandle.positionState,
                durationState = playerHandle.durationState,
                bufferedPercentageState = playerHandle.bufferedState,
                airJumpSegments = airJumpSegments,
                isFocused = focusArea == FeaturedFocusArea.Progress,
                previewPositionMs = previewPositionMs,
              )
              Spacer(modifier = Modifier.height(BiliSpacing.Lg))
              // UIUX-01：控件行复用普通播放的 PlayerControlRow，项数与顺序完全同源。
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                PlayerControlRow(
                  playing = playerHandle.isPlayingState.value,
                  liked = tripleActions.liked,
                  danmakuEnabled = danmakuSettings.enabled,
                  focusedControl = if (focusArea == FeaturedFocusArea.Control && !refreshControlFocused) focusedControl else null,
                  chargeProgress = tripleActions.chargeProgress,
                  onActivate = { control -> activateControl(control) },
                  // 精选特有：控件行第 6 位是可见的「换一批」键。
                  showRefresh = true,
                  refreshFocused = focusArea == FeaturedFocusArea.Control && refreshControlFocused,
                  onRefresh = { requestRefreshBatch() },
                )
                Spacer(modifier = Modifier.weight(1f))
                if (abs(playbackSpeed - 1f) > SpeedMatchTolerance) {
                  Text(
                    text = formatFeaturedSpeed(playbackSpeed),
                    color = BiliColors.BiliPink,
                    fontSize = BiliTypography.PlayerSettingValue,
                    fontWeight = FontWeight.Medium,
                  )
                }
              }
              Spacer(modifier = Modifier.height(BiliSpacing.Md))
              // UIUX-01：hint 用两界面共用的 PlayerKeyHint；信息层调出后文案切换为控件导航口诀。
              PlayerKeyHint(
                text = stringResource(
                  if (infoPinned) R.string.player_hint_featured_controls else R.string.player_hint_featured_idle,
                ) + "  ·  " + buildHintText(
                  completionBehavior = completionBehavior,
                  index = currentIndex,
                  total = videos.size,
                  stateText = stateText,
                ),
              )
            }
          }
        }
      }

      // UIUX-02：内容入口面板（选集 / UP主视频）与设置面板分开；取流未回来也能打开。
      if (activePanel == PlayerPanel.Content) {
        PlayerSettingsPanel(
          activePanel = PlayerPanel.Content,
          focusedIndex = panelFocusIndex,
          info = playerHandle.infoState.value,
          currentCodecText = "",
          playbackSpeed = playbackSpeed,
          danmakuSettings = danmakuSettings,
          mainRows = PlayerMainRow.Content,
          onRowClick = { index ->
            panelFocusIndex = index
            activatePanelItem()
            showControls()
          },
          onRowAdjust = null,
          modifier = Modifier.align(Alignment.CenterEnd),
        )
      }
      if (activePanel == PlayerPanel.Episodes) {
        PlayerEpisodesPanel(
          episodes = contentMetadata?.pages.orEmpty(),
          currentCid = episodeCidOverride.takeIf { it > 0L }
            ?: playerHandle.resolvedCidState.value,
          focusedIndex = panelFocusIndex,
          onEpisodeClick = { index ->
            panelFocusIndex = index
            activatePanelItem()
            showControls()
          },
          modifier = Modifier.align(Alignment.CenterEnd),
        )
      }
      if (activePanel == PlayerPanel.UpVideos) {
        PlayerVideoListPanel(
          titleRes = R.string.player_panel_up_videos,
          request = currentVideo.toFeaturedPlaybackRequest(
            cid = playerHandle.resolvedCidState.value.takeIf { it > 0L },
          ),
          videos = contentVideos,
          loading = contentLoading,
          focusedIndex = panelFocusIndex,
          showUploaderHeader = false,
          upVideoOrder = upVideoOrder,
          upFollowed = false,
          upFollowLoading = false,
          onVideoClick = { index ->
            panelFocusIndex = index
            activatePanelItem()
            showControls()
          },
          modifier = Modifier.align(Alignment.CenterEnd),
        )
      }

      // FIX-UIUX03：子面板（画质 / 弹幕详细 / 倍速）原来只切 activePanel 却没有绘制分支，
      // 按 OK 后整块空屏、方向键还被面板吞掉，看起来就是「弹幕详细设置进不去」。
      // 现在与首页同源：Main / Quality / Danmaku / Speed 全部走同一个 PlayerSettingsPanel。
      if (
        activePanel == PlayerPanel.Main ||
        activePanel == PlayerPanel.Quality ||
        activePanel == PlayerPanel.Danmaku ||
        activePanel == PlayerPanel.Speed
      ) {
        PlayerSettingsPanel(
          activePanel = activePanel,
          focusedIndex = panelFocusIndex,
          info = playerHandle.infoState.value,
          currentCodecText = "",
          playbackSpeed = playbackSpeed,
          danmakuSettings = danmakuSettings,
          mainRows = FeaturedMainRows,
          onRowClick = { index ->
            panelFocusIndex = index
            activatePanelItem()
            showControls()
          },
          onRowAdjust = { index, delta ->
            panelFocusIndex = index
            adjustPanelItem(delta)
            showControls()
          },
          modifier = Modifier.align(Alignment.CenterEnd),
        )
      }

      // 右上角常驻时间：固定在信息层/面板之上绘制，不受控件显隐影响（主人要求精选也有时间）。
      // 加一层低透明度圆角底，避免弹幕/亮画面把白色时间吃掉。
      if (showClock) {
        Box(
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(
              top = BiliSizing.PlayerTopPadding,
              end = BiliSizing.PlayerOverlayHorizontalPadding,
            )
            .background(color = BiliColors.OverlayMedium, shape = RoundedCornerShape(percent = 50))
            .padding(horizontal = BiliSpacing.Md, vertical = BiliSpacing.Xs),
        ) {
          ClockOverlay(clockText = clockText)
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

private const val FeaturedLoadMoreFocusThreshold = 2
private const val FeaturedSeekStepMs = 10_000L

/** 拖动加速诊断日志（只在每次进页面后的头几条打）。 */
private const val SeekLogTag = "BiliTVNative:Seek"
private const val SeekLogLimit = 40

/** 意外暂停自愈：巡检间隔、二次确认间隔、日志上限。 */
private const val PauseWatchIntervalMs = 1_000L
private const val PauseWatchConfirmMs = 600L
private const val PauseWatchLogLimit = 20
private const val FeaturedPauseLogTag = "BiliTVNative:Featured"

/** 菜单键长按判定：按住超过这个时长视为「换一批推荐」（短按仍是信息层开/关）。 */
private const val FeaturedRefreshHoldMs = 500L

/** 右上角时间的刷新节拍：只比对分钟键，5 秒轮询足够且几乎无开销。 */
private const val ClockTickIntervalMs = 5_000L

/** 精选首屏「陈旧」阈值：离开超过这个时长再进来就静默换一批（此前 ViewModel 一旦拉过就永不刷新）。 */
private const val FeaturedAutoRefreshStaleMs = 5 * 60_000L

/** UIUX-02：内容入口拉 metadata 用的最小请求，只带 bvid/cid，不动取流参数。 */
private fun VideoSummary.toFeaturedPlaybackRequest(cid: Long?): PlaybackRequest {
  return PlaybackRequest(
    bvid = bvid,
    cid = cid ?: 0L,
    title = title,
    ownerName = ownerName,
    ownerFace = ownerFace,
    ownerMid = ownerMid,
    viewCount = view,
    danmakuCount = danmaku,
    pubdate = pubdate,
  )
}

/** 精选设置面板的一级列表：只保留三条播放设置；选集 / UP主视频已移到第 4 个内容入口。 */
private val FeaturedMainRows = PlayerMainRow.SettingsOnly

/** 倍速角标：1.25X 这类值按两位小数内取整，与普通播放页的档位文案口径一致。 */
private fun formatFeaturedSpeed(speed: Float): String {
  val rounded = kotlin.math.round(speed * 100f) / 100f
  return if (abs(rounded - rounded.toInt().toFloat()) < 0.001f) {
    "${rounded.toInt()}.0X"
  } else {
    "${rounded}X"
  }
}

/** 片源比例未知时按 16:9 处理：避免首帧前后多一次 SurfaceView 尺寸跳变。 */
private const val FeaturedDefaultAspect = 16f / 9f

/** 片源比例与整屏比例差小于该值视为同比例（16:9 的浮点舍入不会触发重排）。 */
private const val FeaturedAspectTolerance = 0.02f
/** vc151：倍速档位的浮点比较容差（1.0x/1.25x 这类值不能被 0.01 的误差判成不同档）。 */
private const val SpeedMatchTolerance = 0.001f
