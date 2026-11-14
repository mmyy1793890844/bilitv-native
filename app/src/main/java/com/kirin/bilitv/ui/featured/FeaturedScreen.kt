package com.kirin.bilitv.ui.featured

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kirin.bilitv.R
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.model.durationText
import com.kirin.bilitv.core.player.PlaybackCodecPreference
import com.kirin.bilitv.core.player.PlaybackQualityPreference
import com.kirin.bilitv.core.player.PlaybackRepository
import com.kirin.bilitv.core.settings.FeaturedCompletionBehavior
import com.kirin.bilitv.ui.common.FeedStatusScreen
import com.kirin.bilitv.ui.i18n.convertChineseText
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.LocalHomeColors
import okhttp3.OkHttpClient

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
  playbackHttpClient: OkHttpClient,
  codecPreference: PlaybackCodecPreference,
  qualityPreference: PlaybackQualityPreference,
  completionBehavior: FeaturedCompletionBehavior,
  onMoveLeftToNav: () -> Boolean,
  onBackToHome: () -> Unit,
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

  FeaturedInlineFeed(
    videos = viewState.videos,
    endReached = viewState.endReached,
    focusState = focusState,
    firstItemFocusRequester = firstItemFocusRequester,
    restoreFocusRequestKey = restoreFocusRequestKey,

    onRestoreFocusHandled = onRestoreFocusHandled,
    onLoadMore = viewModel::loadNextPage,
    playbackRepository = playbackRepository,
    playbackHttpClient = playbackHttpClient,
    codecPreference = codecPreference,
    qualityPreference = qualityPreference,
    completionBehavior = completionBehavior,
    onMoveLeftToNav = onMoveLeftToNav,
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
  playbackHttpClient: OkHttpClient,
  codecPreference: PlaybackCodecPreference,
  qualityPreference: PlaybackQualityPreference,
  completionBehavior: FeaturedCompletionBehavior,
  onMoveLeftToNav: () -> Boolean,
) {
  var activeIndex by remember { mutableIntStateOf(0) }
  var manualNextToken by remember { mutableIntStateOf(0) }
  var stateText by remember { mutableStateOf("") }
  val contentFocusRequester = remember { FocusRequester() }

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

  // 首次进入即定位到内容区并开播；从设置返回时按记录的位置恢复。
  LaunchedEffect(Unit) {
    runCatching { contentFocusRequester.requestFocus() }
  }
  LaunchedEffect(firstItemFocusRequester) {
    focusState.focusedVideoIndex = activeIndex
  }

  val currentVideo = videos.getOrNull(activeIndex) ?: videos.first()
  val currentIndex = videos.indexOf(currentVideo).coerceAtLeast(0)

  fun moveBy(delta: Int) {
    val target = (currentIndex + delta).coerceIn(0, videos.lastIndex)
    if (target != currentIndex) {
      activeIndex = target
      focusState.focusedVideoIndex = target
      focusState.focusedVideoKey = videos[target].bvid
    }
    if (delta > 0 && target >= videos.lastIndex - FeaturedLoadMoreFocusThreshold && !endReached) {
      onLoadMore()
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .focusRequester(contentFocusRequester)
      .focusable()
      .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) {
          return@onPreviewKeyEvent false
        }
        when (event.key) {
          Key.DirectionUp -> {
            moveBy(-1)
            true
          }
          Key.DirectionDown -> {
            moveBy(1)
            true
          }
          Key.DirectionLeft -> onMoveLeftToNav()
          Key.DirectionRight -> false
          Key.DirectionCenter,
          Key.NumPadEnter,
          Key.Enter -> {
            if (completionBehavior == FeaturedCompletionBehavior.Manual) {
              manualNextToken += 1
              true
            } else {
              false
            }
          }
          else -> false
        }
      },
  ) {
    // 视频：内容区就地播放（侧栏由 AppShell 保留，不跳全屏 PlayerScreen）
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(start = BiliSizing.ContentPadding, end = BiliSizing.ContentPadding),
    ) {
      FeaturedInlinePlayer(
        video = currentVideo,
        playbackRepository = playbackRepository,
        playbackHttpClient = playbackHttpClient,
        codecPreference = codecPreference,
        qualityPreference = qualityPreference,
        completionBehavior = completionBehavior,
        manualNextToken = manualNextToken,
        onAutoNext = { moveBy(1) },
        onStateText = { text -> stateText = text },
      )
      // 信息区：标题 / UP主 / 时长 + 操作提示，叠在画面下缘，不遮挡主体画面
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .align(Alignment.BottomStart)
          .background(
            Brush.verticalGradient(
              colors = listOf(
                BiliColors.OverlayTransparent,
                BiliColors.OverlayScrim,
              ),
            ),
          )
          .padding(horizontal = BiliSpacing.Xl, vertical = BiliSpacing.Lg),
      ) {
        Column {
          Text(
            text = convertChineseText(currentVideo.title),
            color = LocalHomeColors.current.textPrimary,
            fontSize = BiliTypography.ScreenTitle,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(BiliSpacing.Sm))
          Text(
            text = listOf(
              convertChineseText(currentVideo.ownerName),
              currentVideo.durationText(),
            ).filter { text -> text.isNotBlank() }.joinToString(separator = MetaSeparator),
            color = LocalHomeColors.current.textSecondary,
            fontSize = BiliTypography.Body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(BiliSpacing.Xs))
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
            modifier = Modifier
              .background(
                color = BiliColors.Surface.copy(alpha = HintBackgroundAlpha),
                shape = RoundedCornerShape(BiliRadius.Pill),
              )
              .padding(horizontal = BiliSpacing.Md, vertical = BiliSpacing.Xs),
          )
        }
      }
    }
  }
}

@Composable
private fun buildHintText(
  completionBehavior: FeaturedCompletionBehavior,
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
private const val MetaSeparator = "  ·  "
private const val HintBackgroundAlpha = 0.55f
