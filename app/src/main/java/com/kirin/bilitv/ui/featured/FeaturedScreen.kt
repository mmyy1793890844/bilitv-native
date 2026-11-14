package com.kirin.bilitv.ui.featured

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kirin.bilitv.R
import com.kirin.bilitv.core.image.BiliImageSizing
import com.kirin.bilitv.core.image.buildVideoThumbnailRequest
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.model.durationText
import com.kirin.bilitv.ui.common.FeedStatusScreen
import com.kirin.bilitv.ui.focus.BiliFocusableSurface
import com.kirin.bilitv.ui.i18n.convertChineseText
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.LocalHomeColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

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
  onMoveLeftToNav: () -> Boolean,
  onBackToHome: () -> Unit,
  onVideoSelected: (VideoSummary) -> Unit,
) {
  val viewState by viewModel.viewState.collectAsStateWithLifecycle()

  BackHandler {
    onBackToHome()
  }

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

  FeaturedFeed(
    videos = viewState.videos,
    endReached = viewState.endReached,
    focusState = focusState,
    firstItemFocusRequester = firstItemFocusRequester,
    restoreFocusRequestKey = restoreFocusRequestKey,
    onRestoreFocusHandled = onRestoreFocusHandled,
    onLoadMore = viewModel::loadNextPage,
    onMoveLeftToNav = onMoveLeftToNav,
    onVideoSelected = onVideoSelected,
  )
}

@Composable
private fun FeaturedFeed(
  videos: List<VideoSummary>,
  endReached: Boolean,
  focusState: FeaturedFocusState,
  firstItemFocusRequester: FocusRequester,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  onLoadMore: () -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
) {
  val listState = rememberLazyListState()
  val coroutineScope = rememberCoroutineScope()
  val itemFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
  var entryTargetIndex by remember { mutableIntStateOf(0) }

  LaunchedEffect(listState) {
    snapshotFlow { listState.firstVisibleItemIndex }
      .distinctUntilChanged()
      .collect { index -> entryTargetIndex = index }
  }

  val restoreTargetIndex = videos
    .indexOfFirst { video -> video.bvid == focusState.focusedVideoKey }
    .takeIf { index -> index >= 0 }
    ?: focusState.focusedVideoIndex.coerceIn(0, videos.lastIndex)

  fun focusItem(index: Int) {
    val target = videos.getOrNull(index) ?: return
    coroutineScope.launch {
      listState.scrollToItem(index)
      withFrameNanos { }
      runCatching {
        itemFocusRequesters[target.bvid]?.requestFocus()
      }
    }
  }

  LaunchedEffect(restoreFocusRequestKey, videos.size) {
    if (restoreFocusRequestKey <= 0) {
      return@LaunchedEffect
    }
    val targetIndex = restoreTargetIndex.coerceIn(0, videos.lastIndex)
    val targetVideo = videos[targetIndex]
    listState.scrollToItem(targetIndex)
    repeat(FeaturedFocusRestoreRetryCount) {
      withFrameNanos { }
      val focused = runCatching {
        itemFocusRequesters[targetVideo.bvid]?.requestFocus() ?: false
      }.getOrDefault(false)
      if (focused) {
        onRestoreFocusHandled(restoreFocusRequestKey)
        return@LaunchedEffect
      }
    }
    onRestoreFocusHandled(restoreFocusRequestKey)
  }

  LazyColumn(
    state = listState,
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(
      start = BiliSizing.ContentPadding,
      end = BiliSizing.ContentPadding,
    ),
  ) {
    itemsIndexed(
      items = videos,
      key = { _, video -> video.bvid },
      contentType = { _, _ -> "featured-video" },
    ) { index, video ->
      val itemFocusRequester = remember(video.bvid) {
        FocusRequester().also { requester -> itemFocusRequesters[video.bvid] = requester }
      }
      FeaturedCard(
        video = video,
        modifier = Modifier
          .fillMaxWidth()
          .fillParentMaxHeight()
          .padding(vertical = BiliSpacing.Md)
          .then(
            if (index == entryTargetIndex.coerceIn(0, videos.lastIndex)) {
              Modifier.focusRequester(firstItemFocusRequester)
            } else {
              Modifier
            },
          )
          .focusRequester(itemFocusRequester)
          .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) {
              return@onPreviewKeyEvent false
            }
            when (event.key) {
              Key.DirectionUp -> {
                if (index > 0) {
                  focusState.focusedVideoIndex = index - 1
                  focusState.focusedVideoKey = videos[index - 1].bvid
                  focusItem(index - 1)
                }
                true
              }
              Key.DirectionDown -> {
                if (index < videos.lastIndex) {
                  focusState.focusedVideoIndex = index + 1
                  focusState.focusedVideoKey = videos[index + 1].bvid
                  focusItem(index + 1)
                } else if (!endReached) {
                  onLoadMore()
                }
                true
              }
              Key.DirectionLeft -> onMoveLeftToNav()
              else -> false
            }
          },
        onFocused = {
          focusState.focusedVideoIndex = index
          focusState.focusedVideoKey = video.bvid
          if (index >= videos.lastIndex - FeaturedLoadMoreFocusThreshold) {
            onLoadMore()
          }
        },
        onClick = {
          focusState.focusedVideoIndex = index
          focusState.focusedVideoKey = video.bvid
          onVideoSelected(video)
        },
      )
    }
  }
}

@Composable
private fun FeaturedCard(
  video: VideoSummary,
  modifier: Modifier = Modifier,
  onFocused: () -> Unit,
  onClick: () -> Unit,
) {
  val performancePolicy = LocalBiliPerformancePolicy.current
  val homeColors = LocalHomeColors.current
  val context = LocalContext.current
  val cardShape = RoundedCornerShape(BiliRadius.Card)
  val thumbnailWidthPx = if (performancePolicy.lowSpecMode) {
    performancePolicy.videoThumbnailWidthPx
  } else {
    BiliImageSizing.FeaturedVideoThumbnailWidthPx
  }
  val thumbnailHeightPx = if (performancePolicy.lowSpecMode) {
    performancePolicy.videoThumbnailHeightPx
  } else {
    BiliImageSizing.FeaturedVideoThumbnailHeightPx
  }
  val coverRequest = remember(
    context,
    video.pic,
    thumbnailWidthPx,
    thumbnailHeightPx,
    performancePolicy.videoThumbnailRgb565Enabled,
    performancePolicy.imageMemoryCacheEnabled,
  ) {
    buildVideoThumbnailRequest(
      context = context,
      url = video.pic,
      widthPx = thumbnailWidthPx,
      heightPx = thumbnailHeightPx,
      allowRgb565 = performancePolicy.videoThumbnailRgb565Enabled,
      memoryCacheEnabled = performancePolicy.imageMemoryCacheEnabled,
    )
  }
  val title = convertChineseText(video.title)
  val metaText = listOf(
    convertChineseText(video.ownerName),
    video.durationText(),
  ).filter { text -> text.isNotBlank() }.joinToString(separator = MetaSeparator)

  BiliFocusableSurface(
    shape = cardShape,
    scaleOnFocus = false,
    shadowOnFocus = false,
    focusedBorderColor = homeColors.accent,
    restingBorderColor = homeColors.glassBorder,
    focusedBorderWidth = BiliFocus.BorderWidth,
    restingBorderWidth = BiliFocus.RestingBorderWidth,
    focusedLift = BiliFocus.RestingLift,
    modifier = modifier,
    onClick = onClick,
    onFocused = onFocused,
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      AsyncImage(
        model = coverRequest,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        placeholder = ColorPainter(BiliColors.Surface),
        error = ColorPainter(BiliColors.Surface),
        modifier = Modifier
          .fillMaxSize()
          .background(BiliColors.Surface),
      )
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.verticalGradient(
              colors = listOf(
                BiliColors.OverlayTransparent,
                BiliColors.OverlayTransparent,
                BiliColors.OverlayScrim,
              ),
            ),
          ),
      )
      Column(
        modifier = Modifier
          .align(Alignment.BottomStart)
          .fillMaxWidth()
          .padding(BiliSpacing.Xxl),
      ) {
        Text(
          text = title,
          color = homeColors.textPrimary,
          fontSize = BiliTypography.ScreenTitle,
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(BiliSpacing.Md))
        Text(
          text = metaText,
          color = homeColors.textSecondary,
          fontSize = BiliTypography.Body,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

private const val FeaturedFocusRestoreRetryCount = 8
private const val FeaturedLoadMoreFocusThreshold = 2
private const val MetaSeparator = "  ·  "
