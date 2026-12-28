package com.kirin.bilitv.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kirin.bilitv.R
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.ui.shell.PageBackInterceptor
import com.kirin.bilitv.ui.shell.RegisterPageBackHandler
import com.kirin.bilitv.ui.common.FeedStatusScreen
import com.kirin.bilitv.ui.common.VideoGridSkeleton
import com.kirin.bilitv.ui.focus.BiliFocusableSurface
import com.kirin.bilitv.ui.home.AdaptiveVideoGrid
import com.kirin.bilitv.ui.i18n.convertChineseText
import com.kirin.bilitv.ui.input.InteractionMode
import com.kirin.bilitv.ui.input.LocalInteractionMode
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.LocalHomeColors

@Composable
internal fun SearchScreen(
  viewModel: SearchViewModel,
  focusState: SearchFocusState,
  firstItemFocusRequester: FocusRequester,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
  onPgcSeasonSelected: (com.kirin.bilitv.core.pgc.PgcSeasonCard) -> Unit = {},
  backInterceptor: PageBackInterceptor? = null,
) {
  val viewState by viewModel.viewState.collectAsStateWithLifecycle()
  val interactionMode = LocalInteractionMode.current
  if (interactionMode == InteractionMode.Touch) {
    SearchTouchScreen(
      viewModel = viewModel,
      viewState = viewState,
      focusState = focusState,
      onVideoSelected = onVideoSelected,
    )
    return
  }

  var keyboardOpen by remember { mutableStateOf(false) }
  var returnFocusToHome by remember { mutableStateOf(false) }

  // V3：搜索页所有返回都注册到壳层——键盘弹层 → 关闭键盘；结果页 → 回搜索首页。
  RegisterPageBackHandler(
    interceptor = backInterceptor,
    enabled = true,
  ) {
    when {
      keyboardOpen -> {
        keyboardOpen = false
        returnFocusToHome = true
        true
      }
      viewState.activeQuery != null -> {
        viewModel.backToKeyboard()
        returnFocusToHome = true
        true
      }
      else -> false
    }
  }

  fun launchSearch(text: String) {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return
    focusState.clear()
    viewModel.startSearch(trimmed)
  }

  val query = viewState.activeQuery
  Box(modifier = Modifier.fillMaxSize()) {
    when {
      keyboardOpen -> {
        V3SearchKeyboardModal(
          searchText = viewState.searchText,
          suggestions = viewState.suggestions,
          onSuggestionClick = { suggestion ->
            keyboardOpen = false
            launchSearch(suggestion)
          },
          onKey = { key ->
            val current = viewState.searchText
            if (current.length < 32) {
              viewModel.updateSearchText(current + key)
            }
          },
          onClear = { viewModel.updateSearchText("") },
          onBackspace = {
            val current = viewState.searchText
            if (current.isNotEmpty()) {
              viewModel.updateSearchText(current.dropLast(1))
            }
          },
          onSearch = {
            val text = viewState.searchText.trim()
            if (text.isNotEmpty()) {
              keyboardOpen = false
              launchSearch(text)
            }
          },
          onClose = {
            keyboardOpen = false
            returnFocusToHome = true
          },
        )
      }
      query == null -> {
        V3SearchHome(
          viewState = viewState,
          firstItemFocusRequester = firstItemFocusRequester,
          onMoveLeftToNav = onMoveLeftToNav,
          onOpenKeyboard = { keyboardOpen = true },
          onClearText = { viewModel.updateSearchText("") },
          onSearch = { launchSearch(it) },
          onChipClick = { launchSearch(it) },
          onRemoveHistory = { query ->
            viewModel.removeSearchHistory(query)
            // 删除后把焦点收回搜索框，避免被删掉的 × 节点失焦后掉到侧栏。
            returnFocusToHome = true
          },
          onClearHistory = {
            viewModel.clearSearchHistory()
            returnFocusToHome = true
          },
          onOpenPgc = onPgcSeasonSelected,
          restoreFocusRequested = returnFocusToHome,
          onRestoreFocusHandled = { returnFocusToHome = false },
        )
      }
      else -> {
        V3SearchResults(
          query = query,
          viewState = viewState,
          focusState = focusState,
          firstResultFocusRequester = firstItemFocusRequester,
          restoreFocusRequestKey = restoreFocusRequestKey,
          onRestoreFocusHandled = onRestoreFocusHandled,
          onMoveLeftToNav = onMoveLeftToNav,
          onEditQuery = {
            viewModel.backToKeyboard()
            keyboardOpen = true
            returnFocusToHome = false
          },
          onVideoSelected = onVideoSelected,
          onOpenPgc = onPgcSeasonSelected,
          onSelectOrder = { orderKey ->
            if (orderKey != viewState.selectedOrderKey) {
              focusState.resetForSortChange()
              viewModel.selectOrder(orderKey)
            }
          },
          onLoadMore = viewModel::loadNextPage,
          onRetry = viewModel::retry,
        )
      }
    }
  }
}

@Composable
private fun SearchTouchScreen(
  viewModel: SearchViewModel,
  viewState: SearchViewState,
  focusState: SearchFocusState,
  onVideoSelected: (VideoSummary) -> Unit,
) {
  val inputFocusRequester = remember { FocusRequester() }
  val focusManager = LocalFocusManager.current

  fun submitSearch(text: String) {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return
    focusState.clear()
    viewModel.startSearch(trimmed)
    focusManager.clearFocus()
  }

  LaunchedEffect(Unit) {
    withFrameNanos { }
    runCatching {
      inputFocusRequester.requestFocus()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(
        start = BiliSizing.ContentPadding,
        top = BiliSizing.SearchTouchTopPadding,
        end = BiliSizing.ContentPadding,
        bottom = BiliSizing.ContentPadding,
      ),
  ) {
    SearchTouchInputBar(
      searchText = viewState.searchText,
      inputFocusRequester = inputFocusRequester,
      onTextChange = viewModel::updateSearchText,
      onClear = {
        viewModel.clear()
        runCatching {
          inputFocusRequester.requestFocus()
        }
      },
      onSearch = ::submitSearch,
    )
    Spacer(modifier = Modifier.height(BiliSizing.SearchTouchContentTopPadding))
    val query = viewState.activeQuery
    if (query == null) {
      SearchTouchSuggestionContent(
        searchText = viewState.searchText,
        suggestions = viewState.suggestions,
        searchHistory = viewState.searchHistory,
        onSuggestionSelected = ::submitSearch,
        onClearSearchHistory = viewModel::clearSearchHistory,
        modifier = Modifier.weight(1f),
      )
    } else {
      SearchTouchResultsView(
        query = query,
        viewModel = viewModel,
        viewState = viewState,
        focusState = focusState,
        onBackToSuggestions = viewModel::backToKeyboard,
        onVideoSelected = onVideoSelected,
        modifier = Modifier.weight(1f),
      )
    }
  }
}

@Composable
private fun SearchTouchInputBar(
  searchText: String,
  inputFocusRequester: FocusRequester,
  onTextChange: (String) -> Unit,
  onClear: () -> Unit,
  onSearch: (String) -> Unit,
) {
  val homeColors = LocalHomeColors.current
  val shape = RoundedCornerShape(BiliRadius.Card)
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(BiliSizing.SearchTouchInputHeight),
    horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    BasicTextField(
      value = searchText,
      onValueChange = onTextChange,
      modifier = Modifier
        .weight(1f)
        .fillMaxHeight()
        .focusRequester(inputFocusRequester)
        .clip(shape)
        .background(homeColors.glassSurfaceStrong, shape)
        .border(BorderStroke(BiliFocus.RestingBorderWidth, homeColors.glassBorder), shape)
        .padding(horizontal = BiliSpacing.Lg),
      singleLine = true,
      textStyle = TextStyle(
        color = homeColors.textPrimary,
        fontSize = BiliTypography.SearchInput,
        fontWeight = FontWeight.Bold,
      ),
      cursorBrush = SolidColor(homeColors.accent),
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      keyboardActions = KeyboardActions(
        onSearch = {
          onSearch(searchText)
        },
      ),
      decorationBox = { innerTextField ->
        Box(
          modifier = Modifier.fillMaxSize(),
          contentAlignment = Alignment.CenterStart,
        ) {
          if (searchText.isBlank()) {
            Text(
              text = stringResource(R.string.search_input_placeholder),
              color = homeColors.textTertiary,
              fontSize = BiliTypography.SearchInput,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          innerTextField()
        }
      },
    )
    if (searchText.isNotBlank()) {
      SearchTouchActionButton(
        label = stringResource(R.string.search_action_clear),
        onClick = onClear,
      )
    }
    SearchTouchActionButton(
      label = stringResource(R.string.search_action_search),
      action = true,
      onClick = {
        onSearch(searchText)
      },
    )
  }
}

@Composable
private fun SearchTouchActionButton(
  label: String,
  action: Boolean = false,
  onClick: () -> Unit,
) {
  val homeColors = LocalHomeColors.current
  val shape = RoundedCornerShape(BiliRadius.Card)
  Box(
    modifier = Modifier
      .width(BiliSizing.SearchTouchActionButtonWidth)
      .fillMaxHeight()
      .clip(shape)
      .background(
        color = if (action) homeColors.accent else homeColors.glassSurfaceStrong,
        shape = shape,
      )
      .border(
        BorderStroke(
          BiliFocus.RestingBorderWidth,
          if (action) BiliColors.Transparent else homeColors.glassBorder,
        ),
        shape,
      )
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      color = if (action) BiliColors.TextPrimary else homeColors.textSecondary,
      fontSize = BiliTypography.BodySmall,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
    )
  }
}

@Composable
private fun SearchTouchSuggestionContent(
  searchText: String,
  suggestions: List<String>,
  searchHistory: List<String>,
  onSuggestionSelected: (String) -> Unit,
  onClearSearchHistory: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.fillMaxSize()) {
    when {
      searchText.isBlank() && searchHistory.isEmpty() -> SearchHintText(
        text = stringResource(R.string.search_empty_prompt),
      )
      searchText.isBlank() -> SearchHistoryList(
        history = searchHistory,
        onHistorySelected = onSuggestionSelected,
        onClearSearchHistory = onClearSearchHistory,
      )
      suggestions.isEmpty() -> SearchHintText(
        text = stringResource(R.string.search_no_suggestions),
      )
      else -> {
        val homeColors = LocalHomeColors.current
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(vertical = BiliSpacing.Md),
          verticalArrangement = Arrangement.spacedBy(BiliSpacing.Sm),
        ) {
          item {
            Text(
              text = stringResource(R.string.search_suggestions_title),
              color = homeColors.textSecondary,
              fontSize = BiliTypography.SectionTitle,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(bottom = BiliSpacing.Sm),
            )
          }
          items(suggestions, key = { suggestion -> suggestion }) { suggestion ->
            SearchSuggestionItem(
              text = suggestion,
              displayText = convertChineseText(suggestion),
              onClick = {
                onSuggestionSelected(suggestion)
              },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SearchTouchResultsView(
  query: String,
  viewModel: SearchViewModel,
  viewState: SearchViewState,
  focusState: SearchFocusState,
  onBackToSuggestions: () -> Unit,
  onVideoSelected: (VideoSummary) -> Unit,
  modifier: Modifier = Modifier,
) {
  val firstResultFocusRequester = remember { FocusRequester() }
  val selectedSortFocusRequester = remember { FocusRequester() }
  Column(
    modifier = modifier.fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(BiliSpacing.Lg),
  ) {
    SearchTouchResultsHeader(
      query = query,
      selectedOrderKey = viewState.selectedOrderKey,
      onOrderSelected = { orderKey ->
        if (orderKey != viewState.selectedOrderKey) {
          focusState.resetForSortChange()
        }
        viewModel.selectOrder(orderKey)
      },
    )
    Box(modifier = Modifier.fillMaxSize()) {
      when (val currentState = viewState.resultState) {
        SearchResultState.Loading -> VideoGridSkeleton()
        SearchResultState.Empty -> FeedStatusScreen(message = stringResource(R.string.search_empty))
        is SearchResultState.Failed -> FeedStatusScreen(
          message = stringResource(R.string.search_failed_with_message, currentState.message),
          actionLabel = stringResource(R.string.action_retry),
          onAction = {
            viewModel.retry()
          },
        )
        is SearchResultState.Success -> SearchResultGrid(
          videos = currentState.videos,
          firstResultFocusRequester = firstResultFocusRequester,
          selectedSortFocusRequester = selectedSortFocusRequester,
          restoredFocusIndex = currentState.videos.resolveFocusIndex(
            focusKey = focusState.focusedResultKey,
            fallbackIndex = focusState.focusedResultIndex,
          ),
          restoreFocusRequestKey = 0,
          onRestoreFocusHandled = {},
          focusFirstResult = false,
          onFirstResultFocused = {},
          onFocusedIndexChange = { index, video ->
            focusState.focusedResultIndex = index
            focusState.focusedResultKey = video.focusRestoreKey()
          },
          onLoadMore = viewModel::loadNextPage,
          onRefresh = {
            focusState.clear()
            viewModel.retry()
          },
          onMoveLeftToNav = { false },
          onBackToKeyboard = onBackToSuggestions,
          onVideoSelected = onVideoSelected,
        )
      }
    }
  }
}

@Composable
private fun SearchTouchResultsHeader(
  query: String,
  selectedOrderKey: String,
  onOrderSelected: (String) -> Unit,
) {
  val homeColors = LocalHomeColors.current
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
  ) {
    Text(
      text = stringResource(R.string.search_results_title, convertChineseText(query)),
      color = homeColors.textPrimary,
      fontSize = BiliTypography.SectionTitle,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    LazyRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
      contentPadding = PaddingValues(horizontal = BiliSpacing.Xs),
    ) {
      items(SearchSortOptions, key = { option -> option.key }) { option ->
        SearchTouchSortButton(
          option = option,
          selected = selectedOrderKey == option.key,
          onSelected = {
            onOrderSelected(option.key)
          },
        )
      }
    }
  }
}

@Composable
private fun SearchTouchSortButton(
  option: SearchSortOption,
  selected: Boolean,
  onSelected: () -> Unit,
) {
  val homeColors = LocalHomeColors.current
  val shape = RoundedCornerShape(BiliRadius.Pill)
  Box(
    modifier = Modifier
      .height(BiliSizing.HomeSectionTabHeight)
      .widthIn(min = BiliSizing.HomeSectionTabMinWidth)
      .clip(shape)
      .background(
        color = if (selected) homeColors.accent else homeColors.glassSurfaceStrong,
        shape = shape,
      )
      .border(
        BorderStroke(
          BiliFocus.RestingBorderWidth,
          if (selected) BiliColors.Transparent else homeColors.glassBorder,
        ),
        shape,
      )
      .clickable(onClick = onSelected)
      .padding(horizontal = BiliSpacing.Lg),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = stringResource(option.titleRes),
      color = if (selected) BiliColors.TextPrimary else homeColors.textSecondary,
      fontSize = BiliTypography.HomeSectionTab,
      lineHeight = BiliTypography.HomeSectionTabLineHeight,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      maxLines = 1,
      style = TextStyle(
        platformStyle = PlatformTextStyle(includeFontPadding = false),
      ),
    )
  }
}

@Composable
private fun SearchHistoryList(
  history: List<String>,
  onHistorySelected: (String) -> Unit,
  onClearSearchHistory: () -> Unit,
) {
  val homeColors = LocalHomeColors.current
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(vertical = BiliSpacing.Md),
    verticalArrangement = Arrangement.spacedBy(BiliSpacing.Sm),
  ) {
    item {
      Text(
        text = stringResource(R.string.search_history_title),
        color = homeColors.textSecondary,
        fontSize = BiliTypography.SectionTitle,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = BiliSpacing.Sm),
      )
    }
    items(history, key = { item -> item }) { item ->
      SearchSuggestionItem(
        text = item,
        displayText = convertChineseText(item),
        onClick = {
          onHistorySelected(item)
        },
      )
    }
    item {
      SearchSuggestionItem(
        text = stringResource(R.string.search_history_clear),
        onClick = onClearSearchHistory,
      )
    }
  }
}

@Composable
private fun SearchHintText(text: String) {
  val homeColors = LocalHomeColors.current
  Box(
    modifier = Modifier.fillMaxSize(),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      color = homeColors.textTertiary,
      fontSize = BiliTypography.Body,
      fontWeight = FontWeight.Medium,
    )
  }
}

@Composable
private fun SearchSuggestionItem(
  text: String,
  displayText: String = text,
  onClick: () -> Unit,
) {
  val homeColors = LocalHomeColors.current
  BiliFocusableSurface(
    scaleOnFocus = false,
    shape = RoundedCornerShape(BiliRadius.Card),
    onClick = onClick,
    modifier = Modifier
      .fillMaxWidth()
      .height(BiliSizing.SearchKeyboardButtonHeight),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = BiliSpacing.Lg),
      contentAlignment = Alignment.CenterStart,
    ) {
      Text(
        text = displayText,
        color = homeColors.textSecondary,
        fontSize = BiliTypography.Body,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun SearchResultGrid(
  videos: List<VideoSummary>,
  firstResultFocusRequester: FocusRequester,
  selectedSortFocusRequester: FocusRequester,
  restoredFocusIndex: Int,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  focusFirstResult: Boolean,
  onFirstResultFocused: () -> Unit,
  onFocusedIndexChange: (Int, VideoSummary) -> Unit,
  onLoadMore: () -> Unit,
  onRefresh: (() -> Unit)? = null,
  onMoveLeftToNav: () -> Boolean,
  onBackToKeyboard: () -> Unit,
  onVideoSelected: (VideoSummary) -> Unit,
) {
  LaunchedEffect(videos, focusFirstResult) {
    if (videos.isNotEmpty() && focusFirstResult) {
      withFrameNanos { }
      runCatching {
        firstResultFocusRequester.requestFocus()
      }
      onFirstResultFocused()
    }
  }

  AdaptiveVideoGrid(
    videos = videos,
    firstItemFocusRequester = firstResultFocusRequester,
    restoredFocusIndex = restoredFocusIndex,
    restoreFocusRequestKey = restoreFocusRequestKey,
    onRestoreFocusHandled = onRestoreFocusHandled,
    onFocusedIndexChange = onFocusedIndexChange,
    onLoadMore = onLoadMore,
    onRefresh = onRefresh,
    onMoveLeftToNav = onMoveLeftToNav,
    onMoveUpFromFirstRow = {
      runCatching {
        selectedSortFocusRequester.requestFocus()
      }.isSuccess
    },
    onBackKey = {
      onBackToKeyboard()
      true
    },
    onVideoSelected = onVideoSelected,
    horizontalPadding = BiliSizing.SearchVideoGridHorizontalPadding,
  )
}

