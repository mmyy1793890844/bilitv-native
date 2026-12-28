package com.kirin.bilitv.ui.feed

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kirin.bilitv.R
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.ui.common.FeedStatusScreen
import com.kirin.bilitv.ui.common.VideoGridSkeleton
import com.kirin.bilitv.ui.home.HomeVideoGridLite
import com.kirin.bilitv.ui.home.VideoCardMode
import com.kirin.bilitv.ui.theme.BiliSizing

@Stable
internal class UserFeedFocusState {
  var focusedVideoIndex by mutableIntStateOf(0)
  var focusedVideoKey by mutableStateOf("")

  fun clear() {
    focusedVideoIndex = 0
    focusedVideoKey = ""
  }
}

@Composable
internal fun DynamicFeedScreen(
  viewModel: DynamicFeedViewModel,
  isLoggedIn: Boolean,
  focusState: UserFeedFocusState,
  autoRefreshOnSwitch: Boolean,
  manualRefreshKey: Int,
  firstItemFocusRequester: FocusRequester,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
) {
  if (!isLoggedIn) {
    FeedStatusScreen(message = stringResource(R.string.dynamic_signed_out))
    return
  }

  val viewState by viewModel.viewState.collectAsStateWithLifecycle()

  LaunchedEffect(viewModel, autoRefreshOnSwitch) {
    val returningFromPlayback = restoreFocusRequestKey > 0
    if (autoRefreshOnSwitch && !returningFromPlayback) {
      focusState.clear()
    }
    viewModel.loadFirstPage(forceRefresh = autoRefreshOnSwitch && !returningFromPlayback)
  }

  LaunchedEffect(viewModel, manualRefreshKey) {
    if (viewModel.refreshForManualKey(manualRefreshKey)) {
      focusState.clear()
    }
  }

  UserFeedContent(
    state = viewState.state,
    emptyMessage = stringResource(R.string.dynamic_empty),
    failedMessage = { message -> stringResource(R.string.dynamic_failed_with_message, message) },
    cardMode = VideoCardMode.Dynamic,
    firstItemFocusRequester = firstItemFocusRequester,
    restoredFocusIndex = focusState.focusedVideoIndex,
    restoredFocusKey = focusState.focusedVideoKey,
    restoreFocusRequestKey = restoreFocusRequestKey,
    onRestoreFocusHandled = onRestoreFocusHandled,
    onFocusedIndexChange = { index, video ->
      focusState.focusedVideoIndex = index
      focusState.focusedVideoKey = video.focusRestoreKey()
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
  )
}

@Composable
internal fun HistoryFeedScreen(
  viewModel: HistoryFeedViewModel,
  isLoggedIn: Boolean,
  focusState: UserFeedFocusState,
  autoRefreshOnSwitch: Boolean,
  manualRefreshKey: Int,
  firstItemFocusRequester: FocusRequester,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
  // vc149：历史页并入「历史/热门/收藏」板块后，顶部被页内标签栏占住，
  // 网格顶距与「首行按上返回标签栏」交给板块层注入；单独使用时保持原有默认值。
  onMoveUpFromFirstRow: () -> Boolean = { true },
  topPadding: Dp = BiliSizing.HomeVideoGridTopPadding + BiliSizing.HomeVideoGridTopBleed,
  topBleed: Dp = BiliSizing.HomeVideoGridTopBleed,
) {
  if (!isLoggedIn) {
    FeedStatusScreen(message = stringResource(R.string.history_signed_out))
    return
  }

  val viewState by viewModel.viewState.collectAsStateWithLifecycle()

  // 历史列表以云端为准：切进来、从播放页返回都要重新拉第一页，
  // 不再受「切换页面自动刷新」开关影响（那个开关默认关，正是「有时同步有时不同步」的根因）。
  var lastSyncedRestoreKey by remember { mutableIntStateOf(Int.MIN_VALUE) }
  LaunchedEffect(viewModel, autoRefreshOnSwitch, restoreFocusRequestKey) {
    if (lastSyncedRestoreKey == restoreFocusRequestKey) {
      return@LaunchedEffect
    }
    lastSyncedRestoreKey = restoreFocusRequestKey
    val returningFromPlayback = restoreFocusRequestKey > 0
    if (autoRefreshOnSwitch && !returningFromPlayback) {
      focusState.clear()
    }
    viewModel.loadFirstPage(forceRefresh = true)
  }

  LaunchedEffect(viewModel, manualRefreshKey) {
    if (viewModel.refreshForManualKey(manualRefreshKey)) {
      focusState.clear()
    }
  }

  UserFeedContent(
    state = viewState.state,
    emptyMessage = stringResource(R.string.history_empty),
    failedMessage = { message -> stringResource(R.string.history_failed_with_message, message) },
    cardMode = VideoCardMode.History,
    firstItemFocusRequester = firstItemFocusRequester,
    restoredFocusIndex = focusState.focusedVideoIndex,
    restoredFocusKey = focusState.focusedVideoKey,
    restoreFocusRequestKey = restoreFocusRequestKey,
    onRestoreFocusHandled = onRestoreFocusHandled,
    onFocusedIndexChange = { index, video ->
      focusState.focusedVideoIndex = index
      focusState.focusedVideoKey = video.focusRestoreKey()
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
    onMoveUpFromFirstRow = onMoveUpFromFirstRow,
    topPadding = topPadding,
    topBleed = topBleed,
  )
}

@Composable
internal fun UserFeedContent(
  state: UserFeedState,
  emptyMessage: String,
  failedMessage: @Composable (String) -> String,
  cardMode: VideoCardMode,
  firstItemFocusRequester: FocusRequester,
  restoredFocusIndex: Int,
  restoredFocusKey: String,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  onFocusedIndexChange: (Int, VideoSummary) -> Unit,
  onRetry: () -> Unit,
  onLoadMore: () -> Unit,
  onRefresh: () -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
  onMoveUpFromFirstRow: () -> Boolean = { true },
  topPadding: Dp = BiliSizing.HomeVideoGridTopPadding + BiliSizing.HomeVideoGridTopBleed,
  topBleed: Dp = BiliSizing.HomeVideoGridTopBleed,
) {
  when (state) {
    UserFeedState.Loading -> VideoGridSkeleton()
    UserFeedState.Empty -> FeedStatusScreen(message = emptyMessage)
    is UserFeedState.Failed -> FeedStatusScreen(
      message = failedMessage(state.message),
      actionLabel = stringResource(R.string.action_retry),
      onAction = onRetry,
    )
    is UserFeedState.Success -> UserFeedGrid(
      videos = state.videos,
      cardMode = cardMode,
      firstItemFocusRequester = firstItemFocusRequester,
      restoredFocusIndex = state.videos.resolveFocusIndex(
        focusKey = restoredFocusKey,
        fallbackIndex = restoredFocusIndex,
      ),
      restoreFocusRequestKey = restoreFocusRequestKey,
      onRestoreFocusHandled = onRestoreFocusHandled,
      onFocusedIndexChange = onFocusedIndexChange,
      onLoadMore = onLoadMore,
      onRefresh = onRefresh,
      onMoveLeftToNav = onMoveLeftToNav,
      onVideoSelected = onVideoSelected,
      onMoveUpFromFirstRow = onMoveUpFromFirstRow,
      topPadding = topPadding,
      topBleed = topBleed,
    )
  }
}

@Composable
internal fun UserFeedGrid(
  videos: List<VideoSummary>,
  cardMode: VideoCardMode,
  firstItemFocusRequester: FocusRequester,
  restoredFocusIndex: Int,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  onFocusedIndexChange: (Int, VideoSummary) -> Unit,
  onLoadMore: () -> Unit,
  onRefresh: () -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
  onMoveUpFromFirstRow: () -> Boolean = { true },
  topPadding: Dp = BiliSizing.HomeVideoGridTopPadding + BiliSizing.HomeVideoGridTopBleed,
  topBleed: Dp = BiliSizing.HomeVideoGridTopBleed,
) {
  HomeVideoGridLite(
    videos = videos,
    cardMode = cardMode,
    firstItemFocusRequester = firstItemFocusRequester,
    restoredFocusIndex = restoredFocusIndex,
    restoreFocusRequestKey = restoreFocusRequestKey,
    onRestoreFocusHandled = onRestoreFocusHandled,
    onFocusedIndexChange = onFocusedIndexChange,
    onLoadMore = onLoadMore,
    onRefresh = onRefresh,
    onMoveLeftToNav = onMoveLeftToNav,
    onVideoSelected = onVideoSelected,
    keyFactory = { index, video -> video.userFeedKey(index) },
    onMoveUpFromFirstRow = onMoveUpFromFirstRow,
    // vc146 Bug4：历史页与主页共用同一套焦点样式和边距 token
    // （HomeVideoGridLite + HomeVideoGridTopPadding/TopBleed），焦点环位置与主页对齐。
    topPadding = topPadding,
    topBleed = topBleed,
    horizontalPadding = BiliSizing.VideoGridHorizontalPadding,
  )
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
      viewAt > 0L -> "view-$viewAt"
      else -> ""
    }
  }
}
