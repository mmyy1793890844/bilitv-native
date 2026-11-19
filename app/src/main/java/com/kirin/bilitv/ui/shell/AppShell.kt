package com.kirin.bilitv.ui.shell

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import coil.compose.AsyncImage
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.imageLoader
import com.kirin.bilitv.BiliTvApplication
import com.kirin.bilitv.LivePlayerActivity
import com.kirin.bilitv.R
import com.kirin.bilitv.core.auth.AuthRepository
import com.kirin.bilitv.core.cache.AppCacheManager
import com.kirin.bilitv.core.image.buildVideoThumbnailRequest
import com.kirin.bilitv.core.i18n.ChineseTextConverters
import com.kirin.bilitv.core.network.VideoRepository
import com.kirin.bilitv.core.player.CodecCapabilityProbe
import com.kirin.bilitv.core.player.PlaybackCodecPreference
import com.kirin.bilitv.core.player.PlaybackRepository
import com.kirin.bilitv.core.player.PlaybackRequest
import com.kirin.bilitv.core.player.DanmakuSettingsStore
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.model.isWatchCompleted
import com.kirin.bilitv.core.model.shouldAdvanceToNextHistoryEpisode
import com.kirin.bilitv.core.live.LiveDefaults
import com.kirin.bilitv.core.live.LiveRepository
import com.kirin.bilitv.core.settings.AppPerformancePolicy
import com.kirin.bilitv.core.model.HomeSection
import com.kirin.bilitv.core.settings.AppSettings
import com.kirin.bilitv.core.settings.AppSettingsStore
import com.kirin.bilitv.core.settings.DeviceCapabilityProfile
import com.kirin.bilitv.core.settings.supportsLiquidGlassCards
import com.kirin.bilitv.core.social.VideoInteractionRepository
import com.kirin.bilitv.core.storage.SearchHistoryStore
import com.kirin.bilitv.core.storage.SessionStore
import com.kirin.bilitv.core.storage.UserSession
import com.kirin.bilitv.ui.feed.DynamicFeedScreen
import com.kirin.bilitv.ui.feed.DynamicFeedViewModel
import com.kirin.bilitv.ui.feed.HistoryFeedScreen
import com.kirin.bilitv.ui.feed.HistoryFeedViewModel
import com.kirin.bilitv.ui.feed.UserFeedFocusState
import com.kirin.bilitv.ui.feed.FavoritesFeedViewModel
import com.kirin.bilitv.ui.history.HistoryBoardScreen
import com.kirin.bilitv.ui.featured.FeaturedFocusState
import com.kirin.bilitv.ui.featured.FeaturedBackInterceptor
import com.kirin.bilitv.ui.featured.FeaturedScreen
import com.kirin.bilitv.ui.featured.FeaturedViewModel
import com.kirin.bilitv.ui.home.PgcHomeViewModel
import com.kirin.bilitv.ui.home.RecommendFocusState
import com.kirin.bilitv.ui.home.RecommendScreen
import com.kirin.bilitv.ui.home.RecommendViewModel
import com.kirin.bilitv.ui.glass.LocalLiquidGlassBackdrop
import com.kirin.bilitv.ui.i18n.LocalChineseTextConverter
import com.kirin.bilitv.ui.i18n.localizedContext
import com.kirin.bilitv.ui.input.InteractionMode
import com.kirin.bilitv.ui.input.LocalInteractionMode
import com.kirin.bilitv.ui.input.LocalInteractionProfile
import com.kirin.bilitv.ui.input.rememberInteractionProfile
import com.kirin.bilitv.ui.login.AccountScreen
import com.kirin.bilitv.ui.live.LiveHomeViewModel
import com.kirin.bilitv.ui.player.PlaybackSessionViewModel
import com.kirin.bilitv.ui.player.PlayerScreen
import com.kirin.bilitv.ui.search.SearchFocusState
import com.kirin.bilitv.ui.search.SearchScreen
import com.kirin.bilitv.ui.search.SearchViewModel
import com.kirin.bilitv.ui.settings.AppUpdateController
import com.kirin.bilitv.ui.settings.AppUpdateDialog
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.settings.SettingsScreen
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliMotion
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.HomeColorScheme
import com.kirin.bilitv.ui.theme.HomeThemes
import com.kirin.bilitv.ui.theme.LocalHomeColors
import com.kirin.bilitv.ui.transition.PlaybackSharedAnimatedScope
import com.kirin.bilitv.ui.transition.PlaybackSharedTransitionLayout
import com.kirin.bilitv.ui.transition.PlaybackTransitionPolicy
import com.kirin.bilitv.ui.transition.playbackSharedBounds
import com.kirin.bilitv.ui.transition.playbackSharedTransitionKey
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

private const val PlaybackFocusRestoreRetryCount = 8
private const val ExitConfirmWindowMs = 3_000L
// P0：精选页连续返回第 3 次（间隔 <2s）直接退出应用。

// F5：精选页侧栏自动收起。日志只在测量包打开（最终包 false），不产生常驻开销。
private const val DiagSidebarLogTag = "FeaturedSidebarDiag"
private const val DiagSidebarLogs = false

private fun isConstrainedTvUiDevice(context: android.content.Context): Boolean {
  return DeviceCapabilityProfile.isConstrainedTvUi(context)
}

@Composable
fun BiliTvApp(
  videoRepository: VideoRepository,
  playbackRepository: PlaybackRepository,
  videoInteractionRepository: VideoInteractionRepository,
  danmakuSettingsStore: DanmakuSettingsStore,
  playbackHttpClient: OkHttpClient,
  codecCapabilityProbe: CodecCapabilityProbe,
  authRepository: AuthRepository,
  appSettingsStore: AppSettingsStore,
  appCacheManager: AppCacheManager,
  searchHistoryStore: SearchHistoryStore,
  sessionStore: SessionStore,
) {
  // T-25 a：首帧直接吃 Application 预热好的设置快照（Tab 数与主题色都和持久化值一致，不再读回后跳变）。
  // 快照还没备好时退回只有「推荐」一个分区，绝不让 12 个默认 Tab 整排闪一下。
  // AppSettingsStore 保证至少保留 1 个分区。
  val settings by appSettingsStore.settings.collectAsState(
    initial = appSettingsStore.cachedSnapshotOrNull()
      ?: AppSettings(enabledHomeSections = setOf(HomeSection.Recommend)),
  )
  val context = LocalContext.current
  val localizedContext = remember(context, settings.chineseTextVariant) {
    context.localizedContext(settings.chineseTextVariant)
  }
  val textConverter = remember(settings.chineseTextVariant) {
    ChineseTextConverters.forVariant(settings.chineseTextVariant)
  }
  val userSession by sessionStore.session.collectAsState(initial = UserSession())
  val interactionProfile = rememberInteractionProfile()
  val interactionMode = interactionProfile.legacyMode
  val tvInteractionEnabled = interactionMode == InteractionMode.Tv
  val codecCapability = remember(codecCapabilityProbe) { codecCapabilityProbe.probe() }
  val autoConfirmOnFocus = settings.autoConfirmOnFocus && tvInteractionEnabled
  val autoRefreshOnSwitch = autoConfirmOnFocus && settings.autoRefreshOnSwitch
  val liquidGlassCardsSupported = remember { supportsLiquidGlassCards() }
  val constrainedTvUiDevice = remember { isConstrainedTvUiDevice(context) }
  val performancePolicy = remember(settings.visualPerformanceMode, settings.liquidGlassCardsEnabled, constrainedTvUiDevice) {
    AppPerformancePolicy.fromSettings(
      settings = settings,
      constrainedTvUi = constrainedTvUiDevice,
    )
  }
  val homeColors = remember(settings.homeThemeVariant) {
    HomeThemes.fromVariant(settings.homeThemeVariant)
  }
  val liquidGlassBackdrop = rememberLayerBackdrop()
  val activeLiquidGlassBackdrop = liquidGlassBackdrop.takeIf {
    performancePolicy.liquidGlassCardsEnabled && liquidGlassCardsSupported
  }
  // 视觉档位只影响 UI 特效，不联动解码器选择：低端档仍按用户/自动策略取流，避免误降 4K 编码能力。
  val effectivePlaybackCodecPreference = settings.playbackCodecPreference
  val recommendViewModel: RecommendViewModel = viewModel(
    factory = remember(videoRepository) {
      RecommendViewModel.factory(videoRepository)
    },
  )
  val featuredViewModel: FeaturedViewModel = viewModel(
    factory = remember(videoRepository) {
      FeaturedViewModel.factory(videoRepository)
    },
  )
  val searchViewModel: SearchViewModel = viewModel(
    factory = remember(videoRepository, searchHistoryStore) {
      SearchViewModel.factory(
        videoRepository = videoRepository,
        searchHistoryStore = searchHistoryStore,
      )
    },
  )
  val dynamicFeedViewModel: DynamicFeedViewModel = viewModel(
    factory = remember(videoRepository) {
      DynamicFeedViewModel.factory(videoRepository)
    },
  )
  val historyFeedViewModel: HistoryFeedViewModel = viewModel(
    factory = remember(videoRepository) {
      HistoryFeedViewModel.factory(videoRepository)
    },
  )
  val favoritesFeedViewModel: FavoritesFeedViewModel = viewModel(
    factory = remember(videoRepository) {
      FavoritesFeedViewModel.factory(videoRepository)
    },
  )
  // vc143：直播页搬到顶部栏第 5 项，数据源与播放页共用 AppContainer 里的 LiveRepository。
  val liveRepository = remember(context) {
    (context.applicationContext as BiliTvApplication).appContainer.liveRepository
  }
  val liveHomeViewModel: LiveHomeViewModel = viewModel(
    factory = remember(liveRepository) {
      LiveHomeViewModel.factory(liveRepository)
    },
  )
  // vc146：动漫/影视 PGC 模块（索引 3/4 行 + 详情取第 1 集）。
  val pgcRepository = remember(context) {
    (context.applicationContext as BiliTvApplication).appContainer.pgcRepository
  }
  val pgcHomeViewModel: PgcHomeViewModel = viewModel(
    factory = remember(pgcRepository) {
      PgcHomeViewModel.factory(pgcRepository)
    },
  )
  val playbackSessionViewModel: PlaybackSessionViewModel = viewModel(
    factory = PlaybackSessionViewModel.Factory,
  )
  val playbackRequest by playbackSessionViewModel.activeRequest.collectAsState()
  val navigationViewModel: AppShellNavigationViewModel = viewModel()
  val navigationState by navigationViewModel.state.collectAsState()
  val selectedDestination = navigationState.selectedDestination
  val accountSelected = navigationState.accountSelected
  val coroutineScope = rememberCoroutineScope()
  val shellFocusState = remember { AppShellFocusState() }
  val recommendFocusState = remember { RecommendFocusState() }
  val featuredFocusState = remember { FeaturedFocusState() }
  // F4：精选页沉浸态——侧栏默认收起（视频铺满整屏），按返回时浮出并接管焦点。
  // F5：浮出后按「亮起时刻」锚定 4 秒自动收起（SystemClock.elapsedRealtime），侧栏内任意按键重置计时。
  var featuredSidebarRevealed by remember { mutableStateOf(false) }
  var featuredSidebarFocusPending by remember { mutableStateOf(false) }
  var featuredSidebarShownAtMs by remember { mutableLongStateOf(0L) }
  var featuredSidebarTick by remember { mutableIntStateOf(0) }
  // F5：内容区焦点令牌。精选页的内容焦点 requester 在 FeaturedScreen 内部，
  // 外壳只能通过递增令牌让它自己把焦点收回来（收起侧栏 / 进入精选两种时机）。
  var featuredContentFocusKey by remember { mutableIntStateOf(0) }
  val dynamicFeedFocusState = remember { UserFeedFocusState() }
  val historyFeedFocusState = remember { UserFeedFocusState() }
  val searchFocusState = remember { SearchFocusState() }
  var initialHomeFocusPending by remember { mutableStateOf(true) }
  var startupShellFocusPending by remember {
    mutableStateOf(tvInteractionEnabled && playbackRequest == null)
  }
  var recommendManualRefreshKey by rememberSaveable { mutableStateOf(0) }
  var featuredManualRefreshKey by rememberSaveable { mutableStateOf(0) }
  var dynamicManualRefreshKey by rememberSaveable { mutableStateOf(0) }
  var historyManualRefreshKey by rememberSaveable { mutableStateOf(0) }
  var lastAppExitBackPressMs by remember { mutableStateOf(0L) }
  // P0：设置页返回目标（进入设置前的页面）。
  // vc147 问题4：精选页第 1 次返回直接退出沉浸播放并回主页，播放键只用来暂停+收控件。
  var featuredStopPlaybackKey by remember { mutableIntStateOf(0) }
  // UIUX-01：精选页覆盖层（设置面板/三连菜单）的返回优先权。壳层根预览先问它，避免面板开着按返回直接退页。
  val featuredBackInterceptor = remember { FeaturedBackInterceptor() }
  // FIX-BACK-01：搜索页/PGC 分区/直播首页的页面级返回优先权（此前被壳层根预览吞掉）。
  val pageBackInterceptor = remember { PageBackInterceptor() }
  var lastNonSettingsDestination by remember { mutableStateOf(AppDestination.Recommend) }
  var appExitConfirmToast by remember { mutableStateOf<Toast?>(null) }
  var cacheSizeBytes by remember { mutableStateOf<Long?>(null) }

  // BT-UPDATE-01：内建更新只在设置页里按需触发，不进入首页冷启路径。
  val appUpdateController = remember { AppUpdateController(localizedContext) }
  var updateDialogVisible by remember { mutableStateOf(false) }
  DisposableEffect(appUpdateController) {
    onDispose { appUpdateController.close() }
  }

  // P0：记录进入设置前的页面，设置页按返回时回到这里（精选/主页/推荐）。
  LaunchedEffect(selectedDestination, accountSelected) {
    if (!accountSelected && selectedDestination != AppDestination.Settings) {
      lastNonSettingsDestination = selectedDestination
    }
    // vc147 问题4：离开精选页无需复位状态，返回行为改为一次即回主页。
  }

  LaunchedEffect(performancePolicy.imageMemoryCacheEnabled) {
    if (!performancePolicy.imageMemoryCacheEnabled) {
      context.imageLoader.memoryCache?.clear()
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      appExitConfirmToast?.cancel()
    }
  }

  fun showAppExitConfirmToast() {
    appExitConfirmToast?.cancel()
    appExitConfirmToast = Toast.makeText(localizedContext, R.string.app_exit_confirm_toast, Toast.LENGTH_SHORT).also { toast ->
      toast.show()
    }
  }

  fun cancelAppExitConfirmToast() {
    appExitConfirmToast?.cancel()
    appExitConfirmToast = null
  }

  fun refreshCacheSize() {
    coroutineScope.launch {
      cacheSizeBytes = appCacheManager.cacheSizeBytes()
    }
  }

  fun requestManualRefresh(destination: AppDestination) {
    when (destination) {
      AppDestination.Recommend -> recommendManualRefreshKey += 1
      AppDestination.Featured -> featuredManualRefreshKey += 1
      AppDestination.Dynamic -> dynamicManualRefreshKey += 1
      AppDestination.History -> historyManualRefreshKey += 1
      else -> Unit
    }
  }

  fun selectDestination(destination: AppDestination) {
    if (selectedDestination == AppDestination.Search && destination != AppDestination.Search) {
      searchViewModel.clear()
      searchFocusState.clear()
    }
    // F5：任何路径进入精选页都以「侧栏收起」的沉浸态开场（含从首页侧栏点「精选」进来的路径），
    // 并把焦点明确交回内容区，避免侧栏消失后焦点悬空、上下键失效。
    if (destination == AppDestination.Featured && selectedDestination != AppDestination.Featured) {
      featuredSidebarRevealed = false
      featuredSidebarFocusPending = false
      featuredSidebarShownAtMs = 0L
      featuredContentFocusKey += 1
    }
    // UIUX-01：离开精选页时清掉返回拦截器，避免旧页面的面板状态残留挡住其它页面的返回键。
    if (destination != AppDestination.Featured) {
      featuredBackInterceptor.handler = null
    }
    val destinationChanged = selectedDestination != destination
    if (!destinationChanged) {
      requestManualRefresh(destination)
    }
    navigationViewModel.selectDestination(destination)
  }

  // F5：收起精选页侧栏并把焦点交回内容区（同一处逻辑里完成，避免「栏没了焦点还在侧栏」）。
  fun dismissFeaturedSidebar() {
    if (selectedDestination != AppDestination.Featured) {
      return
    }
    featuredSidebarRevealed = false
    featuredSidebarFocusPending = false
    featuredSidebarShownAtMs = 0L
    if (DiagSidebarLogs) {
      Log.i(DiagSidebarLogTag, "dismiss t=${SystemClock.elapsedRealtime()} ms")
    }
    featuredContentFocusKey += 1
  }

  // F5：侧栏内任意按键都从「此刻」重新计 4 秒。
  fun noteFeaturedSidebarInteraction() {
    if (selectedDestination != AppDestination.Featured || !featuredSidebarRevealed) {
      return
    }
    featuredSidebarShownAtMs = SystemClock.elapsedRealtime()
    featuredSidebarTick += 1
    if (DiagSidebarLogs) {
      Log.i(DiagSidebarLogTag, "reset shownAt=$featuredSidebarShownAtMs tick=$featuredSidebarTick")
    }
  }

  fun moveIntoDestination(destination: AppDestination): Boolean {
    if (accountSelected) {
      return false
    }
    // F4：从侧栏回到精选内容区时，侧栏重新收起，让画面继续保持铺满。
    // F5：收起时把焦点一起交回内容区（右键回视频）。
    if (destination == AppDestination.Featured) {
      if (selectedDestination == AppDestination.Featured && featuredSidebarRevealed) {
        dismissFeaturedSidebar()
      } else {
        featuredSidebarRevealed = false
        featuredSidebarFocusPending = false
        featuredSidebarShownAtMs = 0L
      }
    }
    if (selectedDestination != destination) {
      selectDestination(destination)
      shellFocusState.requestContentFocusRestore(destination)
      return true
    }
    val focused = shellFocusState.requestDestinationFocus(destination)
    if (!focused) {
      shellFocusState.requestContentFocusRestore(destination)
    }
    return true
  }

  fun requestSidebarFocus(): Boolean {
    // F4：精选页是沉浸态，侧栏默认收起（视频铺满整屏）。此时按返回先把侧栏浮出来，
    // 等它组合完成后再请求焦点（同一帧里侧栏还不存在，直接 requestFocus 会失败）。
    // F5：浮出瞬间记下亮起时刻，4 秒无操作自动收起。
    if (selectedDestination == AppDestination.Featured && !featuredSidebarRevealed) {
      featuredSidebarShownAtMs = SystemClock.elapsedRealtime()
      featuredSidebarTick += 1
      featuredSidebarRevealed = true
      featuredSidebarFocusPending = true
      if (DiagSidebarLogs) {
        Log.i(DiagSidebarLogTag, "reveal shownAt=$featuredSidebarShownAtMs")
      }
      return true
    }
    val requester = if (accountSelected && !userSession.isLoggedIn) {
      shellFocusState.accountFocusRequester
    } else {
      // vc144：账号已登录时头像是不可聚焦的（AccountStatusAvatar），若 accountSelected 还留着 true，
      // 之前会去 requestFocus 一个不存在的节点 → 抛异常 → 左键静默失效。
      shellFocusState.navFocusRequesters.getOrElse(selectedDestination) { shellFocusState.accountFocusRequester }
    }
    val focused = runCatching { requester.requestFocus() }.isSuccess
    if (!focused) {
      // 侧栏可能刚好在重组（例：设置页刚切进来），下一帧再试一次。
      coroutineScope.launch {
        withFrameNanos { }
        runCatching { requester.requestFocus() }
      }
    }
    return true
  }

  fun VideoSummary.toPlaybackRequest(forceStartPosition: Boolean = false): PlaybackRequest {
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
      forceStartPosition = forceStartPosition,
      historyPage = historyPage,
      advanceToNextHistoryEpisode = advanceToNextEpisode,
      singleBackExit = singleBackExit,
    )
  }

  // F4：侧栏浮出后，等一帧再请求焦点（同一帧里侧栏还没组合出来）。
  LaunchedEffect(featuredSidebarRevealed, featuredSidebarFocusPending, selectedDestination) {
    if (!featuredSidebarRevealed || !featuredSidebarFocusPending) {
      return@LaunchedEffect
    }
    withFrameNanos { }
    val focused = runCatching {
      if (accountSelected) {
        shellFocusState.accountFocusRequester.requestFocus()
      } else {
        shellFocusState.navFocusRequesters.getValue(selectedDestination).requestFocus()
      }
    }.isSuccess
    if (focused) {
      featuredSidebarFocusPending = false
    }
  }

  // F5：精选页侧栏 4 秒自动收起。计时按「亮起时刻」锚定 remainingMs（不是从协程启动算），
  // 复用 BiliMotion.PlayerControlsAutoHideMs；收起与焦点归还放在同一段逻辑里，避免栏没了焦点还在栏里。
  LaunchedEffect(
    featuredSidebarRevealed,
    featuredSidebarShownAtMs,
    featuredSidebarTick,
    selectedDestination,
    accountSelected,
  ) {
    if (!featuredSidebarRevealed || accountSelected || selectedDestination != AppDestination.Featured) {
      return@LaunchedEffect
    }
    val remainingMs = (featuredSidebarShownAtMs + BiliMotion.PlayerControlsAutoHideMs - SystemClock.elapsedRealtime())
      .coerceIn(0L, BiliMotion.PlayerControlsAutoHideMs)
    if (DiagSidebarLogs) {
      Log.i(DiagSidebarLogTag, "timer start shownAt=$featuredSidebarShownAtMs remaining=$remainingMs t=${SystemClock.elapsedRealtime()} ms")
    }
    delay(remainingMs)
    if (DiagSidebarLogs) {
      Log.i(DiagSidebarLogTag, "autohide t=${SystemClock.elapsedRealtime()} ms")
    }
    dismissFeaturedSidebar()
  }

  LaunchedEffect(userSession.isLoggedIn, tvInteractionEnabled) {
    if (userSession.isLoggedIn && accountSelected) {
      selectDestination(AppDestination.Recommend)
      if (tvInteractionEnabled) {
        runCatching {
          shellFocusState.contentFocusRequester.requestFocus()
        }
      }
    }
  }

  LaunchedEffect(userSession.isLoggedIn, userSession.face, userSession.uname) {
    if (userSession.isLoggedIn && (userSession.face.isNullOrBlank() || userSession.uname.isNullOrBlank())) {
      runCatching {
        authRepository.refreshUserProfile()
      }
    }
  }

  LaunchedEffect(selectedDestination) {
    if (selectedDestination == AppDestination.Settings) {
      refreshCacheSize()
    }
  }

  CompositionLocalProvider(
    LocalContext provides localizedContext,
    LocalBiliPerformancePolicy provides performancePolicy,
	    LocalChineseTextConverter provides textConverter,
	    LocalInteractionProfile provides interactionProfile,
	    LocalInteractionMode provides interactionMode,
    LocalHomeColors provides homeColors,
    LocalLiquidGlassBackdrop provides activeLiquidGlassBackdrop,
  ) {
    val activePlaybackRequest = playbackRequest
    var visiblePlaybackRequest by remember { mutableStateOf(activePlaybackRequest) }
    var playbackSharedKey by remember { mutableStateOf<String?>(null) }
    var playbackSharedThumbnailUrl by remember { mutableStateOf<String?>(null) }
    var playbackExitFrame by remember { mutableStateOf<ImageBitmap?>(null) }
    var playbackExitCoverVisible by remember { mutableStateOf(false) }
    var playerContentVisible by remember { mutableStateOf(activePlaybackRequest != null) }
    var playbackSharedTransitionActive by remember { mutableStateOf(false) }
    var playbackTransitionToken by remember { mutableStateOf(0) }
    LaunchedEffect(
      startupShellFocusPending,
      activePlaybackRequest,
      tvInteractionEnabled,
      selectedDestination,
      accountSelected,
    ) {
      if (!startupShellFocusPending || activePlaybackRequest != null || !tvInteractionEnabled) {
        return@LaunchedEffect
      }
      repeat(PlaybackFocusRestoreRetryCount) {
        withFrameNanos { }
        val focused = runCatching {
          if (accountSelected) {
            shellFocusState.accountFocusRequester.requestFocus()
          } else {
            shellFocusState.navFocusRequesters.getValue(selectedDestination).requestFocus()
          }
        }.getOrDefault(false)
        if (focused) {
          startupShellFocusPending = false
          return@LaunchedEffect
        }
      }
      startupShellFocusPending = false
    }

    LaunchedEffect(activePlaybackRequest, shellFocusState.pendingContentFocusDestination, selectedDestination, accountSelected) {
      if (activePlaybackRequest != null) {
        return@LaunchedEffect
      }
      val destination = shellFocusState.pendingContentFocusDestination ?: return@LaunchedEffect
      if (accountSelected || selectedDestination != destination) {
        return@LaunchedEffect
      }
      repeat(PlaybackFocusRestoreRetryCount) {
        withFrameNanos { }
        if (shellFocusState.requestDestinationFocus(destination)) {
          shellFocusState.clearPendingContentFocusDestination()
          return@LaunchedEffect
        }
      }
    }

    fun startPlaybackFromCard(
      video: VideoSummary,
      forceStartPosition: Boolean = false,
    ) {
      if (visiblePlaybackRequest != null || playbackSharedTransitionActive) {
        return
      }
      val request = video.toPlaybackRequest(forceStartPosition = forceStartPosition)
      val playbackFocusOrigin = when (selectedDestination) {
        AppDestination.Recommend -> PlaybackFocusOrigin(
          destination = selectedDestination,
          index = recommendFocusState.focusedVideoIndex,
          key = recommendFocusState.focusedVideoKey,
        )
        AppDestination.Search -> PlaybackFocusOrigin(
          destination = selectedDestination,
          index = searchFocusState.focusedResultIndex,
          key = searchFocusState.focusedResultKey,
        )
        AppDestination.Featured -> PlaybackFocusOrigin(
          destination = selectedDestination,
          index = featuredFocusState.focusedVideoIndex,
          key = featuredFocusState.focusedVideoKey,
        )
        AppDestination.Dynamic -> PlaybackFocusOrigin(
          destination = selectedDestination,
          index = dynamicFeedFocusState.focusedVideoIndex,
          key = dynamicFeedFocusState.focusedVideoKey,
        )
        AppDestination.History -> PlaybackFocusOrigin(
          destination = selectedDestination,
          index = historyFeedFocusState.focusedVideoIndex,
          key = historyFeedFocusState.focusedVideoKey,
        )
        AppDestination.Settings -> null
      }
      playbackFocusOrigin?.let(navigationViewModel::rememberPlaybackFocusOrigin)
      val sharedTransitionEnabled = PlaybackTransitionPolicy.shouldAnimateEntry(
        motionEnabled = performancePolicy.motionEnabled,
        thumbnailAvailable = video.pic.isNotBlank(),
      )
      playbackSessionViewModel.startOrUpdate(request)
      visiblePlaybackRequest = request
      playbackExitFrame = null
      playbackExitCoverVisible = false
      if (!sharedTransitionEnabled) {
        playbackSharedKey = null
        playbackSharedThumbnailUrl = null
        playerContentVisible = true
        playbackSharedTransitionActive = false
        playbackTransitionToken += 1
        return
      }

      playbackSharedKey = video.playbackSharedTransitionKey()
      playbackSharedThumbnailUrl = video.pic
      playerContentVisible = false
      playbackSharedTransitionActive = true
      val token = playbackTransitionToken + 1
      playbackTransitionToken = token
      coroutineScope.launch {
        delay(BiliMotion.PlaybackHeroTransitionMs.toLong())
        if (playbackTransitionToken != token) {
          return@launch
        }
        playerContentVisible = true
        playbackSharedTransitionActive = false
      }
    }

    // F7 S3：直播复用 S2 已验收的 LivePlayerActivity（显式 Intent，extra 与 am start 一致），
    // 不接入点播 PlaybackSessionViewModel，避免影响 4K 点播链路。
    fun startLiveRoom(roomId: Long) {
      val intent = Intent(context, LivePlayerActivity::class.java).apply {
        putExtra(LiveDefaults.ExtraRoomId, roomId.toString())
        putExtra(LiveDefaults.ExtraQn, LiveDefaults.Qn)
      }
      context.startActivity(intent)
    }

    fun finishPlaybackWithSharedTransition() {
      val playbackFocusOrigin = navigationViewModel.consumePlaybackFocusOrigin()
      playbackFocusOrigin?.let { origin ->
        when (origin.destination) {
          AppDestination.Recommend -> {
            recommendFocusState.focusedVideoIndex = origin.index
            recommendFocusState.focusedVideoKey = origin.key
          }
          AppDestination.Search -> {
            searchFocusState.focusedResultIndex = origin.index
            searchFocusState.focusedResultKey = origin.key
          }
          AppDestination.Featured -> {
            featuredFocusState.focusedVideoIndex = origin.index
            featuredFocusState.focusedVideoKey = origin.key
          }
          AppDestination.Dynamic -> {
            dynamicFeedFocusState.focusedVideoIndex = origin.index
            dynamicFeedFocusState.focusedVideoKey = origin.key
          }
          AppDestination.History -> {
            historyFeedFocusState.focusedVideoIndex = origin.index
            historyFeedFocusState.focusedVideoKey = origin.key
          }
          AppDestination.Settings -> Unit
        }
      }
      shellFocusState.requestPlaybackFocusRestore(
        playbackFocusOrigin?.destination ?: selectedDestination,
      )
      val sharedTransitionEnabled = PlaybackTransitionPolicy.shouldAnimateExit(
        motionEnabled = performancePolicy.motionEnabled,
        sharedKeyAvailable = playbackSharedKey != null,
        exitFrameAvailable = playbackExitFrame != null,
      )
      val token = playbackTransitionToken + 1
      playbackTransitionToken = token
      if (!sharedTransitionEnabled) {
        playerContentVisible = false
        playbackSessionViewModel.clear()
        visiblePlaybackRequest = null
        playbackSharedKey = null
        playbackSharedThumbnailUrl = null
        playbackExitFrame = null
        playbackExitCoverVisible = false
        playbackSharedTransitionActive = false
        return
      }

      playbackSharedTransitionActive = true
      playbackExitCoverVisible = true
      coroutineScope.launch {
        withFrameNanos { }
        if (playbackTransitionToken != token) {
          return@launch
        }
        playerContentVisible = false
        playbackSessionViewModel.clear()
        visiblePlaybackRequest = null
        delay(BiliMotion.PlaybackHeroTransitionMs.toLong())
        withFrameNanos { }
        if (playbackTransitionToken != token) {
          return@launch
        }
        playbackSharedKey = null
        playbackSharedThumbnailUrl = null
        playbackExitFrame = null
        playbackExitCoverVisible = false
        playbackSharedTransitionActive = false
      }
    }

    // vc146 Bug3：精选页不再有独立的 3 连退计数（旧 handleFeaturedTripleBack 已删除），
    // 返回语义统一由下面 handleShellBack 的 Featured 分层处理：
    //   第 1 次 = 退出播放（暂停并收起控件，留在精选页）
    //   第 2 次 = 回主页（推荐 destination，并记录一次退出确认）
    //   第 3 次 = 在主页命中「再按一次退出」窗口，直接 finish

    Box(
      modifier = Modifier
        .fillMaxSize()
        .onPreviewKeyEvent { event ->
          // vc146 Bug3：返回键只走内层 handleShellBack 一套逻辑（精选分层：退出播放→回主页→再按一次退出），
          // 这里不再另起 3 连退计数，避免两套返回计数互相打架。
          if (
            event.type == KeyEventType.KeyDown &&
            event.key == Key.DirectionLeft &&
            selectedDestination == AppDestination.Settings
          ) {
            // P0：设置页任意焦点位置按左键一次即回左侧栏，不再需要「右栏→列表→侧栏」两跳。
            // vc144：这里必须吃掉这个左键（返回 true），否则默认焦点遍历会把焦点留在设置项。
            requestSidebarFocus()
            true
          } else {
            false
          }
        },
    ) {
    PlaybackSharedTransitionLayout {
      AnimatedContent(
        targetState = visiblePlaybackRequest,
        transitionSpec = {
          if (
            PlaybackTransitionPolicy.shouldRetainOutgoingContent(
              motionEnabled = performancePolicy.motionEnabled,
              sharedTransitionActive = playbackSharedTransitionActive,
            )
          ) {
            fadeIn(animationSpec = tween(durationMillis = 1)) togetherWith
              fadeOut(
                animationSpec = tween(durationMillis = BiliMotion.PlaybackHeroTransitionMs),
                targetAlpha = 1f,
              ) using
              SizeTransform(clip = false)
          } else {
            EnterTransition.None togetherWith ExitTransition.None
          }
        },
        label = "playbackSharedTransition",
      ) { displayedPlaybackRequest ->
        PlaybackSharedAnimatedScope(animatedVisibilityScope = this) {
      // 返回键语义统一收口：任意焦点位置（含左侧栏焦点）都先走壳层，避免返回被侧栏焦点吞掉。
      fun handleShellBack(): Boolean {
        if (activePlaybackRequest != null || playbackSharedTransitionActive) {
          return false
        }
        val now = SystemClock.elapsedRealtime()
        // F5：精选页侧栏浮出态按返回 = 收起侧栏 + 焦点回视频，不进入退出应用二次确认。
        if (!accountSelected && selectedDestination == AppDestination.Featured && featuredSidebarRevealed) {
          dismissFeaturedSidebar()
          return true
        }
        // vc147 问题4：精选页返回改回「一次返回就退出沉浸播放、回原页面」。
        //   第 1 次：暂停 + 收控件 + 停当前帧（featuredStopPlaybackKey），并立即回主页（推荐），
        //            同时开始退出确认计时、弹「再按一次返回键退出APP」；
        //   第 2 次：走下面的全局退出确认判定，正常退出 APP。
        //   之前把第 1 下只用来暂停、第 2 下才回页面，导致用户按第一下完全没反馈（画面还在放、弹幕还在滚）。
        if (!accountSelected && selectedDestination == AppDestination.Featured) {
          featuredStopPlaybackKey += 1
          selectDestination(AppDestination.Recommend)
          lastAppExitBackPressMs = now
          cancelAppExitConfirmToast()
          showAppExitConfirmToast()
          return true
        }
        // P0：设置页按返回 = 回上一级页面（进入设置前的页面），不困死在设置页。
        if (!accountSelected && selectedDestination == AppDestination.Settings) {
          cancelAppExitConfirmToast()
          selectDestination(lastNonSettingsDestination)
          return true
        }
        if (now - lastAppExitBackPressMs <= ExitConfirmWindowMs) {
          cancelAppExitConfirmToast()
          context.findActivity()?.finish()
        } else {
          lastAppExitBackPressMs = now
          showAppExitConfirmToast()
        }
        return true
      }

      if (displayedPlaybackRequest == null) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            // 根层先吃返回键：侧栏焦点在时系统/Compose 默认返回链路会被吞，这里直接兜住。
            .onPreviewKeyEvent { event ->
              if (event.type == KeyEventType.KeyDown && event.key == Key.Back) {
                // UIUX-01：精选页覆盖层（设置面板/三连菜单）优先消费，只有它说「没开」才走壳层退页。
                // FIX-BACK-01：其次问页面级返回（搜索回键盘 / PGC 回顶部栏 / 直播收键盘），
                //             最后才是壳层退出确认。页面返回只在对应页面注册，不影响主页/精选。
                if (featuredBackInterceptor.handler?.invoke() == true) {
                  true
                } else if (pageBackInterceptor.dispatch()) {
                  true
                } else {
                  handleShellBack()
                }
              } else {
                false
              }
            },
        ) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .then(
              if (activeLiquidGlassBackdrop != null) {
                Modifier.layerBackdrop(liquidGlassBackdrop)
              } else {
                Modifier
              },
            ),
        ) {
          HomeAppBackground(
            colors = homeColors,
            refinedVisualsEnabled = performancePolicy.refinedVisualEffectsEnabled,
            cinematicVisualsEnabled = performancePolicy.cinematicVisualEffectsEnabled,
          )
        }
    BackHandler(enabled = activePlaybackRequest == null && !playbackSharedTransitionActive) {
          // FIX-BACK-01：手势/系统返回同样先问页面与精选覆盖层，保持与物理 BACK 一条语义。
          val handled = featuredBackInterceptor.handler?.invoke() == true || pageBackInterceptor.dispatch()
          if (!handled) {
            handleShellBack()
          }
        }
	        AdaptiveAppScaffold(
	          selectedDestination = selectedDestination,
	          accountSelected = accountSelected,
	          userSession = userSession,
	          autoConfirmOnFocus = autoConfirmOnFocus && !startupShellFocusPending,
	          accountFocusRequester = shellFocusState.accountFocusRequester,
	          navFocusRequesters = shellFocusState.navFocusRequesters,
	          contentPaddingEnabled = accountSelected || selectedDestination != AppDestination.Search,
	          // F4：精选页整屏承载视频（无内容内边距），侧栏改为浮层并按需浮出。
	          immersiveContent = !accountSelected && selectedDestination == AppDestination.Featured,
	          sidebarVisible = !accountSelected &&
	            (selectedDestination != AppDestination.Featured || featuredSidebarRevealed),
	          // F5：侧栏内任意按键都重置自动收起计时（不改 AppSidebar 内部）。
	          onSidebarKeyEvent = ::noteFeaturedSidebarInteraction,
	          onAccountSelected = {
	            navigationViewModel.selectAccount()
	          },
	          onDestinationSelected = { destination ->
	            selectDestination(destination)
	          },
	          shouldAutoConfirmDestination = {
	            shouldAutoConfirmDestinationOnFocus(
	              autoConfirmOnFocus = autoConfirmOnFocus,
	              startupFocusPending = startupShellFocusPending,
	            )
	          },
	          onMoveRight = { destination ->
	            moveIntoDestination(destination)
	          },
	        ) {
	            if (accountSelected) {
	              AccountScreen(
	                userSession = userSession,
	                authRepository = authRepository,
	              )
            } else {
              when (selectedDestination) {
                AppDestination.Recommend -> RecommendScreen(
                  viewModel = recommendViewModel,
                  focusState = recommendFocusState,
                  firstItemFocusRequester = shellFocusState.contentFocusRequester,
                  enabledHomeSections = settings.enabledHomeSections,
                  autoConfirmOnFocus = autoConfirmOnFocus,
                  autoRefreshOnSwitch = autoRefreshOnSwitch,
                  manualRefreshKey = recommendManualRefreshKey,
                  restoreFocusRequestKey = shellFocusState.restoreFocusRequestKeyFor(AppDestination.Recommend),
                  onRestoreFocusHandled = { key ->
                    shellFocusState.clearFocusRestoreRequest(AppDestination.Recommend, key)
                  },
                  requestInitialFocus = tvInteractionEnabled && initialHomeFocusPending,
                  onInitialFocusRequested = {
                    initialHomeFocusPending = false
                  },
                  onMoveLeftToNav = ::requestSidebarFocus,
                  onVideoSelected = { video ->
                    startPlaybackFromCard(video)
                  },
                  liveViewModel = liveHomeViewModel,
                  pgcViewModel = pgcHomeViewModel,
                  onLiveRoomSelected = ::startLiveRoom,
                  backInterceptor = pageBackInterceptor,
                )
                AppDestination.Featured -> FeaturedScreen(
                  viewModel = featuredViewModel,
                  focusState = featuredFocusState,
                  firstItemFocusRequester = shellFocusState.featuredFocusRequester,
                  manualRefreshKey = featuredManualRefreshKey,
                  restoreFocusRequestKey = shellFocusState.restoreFocusRequestKeyFor(AppDestination.Featured),
                  onRestoreFocusHandled = { key ->
                    shellFocusState.clearFocusRestoreRequest(AppDestination.Featured, key)
                  },
                  playbackRepository = playbackRepository,
                  interactionRepository = videoInteractionRepository,
                  playbackHttpClient = playbackHttpClient,
                  codecPreference = effectivePlaybackCodecPreference,
                  qualityPreference = settings.playbackQualityPreference,
                  completionBehavior = settings.featuredCompletionBehavior,
                  danmakuSettingsStore = danmakuSettingsStore,
                  onMoveLeftToNav = ::requestSidebarFocus,
                  sidebarRevealed = featuredSidebarRevealed,
                  onCollapseSidebar = ::dismissFeaturedSidebar,
                  contentFocusRequestKey = featuredContentFocusKey,
                  stopPlaybackKey = featuredStopPlaybackKey,
                  backInterceptor = featuredBackInterceptor,
                )
                AppDestination.Search -> SearchScreen(
                  viewModel = searchViewModel,
                  focusState = searchFocusState,
                  firstItemFocusRequester = shellFocusState.searchFocusRequester,
                  restoreFocusRequestKey = shellFocusState.restoreFocusRequestKeyFor(AppDestination.Search),
                  onRestoreFocusHandled = { key ->
                    shellFocusState.clearFocusRestoreRequest(AppDestination.Search, key)
                  },
                  onMoveLeftToNav = ::requestSidebarFocus,
                  onVideoSelected = { video ->
                    startPlaybackFromCard(video)
                  },
                  backInterceptor = pageBackInterceptor,
                )
                AppDestination.History -> HistoryBoardScreen(
                  historyViewModel = historyFeedViewModel,
                  favoritesViewModel = favoritesFeedViewModel,
                  isLoggedIn = userSession.isLoggedIn,
                  historyFocusState = historyFeedFocusState,
                  contentFocusRequester = shellFocusState.historyFocusRequester,
                  autoRefreshOnSwitch = autoRefreshOnSwitch,
                  manualRefreshKey = historyManualRefreshKey,
                  restoreFocusRequestKey = shellFocusState.restoreFocusRequestKeyFor(AppDestination.History),
                  onRestoreFocusHandled = { key ->
                    shellFocusState.clearFocusRestoreRequest(AppDestination.History, key)
                  },
                  onMoveLeftToNav = ::requestSidebarFocus,
                  onVideoSelected = { video ->
                    startPlaybackFromCard(video, forceStartPosition = true)
                  },
                )
                AppDestination.Dynamic -> DynamicFeedScreen(
                  viewModel = dynamicFeedViewModel,
                  isLoggedIn = userSession.isLoggedIn,
                  focusState = dynamicFeedFocusState,
                  autoRefreshOnSwitch = autoRefreshOnSwitch,
                  manualRefreshKey = dynamicManualRefreshKey,
                  firstItemFocusRequester = shellFocusState.dynamicFocusRequester,
                  restoreFocusRequestKey = shellFocusState.restoreFocusRequestKeyFor(AppDestination.Dynamic),
                  onRestoreFocusHandled = { key ->
                    shellFocusState.clearFocusRestoreRequest(AppDestination.Dynamic, key)
                  },
                  onMoveLeftToNav = ::requestSidebarFocus,
                  onVideoSelected = { video ->
                    startPlaybackFromCard(video)
                  },
                )
                AppDestination.Settings -> SettingsScreen(
                  settings = settings,
                  cacheSizeText = cacheSizeBytes?.let(::formatCacheSize) ?: stringResource(R.string.settings_clear_cache_calculating),
                  codecCapability = codecCapability,
                  firstItemFocusRequester = shellFocusState.settingsFocusRequester,
                  onMoveLeftToNav = ::requestSidebarFocus,
                  onVisualPerformanceModeChange = { mode ->
                    coroutineScope.launch {
                      appSettingsStore.setVisualPerformanceMode(mode)
                    }
                  },
                  liquidGlassCardsSupported = liquidGlassCardsSupported,
                  onLiquidGlassCardsEnabledChange = { enabled ->
                    coroutineScope.launch {
                      appSettingsStore.setLiquidGlassCardsEnabled(enabled)
                    }
                  },
                  onHomeThemeVariantChange = { variant ->
                    coroutineScope.launch {
                      appSettingsStore.setHomeThemeVariant(variant)
                    }
                  },
                  onChineseTextVariantChange = { variant ->
                    coroutineScope.launch {
                      appSettingsStore.setChineseTextVariant(variant)
                    }
                  },
                  onClearCache = {
                    coroutineScope.launch {
                      val result = appCacheManager.clearCache()
                      cacheSizeBytes = appCacheManager.cacheSizeBytes()
                      Toast.makeText(
                        localizedContext,
                        localizedContext.getString(R.string.settings_clear_cache_done, formatCacheSize(result.clearedBytes)),
                        Toast.LENGTH_SHORT,
                      ).show()
                    }
                  },
                  onSeekPreviewSpritesEnabledChange = { enabled ->
                    coroutineScope.launch {
                      appSettingsStore.setSeekPreviewSpritesEnabled(enabled)
                    }
                  },
                  onPlaybackQualityPreferenceChange = { preference ->
                    coroutineScope.launch {
                      appSettingsStore.setPlaybackQualityPreference(preference)
                    }
                  },
                  onPlaybackCodecPreferenceChange = { preference ->
                    coroutineScope.launch {
                      appSettingsStore.setPlaybackCodecPreference(preference)
                    }
                  },
                  onFeaturedCompletionBehaviorChange = { behavior ->
                    coroutineScope.launch {
                      appSettingsStore.setFeaturedCompletionBehavior(behavior)
                    }
                  },
                  onAirJumpAssistantEnabledChange = { enabled ->
                    coroutineScope.launch {
                      appSettingsStore.setAirJumpAssistantEnabled(enabled)
                    }
                  },
                  onConfirmPlaybackExitChange = { enabled ->
                    coroutineScope.launch {
                      appSettingsStore.setConfirmPlaybackExit(enabled)
                    }
                  },
                  onAutoPlayNextEpisodeChange = { enabled ->
                    coroutineScope.launch {
                      appSettingsStore.setAutoPlayNextEpisode(enabled)
                    }
                  },
                  onAutoPlayRelatedVideoChange = { enabled ->
                    coroutineScope.launch {
                      appSettingsStore.setAutoPlayRelatedVideo(enabled)
                    }
                  },
                  onAutoReturnHomeOnCompletionChange = { enabled ->
                    coroutineScope.launch {
                      appSettingsStore.setAutoReturnHomeOnCompletion(enabled)
                    }
                  },
                  onShowClockChange = { enabled ->
                    coroutineScope.launch {
                      appSettingsStore.setShowClock(enabled)
                    }
                  },
                  onShowMiniProgressBarChange = { enabled ->
                    coroutineScope.launch {
                      appSettingsStore.setShowMiniProgressBar(enabled)
                    }
                  },
                  onAutoConfirmOnFocusChange = { enabled ->
                    coroutineScope.launch {
                      appSettingsStore.setAutoConfirmOnFocus(enabled)
                    }
                  },
                  onAutoRefreshOnSwitchChange = { enabled ->
                    coroutineScope.launch {
                      appSettingsStore.setAutoRefreshOnSwitch(enabled)
                    }
                  },
                  onHomeSectionEnabledChange = { section, enabled ->
                    coroutineScope.launch {
                      appSettingsStore.setHomeSectionEnabled(section, enabled)
                    }
	                  },
                  onCheckUpdate = { updateDialogVisible = true },
                  updateRowValue = stringResource(
                    R.string.settings_update_row_value,
                    appUpdateController.rowValueVersion,
                  ),
	                )
	              }
	            }
	        }
	        if (updateDialogVisible) {
          // 独立窗口渲染，焦点与返回键都收在更新面板内，不会穿透到设置列表。
          AppUpdateDialog(
            controller = appUpdateController,
            onDismiss = { updateDialogVisible = false },
          )
        }
        if (playbackSharedTransitionActive) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(BiliColors.VideoBlack.copy(alpha = BiliFocus.PlaybackHeroScrimAlpha)),
          )
        }
      }
      } else {
        val playerContainerBackground = if (playerContentVisible) {
          BiliColors.VideoBlack
        } else {
          BiliColors.VideoBlack.copy(alpha = 0f)
        }
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(playerContainerBackground),
        ) {
          if (playerContentVisible) {
            PlayerScreen(
              request = displayedPlaybackRequest,
              videoRepository = videoRepository,
              playbackRepository = playbackRepository,
              interactionRepository = videoInteractionRepository,
              danmakuSettingsStore = danmakuSettingsStore,
              playbackHttpClient = playbackHttpClient,
              playbackCodecPreference = effectivePlaybackCodecPreference,
              playbackQualityPreference = settings.playbackQualityPreference,
              seekPreviewSpritesEnabled = settings.seekPreviewSpritesEnabled,
              airJumpAssistantEnabled = settings.airJumpAssistantEnabled,
              confirmPlaybackExit = settings.confirmPlaybackExit &&
                !displayedPlaybackRequest.singleBackExit,
              autoPlayNextEpisode = settings.autoPlayNextEpisode,
              autoPlayRelatedVideo = settings.autoPlayRelatedVideo,
              autoReturnHomeOnCompletion = settings.autoReturnHomeOnCompletion,
              showClock = settings.showClock,
              showMiniProgressBar = settings.showMiniProgressBar,
              captureExitFrame = performancePolicy.motionEnabled && playbackSharedKey != null,
              onExitFrameReady = { frame ->
                playbackExitFrame = frame
              },
              onPlaybackRequestChanged = playbackSessionViewModel::startOrUpdate,
              onBack = {
                finishPlaybackWithSharedTransition()
              },
            )
          }
          PlaybackSharedCoverTarget(
            sharedKey = playbackSharedKey,
            thumbnailUrl = playbackSharedThumbnailUrl,
            exitFrame = playbackExitFrame,
            visible = !playerContentVisible || playbackExitCoverVisible,
            modifier = Modifier.fillMaxSize(),
          )
        }
      }
      }
    }
  }
  }
}
}

@Composable
private fun PlaybackSharedCoverTarget(
  sharedKey: String?,
  thumbnailUrl: String?,
  exitFrame: ImageBitmap?,
  visible: Boolean,
  modifier: Modifier = Modifier,
) {
  if (sharedKey.isNullOrBlank() || !visible) {
    return
  }
  val sharedModifier = Modifier
    .then(modifier)
    .playbackSharedBounds(sharedKey)
  if (exitFrame != null) {
    Image(
      bitmap = exitFrame,
      contentDescription = null,
      contentScale = ContentScale.FillBounds,
      modifier = sharedModifier,
    )
  } else if (!thumbnailUrl.isNullOrBlank()) {
    val fallbackPainter = ColorPainter(BiliColors.Transparent)
    val context = LocalContext.current
    val performancePolicy = LocalBiliPerformancePolicy.current
    val thumbnailRequest = remember(
      context,
      thumbnailUrl,
      performancePolicy.videoThumbnailWidthPx,
      performancePolicy.videoThumbnailHeightPx,
      performancePolicy.videoThumbnailRgb565Enabled,
      performancePolicy.imageMemoryCacheEnabled,
    ) {
      buildVideoThumbnailRequest(
        context = context,
        url = thumbnailUrl,
        widthPx = performancePolicy.videoThumbnailWidthPx,
        heightPx = performancePolicy.videoThumbnailHeightPx,
        allowRgb565 = performancePolicy.videoThumbnailRgb565Enabled,
        memoryCacheEnabled = performancePolicy.imageMemoryCacheEnabled,
      )
    }
    AsyncImage(
      model = thumbnailRequest,
      contentDescription = null,
      contentScale = ContentScale.Crop,
      placeholder = fallbackPainter,
      error = fallbackPainter,
      modifier = sharedModifier,
    )
  } else {
    Box(
      modifier = sharedModifier.background(BiliColors.VideoBlack),
    )
  }
}

private tailrec fun Context.findActivity(): Activity? {
  return when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }
}

private fun formatCacheSize(bytes: Long): String {
  val safeBytes = bytes.coerceAtLeast(0L)
  val mb = safeBytes / (1024.0 * 1024.0)
  return if (mb >= 1.0) {
    String.format(Locale.US, "%.1f MB", mb)
  } else {
    String.format(Locale.US, "%.0f KB", safeBytes / 1024.0)
  }
}

@Composable
private fun HomeAppBackground(
  colors: HomeColorScheme,
  refinedVisualsEnabled: Boolean,
  cinematicVisualsEnabled: Boolean,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(
        Brush.verticalGradient(
          colors = listOf(colors.backgroundTop, colors.backgroundBottom),
        ),
      ),
  ) {
    if (cinematicVisualsEnabled) {
      val drift = BiliFocus.HomeBackgroundCinematicDrift
      Canvas(modifier = Modifier.fillMaxSize()) {
        val radius = maxOf(size.width, size.height)
        drawRect(
          brush = Brush.verticalGradient(
            colors = listOf(
              colors.backgroundTop,
              colors.backgroundBottom,
              colors.cardSurface.copy(alpha = BiliFocus.HomeBackgroundCinematicCardSurfaceAlpha),
            ),
          ),
        )
        drawRect(
          brush = Brush.radialGradient(
            colors = listOf(colors.ambientA.copy(alpha = BiliFocus.HomeBackgroundCinematicAmbientAAlpha), BiliColors.Transparent),
            center = Offset(
              x = size.width * (BiliFocus.HomeBackgroundCinematicAmbientAX + drift * BiliFocus.HomeBackgroundCinematicAmbientADriftX),
              y = size.height * (BiliFocus.HomeBackgroundCinematicAmbientAY + drift * BiliFocus.HomeBackgroundCinematicAmbientADriftY),
            ),
            radius = radius * BiliFocus.HomeBackgroundCinematicAmbientARadius,
          ),
        )
        drawRect(
          brush = Brush.radialGradient(
            colors = listOf(colors.ambientB.copy(alpha = BiliFocus.HomeBackgroundCinematicAmbientBAlpha), BiliColors.Transparent),
            center = Offset(
              x = size.width * (BiliFocus.HomeBackgroundCinematicAmbientBX - drift * BiliFocus.HomeBackgroundCinematicAmbientBDriftX),
              y = size.height * (BiliFocus.HomeBackgroundCinematicAmbientBY + drift * BiliFocus.HomeBackgroundCinematicAmbientBDriftY),
            ),
            radius = radius * BiliFocus.HomeBackgroundCinematicAmbientBRadius,
          ),
        )
        drawRect(
          brush = Brush.radialGradient(
            colors = listOf(colors.ambientA.copy(alpha = BiliFocus.HomeBackgroundCinematicAmbientCAlpha), BiliColors.Transparent),
            center = Offset(
              x = size.width * (BiliFocus.HomeBackgroundCinematicAmbientCX + drift * BiliFocus.HomeBackgroundCinematicAmbientCDriftX),
              y = size.height * (BiliFocus.HomeBackgroundCinematicAmbientCY - drift * BiliFocus.HomeBackgroundCinematicAmbientCDriftY),
            ),
            radius = radius * BiliFocus.HomeBackgroundCinematicAmbientCRadius,
          ),
        )
        val bokehColor = colors.textPrimary.copy(alpha = BiliFocus.HomeBackgroundCinematicBokehAlpha)
        BiliFocus.HomeBackgroundCinematicBokehDots.forEach { dot ->
          val center = Offset(
            x = size.width * dot.xFraction,
            y = size.height * dot.yFraction,
          )
          drawRect(
            brush = Brush.radialGradient(
              colors = listOf(bokehColor, BiliColors.Transparent),
              center = center + Offset(
                x = drift * BiliFocus.HomeBackgroundCinematicBokehDriftX,
                y = drift * BiliFocus.HomeBackgroundCinematicBokehDriftY,
              ),
              radius = dot.radius + drift * BiliFocus.HomeBackgroundCinematicBokehRadiusDrift,
            ),
          )
        }
      }
    } else if (refinedVisualsEnabled) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val radius = maxOf(size.width, size.height)
        drawRect(
          brush = Brush.radialGradient(
            colors = listOf(colors.ambientA, BiliColors.Transparent),
            center = Offset(
              x = size.width * BiliFocus.HomeBackgroundRefinedAmbientAX,
              y = size.height * BiliFocus.HomeBackgroundRefinedAmbientAY,
            ),
            radius = radius * BiliFocus.HomeBackgroundRefinedAmbientARadius,
          ),
        )
        drawRect(
          brush = Brush.radialGradient(
            colors = listOf(colors.ambientB, BiliColors.Transparent),
            center = Offset(
              x = size.width * BiliFocus.HomeBackgroundRefinedAmbientBX,
              y = size.height * BiliFocus.HomeBackgroundRefinedAmbientBY,
            ),
            radius = radius * BiliFocus.HomeBackgroundRefinedAmbientBRadius,
          ),
        )
      }
    }
  }
}

@Composable
private fun ComingSoonScreen(
  @StringRes titleRes: Int,
  @StringRes messageRes: Int,
) {
  Column(
    modifier = Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.Center,
  ) {
    Text(
      text = stringResource(titleRes),
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.ScreenTitle,
      fontWeight = FontWeight.Bold,
    )
    Text(
      text = stringResource(messageRes),
      color = BiliColors.TextSecondary,
      fontSize = BiliTypography.Body,
      modifier = Modifier.padding(top = BiliSpacing.Md),
    )
  }
}
