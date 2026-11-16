package com.kirin.bilitv.ui.history

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kirin.bilitv.R
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.ui.common.FeedStatusScreen
import com.kirin.bilitv.ui.feed.FavoritesFeedViewModel
import com.kirin.bilitv.ui.feed.HistoryFeedScreen
import com.kirin.bilitv.ui.feed.HistoryFeedViewModel
import com.kirin.bilitv.ui.feed.PagedFeedController
import com.kirin.bilitv.ui.feed.PopularFeedViewModel
import com.kirin.bilitv.ui.feed.UserFeedContent
import com.kirin.bilitv.ui.feed.UserFeedFocusState
import com.kirin.bilitv.ui.home.VideoCardMode
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.LocalHomeColors

/** vc149：历史板块的三个页签。 */
internal enum class HistoryBoardTab(@param:StringRes val labelRes: Int) {
  History(R.string.board_tab_history),
  Popular(R.string.board_tab_popular),
  Favorites(R.string.board_tab_favorites),
}

/**
 * vc149「历史 + 收藏」合并板块。
 *
 * 信息架构：侧栏仍是原来的「历史」一个槽（6 槽焦点秩序不变），点进来后是板块首页：
 * 顶部胶囊标签栏「历史 / 热门 / 收藏」，焦点落到哪个标签就切到哪个内容（与首页顶部栏同一套跟随手感），
 * 默认历史；三块内容分别沿用既有分页源（历史游标 / 首页热门分区 / 默认收藏夹），不新增无关依赖。
 *
 * 焦点秩序：焦点在标签栏时按「下」进入内容区首卡；内容区首行按「上」回到标签栏；
 * 内容区往左仍走 onMoveLeftToNav 唤出侧栏（与其它列表页一致）。
 */
@Composable
internal fun HistoryBoardScreen(
  historyViewModel: HistoryFeedViewModel,
  popularViewModel: PopularFeedViewModel,
  favoritesViewModel: FavoritesFeedViewModel,
  isLoggedIn: Boolean,
  historyFocusState: UserFeedFocusState,
  contentFocusRequester: FocusRequester,
  autoRefreshOnSwitch: Boolean,
  manualRefreshKey: Int,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
) {
  var selectedTabName by rememberSaveable { mutableStateOf(HistoryBoardTab.History.name) }
  val activeTab = HistoryBoardTab.entries.firstOrNull { tab -> tab.name == selectedTabName }
    ?: HistoryBoardTab.History
  val tabRequesters = remember { HistoryBoardTab.entries.map { FocusRequester() } }
  val popularFocusState = remember { UserFeedFocusState() }
  val favoritesFocusState = remember { UserFeedFocusState() }
  val activeIndex = activeTab.ordinal

  Column(modifier = Modifier.fillMaxSize()) {
    HistoryBoardTabRow(
      tabs = HistoryBoardTab.entries,
      selectedTab = activeTab,
      tabRequesters = tabRequesters,
      onTabFocused = { tab -> selectedTabName = tab.name },
      onEnterContent = {
        runCatching { contentFocusRequester.requestFocus() }.isSuccess
      },
    )
    Box(modifier = Modifier.fillMaxSize()) {
      when (activeTab) {
        HistoryBoardTab.History -> HistoryFeedScreen(
          viewModel = historyViewModel,
          isLoggedIn = isLoggedIn,
          focusState = historyFocusState,
          autoRefreshOnSwitch = autoRefreshOnSwitch,
          manualRefreshKey = manualRefreshKey,
          firstItemFocusRequester = contentFocusRequester,
          restoreFocusRequestKey = restoreFocusRequestKey,
          onRestoreFocusHandled = onRestoreFocusHandled,
          onMoveLeftToNav = onMoveLeftToNav,
          onVideoSelected = onVideoSelected,
          onMoveUpFromFirstRow = {
            runCatching { tabRequesters[activeIndex].requestFocus() }.isSuccess
          },
          topPadding = BiliSpacing.Md,
          topBleed = 0.dp,
        )
        HistoryBoardTab.Popular -> BoardFeedSection(
          viewModel = popularViewModel,
          focusState = popularFocusState,
          emptyMessageRes = R.string.board_popular_empty,
          failedMessageRes = R.string.board_popular_failed,
          manualRefreshKey = manualRefreshKey,
          firstItemFocusRequester = contentFocusRequester,
          onMoveLeftToNav = onMoveLeftToNav,
          onVideoSelected = onVideoSelected,
          onMoveUpToTabs = {
            runCatching { tabRequesters[activeIndex].requestFocus() }.isSuccess
          },
        )
        HistoryBoardTab.Favorites -> if (!isLoggedIn) {
          FeedStatusScreen(message = stringResource(R.string.board_favorites_signed_out))
        } else {
          BoardFeedSection(
            viewModel = favoritesViewModel,
            focusState = favoritesFocusState,
            emptyMessageRes = R.string.board_favorites_empty,
            failedMessageRes = R.string.board_favorites_failed,
            manualRefreshKey = manualRefreshKey,
            firstItemFocusRequester = contentFocusRequester,
            onMoveLeftToNav = onMoveLeftToNav,
            onVideoSelected = onVideoSelected,
            onMoveUpToTabs = {
              runCatching { tabRequesters[activeIndex].requestFocus() }.isSuccess
            },
          )
        }
      }
    }
  }
}

@Composable
private fun HistoryBoardTabRow(
  tabs: List<HistoryBoardTab>,
  selectedTab: HistoryBoardTab,
  tabRequesters: List<FocusRequester>,
  onTabFocused: (HistoryBoardTab) -> Unit,
  onEnterContent: () -> Boolean,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(
        start = BiliSpacing.Md,
        end = BiliSpacing.Md,
        top = BiliSizing.HomeVideoGridTopPadding,
      ),
    horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Sm),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    tabs.forEachIndexed { index, tab ->
      HistoryBoardTabItem(
        tab = tab,
        selected = tab == selectedTab,
        modifier = Modifier.focusRequester(tabRequesters[index]),
        onFocused = { onTabFocused(tab) },
        onDirectionDown = onEnterContent,
      )
    }
  }
}

@Composable
private fun HistoryBoardTabItem(
  tab: HistoryBoardTab,
  selected: Boolean,
  modifier: Modifier = Modifier,
  onFocused: () -> Unit,
  onDirectionDown: () -> Boolean,
) {
  var focused by remember { mutableStateOf(false) }
  val homeColors = LocalHomeColors.current
  val shape = RoundedCornerShape(BiliRadius.Pill)
  val interactionSource = remember { MutableInteractionSource() }
  val textColor = when {
    selected -> homeColors.accent
    focused -> homeColors.textPrimary
    else -> homeColors.textSecondary
  }
  val surfaceColor = if (focused) {
    homeColors.textPrimary.copy(alpha = BiliFocus.HomeSectionTabFocusedSurfaceAlpha)
  } else {
    BiliColors.Transparent
  }
  val borderColor = if (focused) homeColors.accent else BiliColors.Transparent

  Box(
    modifier = modifier
      .height(BiliSizing.HomeSectionTabHeight)
      .widthIn(min = BiliSizing.HomeSectionTabMinWidth)
      .clip(shape)
      .background(surfaceColor)
      .border(BiliFocus.RestingBorderWidth, borderColor, shape)
      .onFocusChanged { focusState ->
        focused = focusState.isFocused
        if (focusState.isFocused) {
          onFocused()
        }
      }
      .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
          onDirectionDown()
        } else {
          false
        }
      }
      .clickable(
        interactionSource = interactionSource,
        indication = null,
        onClick = onFocused,
      ),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = stringResource(tab.labelRes),
      color = textColor,
      fontSize = BiliTypography.HomeSectionTab,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      maxLines = 1,
    )
  }
}

/**
 * 热门 / 收藏 两页共用的列表壳：状态机与历史页一致（Loading/Empty/Failed/Success + 加载更多），
 * 只把分页动作注入进来，避免为两个页签重复写两套 UI。
 */
@Composable
private fun BoardFeedSection(
  viewModel: PagedFeedController,
  focusState: UserFeedFocusState,
  @StringRes emptyMessageRes: Int,
  @StringRes failedMessageRes: Int,
  manualRefreshKey: Int,
  firstItemFocusRequester: FocusRequester,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
  onMoveUpToTabs: () -> Boolean,
) {
  val viewState by viewModel.viewState.collectAsStateWithLifecycle()

  LaunchedEffect(viewModel) {
    viewModel.loadFirstPage(forceRefresh = false)
  }
  LaunchedEffect(viewModel, manualRefreshKey) {
    if (viewModel.refreshForManualKey(manualRefreshKey)) {
      focusState.clear()
    }
  }

  UserFeedContent(
    state = viewState.state,
    emptyMessage = stringResource(emptyMessageRes),
    failedMessage = { message -> stringResource(failedMessageRes, message) },
    cardMode = VideoCardMode.Standard,
    firstItemFocusRequester = firstItemFocusRequester,
    restoredFocusIndex = focusState.focusedVideoIndex,
    restoredFocusKey = focusState.focusedVideoKey,
    restoreFocusRequestKey = 0,
    onRestoreFocusHandled = {},
    onFocusedIndexChange = { index, video ->
      focusState.focusedVideoIndex = index
      focusState.focusedVideoKey = video.bvid
    },
    onRetry = {
      focusState.clear()
      viewModel.retry()
    },
    onLoadMore = viewModel::loadNextPage,
    onRefresh = {
      focusState.clear()
      viewModel.loadFirstPage(forceRefresh = true)
    },
    onMoveLeftToNav = onMoveLeftToNav,
    onVideoSelected = onVideoSelected,
    onMoveUpFromFirstRow = onMoveUpToTabs,
    topPadding = BiliSpacing.Md,
    topBleed = 0.dp,
  )
}
