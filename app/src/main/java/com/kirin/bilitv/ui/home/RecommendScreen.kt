package com.kirin.bilitv.ui.home

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kirin.bilitv.R
import com.kirin.bilitv.core.model.HomeSection
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.pgc.PgcRowType
import com.kirin.bilitv.core.pgc.isPgcModule
import com.kirin.bilitv.ui.common.FeedStatusScreen
import com.kirin.bilitv.ui.common.VideoGridSkeleton
import com.kirin.bilitv.ui.feed.HistoryFeedViewModel
import com.kirin.bilitv.ui.feed.UserFeedState
import com.kirin.bilitv.ui.live.LiveHomeScreen
import com.kirin.bilitv.ui.live.LiveHomeViewModel
import com.kirin.bilitv.ui.shell.PageBackInterceptor
import com.kirin.bilitv.ui.theme.V3Colors


/** 1.3.26：电视遥控器焦点移动采用即时滚动（无 spring 动画），只滚到刚好可见。 */
private val RecommendBringIntoViewSpec = object : BringIntoViewSpec {
  override val scrollAnimationSpec: AnimationSpec<Float> = snap()
  override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
    val childEnd = offset + size
    return when {
      offset < 0f && childEnd > containerSize -> 0f
      offset < 0f -> offset
      childEnd > containerSize -> childEnd - containerSize
      else -> 0f
    }
  }
}

@Stable
internal class RecommendFocusState {
  var focusedVideoIndex by mutableIntStateOf(0)
  var focusedVideoKey by mutableStateOf("")

  fun reset() {
    focusedVideoIndex = 0
    focusedVideoKey = ""
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RecommendScreen(
  viewModel: RecommendViewModel,
  focusState: RecommendFocusState,
  firstItemFocusRequester: FocusRequester,
  enabledHomeSections: Set<HomeSection>,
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
  historyViewModel: HistoryFeedViewModel? = null,
  isLoggedIn: Boolean = false,
) {
  val viewState by viewModel.viewState.collectAsStateWithLifecycle()
  val sections = viewState.sections
  val selectedSectionKey = viewState.selectedSectionKey.takeIf { key -> sections.any { section -> section.key == key } }
    ?: sections.first().key
  val activeSectionKey = viewState.activeSectionKey.takeIf { key -> sections.any { section -> section.key == key } }
    ?: selectedSectionKey
  val selectedSection = sections.firstOrNull { section -> section.key == selectedSectionKey } ?: sections.first()
  val activeSection = sections.firstOrNull { section -> section.key == activeSectionKey } ?: selectedSection
  val state = viewState.sectionStates[activeSection.key] ?: RecommendState.Loading
  // 内容量：推荐首屏 20 条自动补到 40 条，热门自动补到 60 条；到末尾后不重复请求。
  val autoLoadTarget = when (activeSection) {
    HomeSection.Popular -> 60
    HomeSection.Recommend -> 40
    else -> 0
  }
  LaunchedEffect(activeSection.key, state, autoLoadTarget) {
    if (autoLoadTarget > 0) {
      val success = state as? RecommendState.Success
      if (
        success != null &&
        success.videos.size < autoLoadTarget &&
        !success.loadingMore &&
        !success.endReached &&
        success.loadMoreError.isBlank()
      ) {
        viewModel.loadNextPage(activeSection)
      }
    }
  }
  val tabFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
  fun tabRequesterFor(section: HomeSection): FocusRequester =
    tabFocusRequesters.getOrPut(section.key) { FocusRequester() }

  var liveEnterDownTick by remember { mutableIntStateOf(0) }
  var pendingContentFocus by remember { mutableStateOf(false) }

  val pgcStates by pgcViewModel.states.collectAsStateWithLifecycle()
  val historyState by (historyViewModel?.viewState?.collectAsStateWithLifecycle()
    ?: remember { mutableStateOf(com.kirin.bilitv.ui.feed.UserFeedViewState()) })
  val historyVideos = (historyState.state as? UserFeedState.Success)?.videos.orEmpty()
  val historyLoading = historyState.state is UserFeedState.Loading

  LaunchedEffect(enabledHomeSections) {
    viewModel.setEnabledHomeSections(enabledHomeSections)
  }
  LaunchedEffect(viewModel, manualRefreshKey) {
    if (viewModel.refreshForManualKey(manualRefreshKey)) {
      focusState.reset()
    }
  }
  // 首页继续观看 + 为你推荐混合片单：进入推荐页时静默预取历史与 PGC 分类。
  LaunchedEffect(historyViewModel, isLoggedIn) {
    if (isLoggedIn && historyViewModel != null) {
      historyViewModel.loadFirstPage(forceRefresh = true)
    }
  }
  LaunchedEffect(activeSection, pgcViewModel) {
    if (activeSection == HomeSection.Recommend) {
      pgcViewModel.ensureLoaded(HomeSection.Movie)
      pgcViewModel.ensureLoaded(HomeSection.Anime)
    }
  }
  LaunchedEffect(activeSection.key, state, pendingContentFocus) {
    if (pendingContentFocus && state is RecommendState.Success) {
      pendingContentFocus = false
      runCatching { firstItemFocusRequester.requestFocus() }
    }
  }
  LaunchedEffect(requestInitialFocus, state, activeSection) {
    if (requestInitialFocus && state is RecommendState.Success) {
      runCatching { firstItemFocusRequester.requestFocus() }
      onInitialFocusRequested()
    }
  }

  val continueVideo = remember(historyVideos) {
    historyVideos.firstOrNull { video ->
      video.progress > 0 && (video.duration <= 0 || video.progress < video.duration - 1)
    } ?: historyVideos.firstOrNull { video -> video.progress >= 0 }
      ?: historyVideos.firstOrNull()
  }

  val mixedPgc = remember(pgcStates) { buildMixedPgcItems(pgcStates, pgcViewModel, onVideoSelected) }

  fun resetFocusAndSelectSection(section: HomeSection, forceRefresh: Boolean) {
    pendingContentFocus = false
    focusState.reset()
    viewModel.selectSection(section = section, forceRefresh = forceRefresh)
  }

  Column(modifier = Modifier.fillMaxSize()) {
    RecommendHeader(
      sections = sections,
      selectedSection = selectedSection,
      tabFocusRequester = ::tabRequesterFor,
      onMoveLeftToNav = onMoveLeftToNav,
      onDirectionDown = {
        if (activeSection.isLive) {
          val moved = runCatching { firstItemFocusRequester.requestFocus() }.isSuccess
          if (moved) {
            liveEnterDownTick += 1
            true
          } else {
            false
          }
        } else if (activeSection.isPgcModule) {
          runCatching { firstItemFocusRequester.requestFocus() }.isSuccess
        } else {
          when (state) {
            is RecommendState.Success -> {
              pendingContentFocus = false
              runCatching { firstItemFocusRequester.requestFocus() }.isSuccess
            }
            else -> {
              pendingContentFocus = true
              true
            }
          }
        }
      },
      onSectionSelected = { section ->
        resetFocusAndSelectSection(section = section, forceRefresh = true)
      },
    )
    Spacer(Modifier.height(4.dp))
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f),
    ) {
      val moveUpToHeader: () -> Boolean = {
        runCatching { tabRequesterFor(selectedSection).requestFocus() }.isSuccess
      }
      CompositionLocalProvider(LocalBringIntoViewSpec provides RecommendBringIntoViewSpec) {
      when {
        activeSection.isLive -> LiveHomeScreen(
          viewModel = liveViewModel,
          firstItemFocusRequester = firstItemFocusRequester,
          onMoveLeftToNav = onMoveLeftToNav,
          onRoomSelected = onLiveRoomSelected,
          onBackToHeader = { runCatching { tabRequesterFor(selectedSection).requestFocus() } },
          enterDownTick = liveEnterDownTick,
          onEnterDownHandled = { liveEnterDownTick = 0 },
          backInterceptor = backInterceptor,
        )
        activeSection.isPgcModule -> V3PgcSectionScreen(
          section = activeSection,
          viewModel = pgcViewModel,
          contentFocusRequester = firstItemFocusRequester,
          requestInitialFocus = requestInitialFocus,
          onInitialFocusRequested = onInitialFocusRequested,
          onMoveLeftToNav = onMoveLeftToNav,
          onFocusUp = moveUpToHeader,
          onVideoSelected = onVideoSelected,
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
            if (activeSection == HomeSection.Popular) {
              V3HotContent(
                videos = currentState.videos,
                firstItemFocusRequester = firstItemFocusRequester,
                onMoveLeftToNav = onMoveLeftToNav,
                onFocusUp = moveUpToHeader,
                onPlayVideo = onVideoSelected,
                onRefresh = { viewModel.refreshActiveSection() },
              )
            } else {
              V3RecommendContent(
                videos = currentState.videos,
                mixedPgc = mixedPgc,
                historyVideo = continueVideo,
                historyLoading = historyLoading,
                isLoggedIn = isLoggedIn,
                firstItemFocusRequester = firstItemFocusRequester,
                onMoveLeftToNav = onMoveLeftToNav,
                onFocusUp = moveUpToHeader,
                onPlayVideo = onVideoSelected,
                onContinueVideo = onVideoSelected,
                onRefresh = { viewModel.refreshActiveSection() },
              )
            }
          }
        }
      }
      }
    }
  }
}

/** 从已加载的动漫/影视 PGC 行里各取代表，组成首页「为你推荐」混合片单。 */
private fun buildMixedPgcItems(
  states: Map<String, PgcSectionUiState>,
  viewModel: PgcHomeViewModel,
  onVideoSelected: (VideoSummary) -> Unit,
): List<V3MixedPgcItem> {
  val sectionPlans = listOf(
    HomeSection.Movie to listOf(PgcRowType.Movie, PgcRowType.Documentary, PgcRowType.Tv, PgcRowType.Variety),
    HomeSection.Anime to listOf(PgcRowType.Anime, PgcRowType.Guochuang, PgcRowType.Manju, PgcRowType.ShortPlay),
  )
  val result = mutableListOf<V3MixedPgcItem>()
  val seen = mutableSetOf<String>()
  // 先每类取一部（电影/纪录片/番剧/国创），保证首页不是清一色动画。
  for ((section, rows) in sectionPlans) {
    val rowStates = states[section.key]?.rowStates ?: continue
    for (row in rows) {
      val items = (rowStates[row] as? PgcRowState.Ready)?.items.orEmpty()
      val item = items.firstOrNull { candidate -> seen.add(candidate.key) } ?: continue
      result += V3MixedPgcItem(
        category = row.v3CategoryLabel(),
        title = item.title,
        cover = item.cover,
        badge = item.badge,
        meta = item.meta,
        key = "${section.key}-${item.key}",
        onOpen = {
          viewModel.openItem(section, item) { video -> onVideoSelected(video) }
        },
      )
    }
  }
  return result.take(4)
}

private fun PgcRowType.v3CategoryLabel(): String = when (this) {
  PgcRowType.Anime -> "番剧"
  PgcRowType.Guochuang -> "国创"
  PgcRowType.Manju -> "漫剧"
  PgcRowType.ShortPlay -> "短剧"
  PgcRowType.Movie -> "电影"
  PgcRowType.Tv -> "电视剧"
  PgcRowType.Documentary -> "纪录片"
  PgcRowType.Variety -> "综艺"
}

@Composable
private fun RecommendHeader(
  sections: List<HomeSection>,
  selectedSection: HomeSection,
  tabFocusRequester: (HomeSection) -> FocusRequester,
  onMoveLeftToNav: () -> Boolean,
  onDirectionDown: () -> Boolean,
  onSectionSelected: (HomeSection) -> Unit,
) {
  var focusedTabIndex by remember(sections) {
    mutableIntStateOf(sections.indexOf(selectedSection).coerceAtLeast(0))
  }
  fun focusTabAt(index: Int): Boolean {
    val target = sections.getOrNull(index) ?: return false
    focusedTabIndex = index
    runCatching { tabFocusRequester(target).requestFocus() }
    return true
  }
  BoxWithConstraints(
    modifier = Modifier
      .fillMaxWidth()
      .height(34.dp)
      .onPreviewKeyEvent { event ->
        when {
          event.type != KeyEventType.KeyDown -> false
          event.key == Key.DirectionUp -> true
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
    contentAlignment = Alignment.CenterStart,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        sections.forEachIndexed { index, section ->
          V3HomeTab(
            section = section,
            selected = section == selectedSection,
            modifier = Modifier.focusRequester(tabFocusRequester(section)),
            onClick = { onSectionSelected(section) },
            onFocused = {
              focusedTabIndex = index
            },
          )
        }
      }
    }
  }
}

@Composable
private fun V3HomeTab(
  section: HomeSection,
  selected: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
  onFocused: () -> Unit,
) {
  var focused by remember { mutableStateOf(false) }
  val shape = RoundedCornerShape(9.dp)
  val interactionSource = remember { MutableInteractionSource() }
  val bg = when {
    focused && selected -> Color(0x40FB7299)
    focused -> Color(0x1FFFFFFF)
    selected -> Color(0x26FB7299)
    else -> Color.Transparent
  }
  val borderColor = when {
    focused -> V3Colors.Pink
    selected -> Color(0x99FB7299)
    else -> Color.Transparent
  }
  Box(
    modifier = modifier
      .height(27.dp)
      .widthIn(min = 44.dp)
      .background(bg, shape)
      .border(if (focused) 1.4.dp else 1.dp, borderColor, shape)
      .onFocusChanged { focusState ->
        focused = focusState.isFocused
        if (focusState.isFocused) onFocused()
      }
      .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyUp && event.key.isConfirmKey()) {
          onClick()
          true
        } else {
          false
        }
      }
      .clickable(
        interactionSource = interactionSource,
        indication = null,
        onClick = onClick,
      )
      .padding(horizontal = 11.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = stringResource(section.v3TitleRes()),
      color = when {
        selected -> V3Colors.Pink
        focused -> V3Colors.TextPrimary
        else -> Color(0xFFC9BDC8)
      },
      fontSize = 12.5.sp,
      lineHeight = 14.sp,
      fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
      textAlign = TextAlign.Center,
      maxLines = 1,
          )
  }
}

private fun Key.isConfirmKey(): Boolean {
  return this == Key.Enter || this == Key.NumPadEnter || this == Key.DirectionCenter
}

private fun HomeSection.v3TitleRes(): Int = when (this) {
  HomeSection.Recommend -> R.string.home_section_recommend
  HomeSection.Popular -> R.string.home_section_popular
  HomeSection.Anime -> R.string.home_section_anime
  HomeSection.Movie -> R.string.home_section_movie
  HomeSection.Live -> R.string.home_section_live
}
