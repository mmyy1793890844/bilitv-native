package com.kirin.bilitv.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kirin.bilitv.R
import com.kirin.bilitv.core.model.HomeSection
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.pgc.isPgcModule
import com.kirin.bilitv.ui.common.FeedStatusScreen
import com.kirin.bilitv.ui.common.VideoGridSkeleton
import com.kirin.bilitv.ui.live.LiveHomeScreen
import com.kirin.bilitv.ui.shell.PageBackInterceptor
import com.kirin.bilitv.ui.live.LiveHomeViewModel
import com.kirin.bilitv.ui.glass.biliLiquidGlassSurface
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliMotion
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.LocalHomeColors

@Stable
internal class RecommendFocusState {
  var focusedVideoIndex by mutableIntStateOf(0)
  var focusedVideoKey by mutableStateOf("")

  fun reset() {
    focusedVideoIndex = 0
    focusedVideoKey = ""
  }
}

@Composable
internal fun RecommendScreen(
  viewModel: RecommendViewModel,
  focusState: RecommendFocusState,
  firstItemFocusRequester: FocusRequester,
  enabledHomeSections: Set<HomeSection>,
  autoConfirmOnFocus: Boolean,
  autoRefreshOnSwitch: Boolean,
  manualRefreshKey: Int,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  requestInitialFocus: Boolean,
  onInitialFocusRequested: () -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
  liveViewModel: LiveHomeViewModel,
  pgcViewModel: PgcHomeViewModel,
  onLiveRoomSelected: (Long) -> Unit,
  backInterceptor: PageBackInterceptor? = null,
) {
  val viewState by viewModel.viewState.collectAsStateWithLifecycle()
  val sections = viewState.sections
  val selectedSectionKey = viewState.selectedSectionKey.takeIf { key -> sections.any { section -> section.key == key } }
    ?: sections.first().key
  val activeSectionKey = viewState.activeSectionKey.takeIf { key -> sections.any { section -> section.key == key } }
    ?: selectedSectionKey
  val selectedSection = sections.firstOrNull { section -> section.key == selectedSectionKey } ?: sections.first()
  val activeSection = sections.firstOrNull { section -> section.key == activeSectionKey } ?: selectedSection
  val selectedSectionFocusRequester = remember { FocusRequester() }
  val state = viewState.sectionStates[activeSection.key] ?: RecommendState.Loading
  // vc144：顶部栏按「下」那一下会被顶部栏自己消费掉（只把焦点送进内容区），
  // 直播页是单容器焦点模型、没有可遍历的网格，所以这里额外记一个 tick 让页面自己往下切一块。
  var liveEnterDownTick by remember { mutableIntStateOf(0) }

  fun resetFocusAndSelectSection(section: HomeSection, forceRefresh: Boolean) {
    focusState.reset()
    viewModel.selectSection(section = section, forceRefresh = forceRefresh)
  }

  LaunchedEffect(enabledHomeSections) {
    viewModel.setEnabledHomeSections(enabledHomeSections)
  }

  LaunchedEffect(viewModel, manualRefreshKey) {
    if (viewModel.refreshForManualKey(manualRefreshKey)) {
      focusState.reset()
    }
  }

  Column(
    modifier = Modifier.fillMaxSize(),
  ) {
    RecommendHeader(
      sections = sections,
      selectedSection = selectedSection,
      autoConfirmOnFocus = autoConfirmOnFocus,
      shouldAutoRefreshOnFocus = autoRefreshOnSwitch,
      isSectionLoaded = { section -> section.key in viewState.loadedSectionKeys },
      selectedSectionFocusRequester = selectedSectionFocusRequester,
      onMoveLeftToNav = onMoveLeftToNav,
      onDirectionDown = {
        val focused = runCatching { firstItemFocusRequester.requestFocus() }.isSuccess
        if (activeSection.isLive) {
          liveEnterDownTick += 1
          true
        } else {
          focused
        }
      },
      onSectionSelected = { section ->
        resetFocusAndSelectSection(section = section, forceRefresh = true)
      },
      onSectionFocused = { section ->
        // vc146 Bug1：顶部栏统一「移动即跟随」——左右焦点一旦落到某个分区，
        // 选中态与内容都跟着走；是否真正发请求只由「是否加载过」决定，
        // 不再分左右两条路径（旧逻辑只在未加载/开了自动确认时才跟随，左移因此失联）。
        viewModel.previewSection(section)
        val sectionLoaded = section.key in viewState.loadedSectionKeys
        val liveActiveKey = viewModel.viewState.value.activeSectionKey
        if (section.key != liveActiveKey) {
          // 只有真的换分区才清空网格焦点，焦点在同一标签内停留/回到当前标签时不动内容区焦点。
          focusState.reset()
        }
        viewModel.selectSection(
          section = section,
          forceRefresh = autoRefreshOnSwitch && sectionLoaded,
        )
      },
    )
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(top = BiliSpacing.Xs),
    ) {
      when {
        activeSection.isLive -> LiveHomeScreen(
          viewModel = liveViewModel,
          firstItemFocusRequester = firstItemFocusRequester,
          onMoveLeftToNav = onMoveLeftToNav,
          onRoomSelected = onLiveRoomSelected,
          onBackToHeader = {
            runCatching { selectedSectionFocusRequester.requestFocus() }
          },
          enterDownTick = liveEnterDownTick,
          onEnterDownHandled = { liveEnterDownTick = 0 },
          backInterceptor = backInterceptor,
        )
        // vc146：动漫 / 影视改为 PGC 横滑海报模块，原 newlist UGC 网格不再走这两个分区。
        activeSection.isPgcModule -> PgcSectionScreen(
          section = activeSection,
          viewModel = pgcViewModel,
          contentFocusRequester = firstItemFocusRequester,
          restoreFocusRequestKey = restoreFocusRequestKey,
          onRestoreFocusHandled = onRestoreFocusHandled,
          requestInitialFocus = requestInitialFocus,
          onInitialFocusRequested = onInitialFocusRequested,
          onMoveLeftToNav = onMoveLeftToNav,
          onBackToHeader = {
            runCatching { selectedSectionFocusRequester.requestFocus() }.isSuccess
          },
          onVideoSelected = onVideoSelected,
          backInterceptor = backInterceptor,
        )
        else -> when (val currentState = state) {
        RecommendState.Loading -> VideoGridSkeleton()
        RecommendState.Empty -> FeedStatusScreen(message = stringResource(R.string.recommend_empty))
        is RecommendState.Failed -> FeedStatusScreen(
          message = stringResource(R.string.recommend_failed_with_message, currentState.message),
          actionLabel = stringResource(R.string.action_retry),
          onAction = {
            resetFocusAndSelectSection(section = activeSection, forceRefresh = true)
          },
        )
        is RecommendState.Success -> {
          val restoredFocusIndex = currentState.videos.resolveFocusIndex(
            focusKey = focusState.focusedVideoKey,
            fallbackIndex = focusState.focusedVideoIndex,
          )
          RecommendGrid(
            videos = currentState.videos,
            firstItemFocusRequester = firstItemFocusRequester,
            selectedSectionFocusRequester = selectedSectionFocusRequester,
            restoredFocusIndex = restoredFocusIndex,
            restoreFocusRequestKey = restoreFocusRequestKey,
            onRestoreFocusHandled = onRestoreFocusHandled,
            requestInitialFocus = requestInitialFocus,
            onInitialFocusRequested = onInitialFocusRequested,
            onFocusedIndexChange = { index, video ->
              focusState.focusedVideoIndex = index
              focusState.focusedVideoKey = video.focusRestoreKey()
            },
            onLoadMore = {
              viewModel.loadNextPage(activeSection)
            },
            onRefresh = {
              focusState.reset()
              viewModel.refreshActiveSection()
            },
            onMoveLeftToNav = onMoveLeftToNav,
            onVideoSelected = onVideoSelected,
          )
        }
        }
      }
    }
  }
}

@Composable
private fun RecommendHeader(
  sections: List<HomeSection>,
  selectedSection: HomeSection,
  autoConfirmOnFocus: Boolean,
  shouldAutoRefreshOnFocus: Boolean,
  isSectionLoaded: (HomeSection) -> Boolean,
  selectedSectionFocusRequester: FocusRequester,
  onMoveLeftToNav: () -> Boolean,
  onDirectionDown: () -> Boolean,
  onSectionSelected: (HomeSection) -> Unit,
  onSectionFocused: (HomeSection) -> Unit,
) {
  val homeColors = LocalHomeColors.current
  val performancePolicy = LocalBiliPerformancePolicy.current
  val capsuleShape = RoundedCornerShape(BiliRadius.Pill)
  val liquidGlassEnabled = performancePolicy.cinematicVisualEffectsEnabled && performancePolicy.liquidGlassCardsEnabled
  // vc146 Bug1：顶部栏改成索引驱动的左右移动，左右两条路径共用同一套逻辑。
  // 旧实现依赖 Compose 的几何 focus search + 每个 Tab 上的两个焦点节点（focusable + clickable），
  // 左移会落回同一个 Tab 的内层节点、onFocusChanged 不触发，于是只有右移会跟随。
  var focusedTabIndex by remember(sections) {
    mutableIntStateOf(sections.indexOf(selectedSection).coerceAtLeast(0))
  }
  val tabFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
  fun requesterFor(section: HomeSection): FocusRequester =
    tabFocusRequesters.getOrPut(section.key) { FocusRequester() }

  fun focusTabAt(index: Int): Boolean {
    val target = sections.getOrNull(index) ?: return false
    focusedTabIndex = index
    val requested = runCatching { requesterFor(target).requestFocus() }.isSuccess
    // 焦点请求失败时仍要让选中态跟随，避免再次出现「按了键但没反应」。
    if (!requested) onSectionFocused(target)
    return true
  }

  BoxWithConstraints(
    modifier = Modifier
      .fillMaxWidth()
      .height(BiliSizing.HomeSectionCapsuleHeight)
      // vc143：直播页是单容器接管的焦点模型（不是可遍历的网格），
      // 从顶部栏按「下」必须显式把焦点送进内容区，否则 D-pad 会停在顶部栏。
      .onPreviewKeyEvent { event ->
        when {
          event.type != KeyEventType.KeyDown -> false
          event.key == Key.DirectionDown -> onDirectionDown()
          event.key == Key.DirectionLeft -> {
            if (focusedTabIndex <= 0) onMoveLeftToNav() else focusTabAt(focusedTabIndex - 1)
          }
          event.key == Key.DirectionRight -> {
            if (focusedTabIndex >= sections.lastIndex) true else focusTabAt(focusedTabIndex + 1)
          }
          else -> false
        }
      },
    contentAlignment = Alignment.Center,
  ) {
    val capsuleMaxWidth = maxWidth
    val capsuleMinWidth = capsuleMaxWidth * homeSectionCapsuleMinWidthFraction(sections.size)
    val capsuleArrangement = if (sections.size <= HomeSectionCapsuleSpreadMaxCount) {
      Arrangement.SpaceEvenly
    } else {
      Arrangement.spacedBy(BiliSizing.HomeSectionCapsuleItemSpacing)
    }
    Row(
      modifier = Modifier
        .align(Alignment.Center)
        .offset(y = -BiliSizing.HomeSectionCapsuleTopOffset)
        .widthIn(min = capsuleMinWidth, max = capsuleMaxWidth)
        .clip(capsuleShape)
        .biliLiquidGlassSurface(
          enabled = liquidGlassEnabled,
          shape = capsuleShape,
          surfaceColor = homeColors.glassSurface.copy(alpha = BiliFocus.HomeSectionCapsuleSurfaceAlpha),
          borderColor = homeColors.textPrimary.copy(alpha = BiliFocus.HomeSectionCapsuleBorderAlpha),
          borderWidth = BiliFocus.RestingBorderWidth,
        )
        .padding(
          horizontal = BiliSizing.HomeSectionCapsuleHorizontalPadding,
          vertical = BiliSizing.HomeSectionCapsuleVerticalPadding,
        ),
      horizontalArrangement = capsuleArrangement,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      sections.forEachIndexed { index, section ->
        HomeSectionTab(
          section = section,
          selected = section == selectedSection,
          modifier = Modifier
            .focusRequester(requesterFor(section))
            .then(
              if (section == selectedSection) {
                Modifier.focusRequester(selectedSectionFocusRequester)
              } else {
                Modifier
              }
            ),
          onClick = {
            onSectionSelected(section)
          },
          onFocused = {
            focusedTabIndex = index
            onSectionFocused(section)
          },
        )
      }
    }
  }
}

@Composable
private fun HomeSectionTab(
  section: HomeSection,
  selected: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
  onFocused: () -> Unit,
) {
  var focused by remember { mutableStateOf(false) }
  val performancePolicy = LocalBiliPerformancePolicy.current
  val homeColors = LocalHomeColors.current
  val shape = RoundedCornerShape(BiliRadius.Pill)
  val targetBorderColor = if (focused) homeColors.accent else BiliColors.Transparent
  val targetTextColor = when {
    selected -> homeColors.accent
    focused -> homeColors.textPrimary
    else -> homeColors.textSecondary
  }
  val borderWidth = if (performancePolicy.motionEnabled) {
    animateDpAsState(
      targetValue = if (focused) BiliFocus.BorderWidth else BiliFocus.RestingBorderWidth,
      animationSpec = androidx.compose.animation.core.tween(BiliMotion.FocusMs, easing = BiliMotion.FocusEasing),
      label = "homeSectionBorderWidth",
    ).value
  } else {
    if (focused) BiliFocus.BorderWidth else BiliFocus.RestingBorderWidth
  }
  val borderColor = if (performancePolicy.motionEnabled) {
    animateColorAsState(
      targetValue = targetBorderColor,
      animationSpec = androidx.compose.animation.core.tween(BiliMotion.FocusMs, easing = BiliMotion.FocusEasing),
      label = "homeSectionBorder",
    ).value
  } else {
    targetBorderColor
  }
  val textColor = if (performancePolicy.motionEnabled) {
    animateColorAsState(
      targetValue = targetTextColor,
      animationSpec = androidx.compose.animation.core.tween(BiliMotion.FocusMs, easing = BiliMotion.FocusEasing),
      label = "homeSectionText",
    ).value
  } else {
    targetTextColor
  }
  val interactionSource = remember { MutableInteractionSource() }

  Box(
    modifier = modifier
      .height(BiliSizing.HomeSectionTabHeight)
      .widthIn(min = BiliSizing.HomeSectionTabCompactMinWidth)
      .clip(shape)
      .background(
        if (focused) {
          homeColors.textPrimary.copy(alpha = BiliFocus.HomeSectionTabFocusedSurfaceAlpha)
        } else {
          BiliColors.Transparent
        },
      )
      .border(BorderStroke(borderWidth, borderColor), shape)
      .onFocusChanged { focusState ->
        focused = focusState.isFocused
        // vc146 Bug1：焦点落在分区标签就跟随（不再用 autoConfirm 门槛区分左右）；
        // 是否改变内容由上层按「当前活动分区」判断，同一标签重复聚焦是幂等的。
        if (focusState.isFocused) {
          onFocused()
        }
      }
      .onPreviewKeyEvent { event ->
        when {
          event.type == KeyEventType.KeyUp && event.key.isConfirmKey() -> {
            onClick()
            true
          }
          else -> false
        }
      }
      // vc146 Bug1：去掉重复的 focusable 节点，标签只保留 clickable 内部这一个焦点目标，
      // 让 onFocusChanged 能稳定拿到「这一项被聚焦」，左右移动不再落到隐形内层节点。
      .clickable(
        interactionSource = interactionSource,
        indication = null,
        onClick = onClick,
      )
      .padding(horizontal = BiliSpacing.Sm),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = stringResource(section.titleRes()),
      color = textColor,
      fontSize = BiliTypography.HomeSectionTab,
      lineHeight = BiliTypography.HomeSectionTabLineHeight,
      fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
      textAlign = TextAlign.Center,
      maxLines = 1,
      style = TextStyle(
        platformStyle = PlatformTextStyle(includeFontPadding = false),
      ),
    )
  }
}

@Composable
private fun RecommendGrid(
  videos: List<VideoSummary>,
  firstItemFocusRequester: FocusRequester,
  selectedSectionFocusRequester: FocusRequester,
  restoredFocusIndex: Int,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  requestInitialFocus: Boolean,
  onInitialFocusRequested: () -> Unit,
  onFocusedIndexChange: (Int, VideoSummary) -> Unit,
  onLoadMore: () -> Unit,
  onRefresh: () -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
) {
  HomeVideoGridLite(
    videos = videos,
    firstItemFocusRequester = firstItemFocusRequester,
    restoredFocusIndex = restoredFocusIndex,
    restoreFocusRequestKey = restoreFocusRequestKey,
    onRestoreFocusHandled = onRestoreFocusHandled,
    requestInitialFocus = requestInitialFocus,
    onInitialFocusRequested = onInitialFocusRequested,
    onFocusedIndexChange = onFocusedIndexChange,
    onLoadMore = onLoadMore,
    onRefresh = onRefresh,
    onMoveLeftToNav = onMoveLeftToNav,
    onMoveUpFromFirstRow = {
      runCatching {
        selectedSectionFocusRequester.requestFocus()
      }.isSuccess
    },
    topPadding = BiliSizing.HomeVideoGridTopPadding + BiliSizing.HomeVideoGridTopBleed,
    topBleed = BiliSizing.HomeVideoGridTopBleed,
    onVideoSelected = onVideoSelected,
  )
}

private const val HomeSectionCapsuleSpreadMaxCount = 6

private fun homeSectionCapsuleMinWidthFraction(sectionCount: Int): Float = when (sectionCount) {
  0, 1 -> 0.24f
  2 -> 0.34f
  3 -> 0.44f
  4 -> 0.54f
  5 -> 0.60f
  6 -> 0.66f
  else -> 0f
}

private fun Key.isConfirmKey(): Boolean {
  return this == Key.Enter || this == Key.NumPadEnter || this == Key.DirectionCenter
}

private fun List<VideoSummary>.resolveFocusIndex(focusKey: String, fallbackIndex: Int): Int {
  val keyIndex = focusKey
    .takeIf { key -> key.isNotBlank() }
    ?.let { key -> indexOfFirst { video -> video.focusRestoreKey() == key } }
    ?.takeIf { index -> index >= 0 }
  return keyIndex ?: fallbackIndex.coerceIn(0, lastIndex)
}

private fun VideoSummary.focusRestoreKey(): String {
  return bvid.ifBlank {
    when {
      cid > 0L -> "cid-$cid"
      historyPage > 0 -> "p-$historyPage"
      else -> ""
    }
  }
}
