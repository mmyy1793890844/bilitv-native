package com.kirin.bilitv.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListPrefetchScope
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.layout.NestedPrefetchScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import com.kirin.bilitv.core.image.buildVideoThumbnailRequest
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.ui.i18n.convertChineseText
import com.kirin.bilitv.ui.input.InputMode
import com.kirin.bilitv.ui.input.LocalInteractionProfile
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.LocalHomeColors

// T-20261114-23 极简渲染重写（首页网格专用）
// 设计要点：
//  1) 整屏只有一个可聚焦容器，D-pad 全部由容器统一处理；卡片不再是焦点节点，
//     因此不存在"焦点请求排队 → 滚动动画 → 焦点后到"这条链路。
//  2) 焦点框直接由 selectedIndex 渲染（按键当帧写入状态），没有任何 animate*AsState / spring / tween。
//  3) 行高固定、行 key 稳定、contentType 固定；关闭 Lazy 空闲帧预组合。
//  4) 卡片内只有封面 / 标题 / UP主 / 时长，全部静态文本，无叠层、无阴影、无缩放、无模糊、无走马灯。

@OptIn(ExperimentalFoundationApi::class)
private object LiteNoPrefetch : LazyListPrefetchStrategy {
  override fun LazyListPrefetchScope.onScroll(delta: Float, layoutInfo: LazyListLayoutInfo) = Unit
  override fun LazyListPrefetchScope.onVisibleItemsUpdated(layoutInfo: LazyListLayoutInfo) = Unit
  override fun NestedPrefetchScope.onNestedPrefetch(index: Int) = Unit
}

private val LiteGridFocusBorderWidth = 2.dp
private val LiteGridCardInnerPadding = 3.dp
private val LiteInfoBlockHeight = 46.dp
private const val LiteCoverWidthPx = 320
private const val LiteCoverHeightPx = 180

internal fun shouldDrawLiteSelection(gridFocused: Boolean, itemIndex: Int, selectedIndex: Int): Boolean {
  return gridFocused && itemIndex == selectedIndex
}

/**
 * 首页网格极简入口：电视（遥控器）走极简实现，触摸设备仍走既有实现，互不牵连。
 */
@Composable
internal fun HomeVideoGridLite(
  videos: List<VideoSummary>,
  firstItemFocusRequester: FocusRequester,
  restoredFocusIndex: Int,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  onFocusedIndexChange: (Int, VideoSummary) -> Unit,
  onLoadMore: () -> Unit,
  onRefresh: (() -> Unit)? = null,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
  modifier: Modifier = Modifier,
  cardMode: VideoCardMode = VideoCardMode.Standard,
  requestInitialFocus: Boolean = false,
  onInitialFocusRequested: () -> Unit = {},
  onMoveUpFromFirstRow: () -> Boolean = { true },
  onBackKey: (() -> Boolean)? = null,
  horizontalPadding: Dp = BiliSizing.VideoGridHorizontalPadding,
  topPadding: Dp = BiliFocus.ScrollInset,
  topBleed: Dp = 0.dp,
  keyFactory: (Int, VideoSummary) -> Any = { _, video -> video.bvid },
) {
  when (LocalInteractionProfile.current.inputMode) {
    InputMode.Touch -> TouchVideoGrid(
      videos = videos,
      onFocusedIndexChange = onFocusedIndexChange,
      onLoadMore = onLoadMore,
      onRefresh = onRefresh,
      onVideoSelected = onVideoSelected,
      modifier = modifier,
      cardMode = cardMode,
      horizontalPadding = horizontalPadding,
      topPadding = topPadding,
      topBleed = topBleed,
      keyFactory = keyFactory,
    )

    InputMode.Remote -> TvVideoGridLite(
      videos = videos,
      firstItemFocusRequester = firstItemFocusRequester,
      restoredFocusIndex = restoredFocusIndex,
      restoreFocusRequestKey = restoreFocusRequestKey,
      onRestoreFocusHandled = onRestoreFocusHandled,
      onFocusedIndexChange = onFocusedIndexChange,
      onLoadMore = onLoadMore,
      onMoveLeftToNav = onMoveLeftToNav,
      onVideoSelected = onVideoSelected,
      modifier = modifier,
      requestInitialFocus = requestInitialFocus,
      onInitialFocusRequested = onInitialFocusRequested,
      onMoveUpFromFirstRow = onMoveUpFromFirstRow,
      onBackKey = onBackKey,
      horizontalPadding = horizontalPadding,
      topPadding = topPadding,
      topBleed = topBleed,
      keyFactory = keyFactory,
    )
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TvVideoGridLite(
  videos: List<VideoSummary>,
  firstItemFocusRequester: FocusRequester,
  restoredFocusIndex: Int,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  onFocusedIndexChange: (Int, VideoSummary) -> Unit,
  onLoadMore: () -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
  modifier: Modifier = Modifier,
  requestInitialFocus: Boolean = false,
  onInitialFocusRequested: () -> Unit = {},
  onMoveUpFromFirstRow: () -> Boolean = { true },
  onBackKey: (() -> Boolean)? = null,
  horizontalPadding: Dp = BiliSizing.VideoGridHorizontalPadding,
  topPadding: Dp = BiliFocus.ScrollInset,
  topBleed: Dp = 0.dp,
  keyFactory: (Int, VideoSummary) -> Any = { _, video -> video.bvid },
) {
  val columns = BiliSizing.VideoGridColumns
  val lastIndex = videos.lastIndex
  val initialRow = remember(restoredFocusIndex, videos.size) {
    if (videos.isEmpty()) 0 else restoredFocusIndex.coerceAtLeast(0) / columns
  }
  val listState = rememberLazyListState(
    initialFirstVisibleItemIndex = initialRow,
    prefetchStrategy = LiteNoPrefetch,
  )
  var selectedIndex by remember(videos.size) {
    mutableIntStateOf(if (videos.isEmpty()) -1 else restoredFocusIndex.coerceIn(0, videos.lastIndex))
  }
  // selectedIndex is also kept for restoration while the header owns focus. It must not draw a
  // second focus frame until this grid's single focusable container is actually focused.
  var gridFocused by remember { mutableStateOf(false) }
  var lastLoadMoreSize by remember { mutableIntStateOf(0) }
  val performancePolicy = LocalBiliPerformancePolicy.current

  val spacingPx = with(LocalDensity.current) { (BiliSizing.VideoGridSpacing.value * density).toInt() }

  // T-24 A：选中行恒定居中。用非 suspend 的 requestScrollToItem，与 selectedIndex 同帧落地；
  // 禁止 animateScrollBy / animateScrollToItem / scrollToItem（那是"画面先滑框后跟"的老根因）。
  fun centerRow(index: Int) {
    if (index < 0) return
    val targetRow = index / columns
    val layout = listState.layoutInfo
    val visible = layout.visibleItemsInfo.firstOrNull { it.index == targetRow }
    val fullyVisible = visible != null &&
      visible.offset >= layout.viewportStartOffset &&
      visible.offset + visible.size <= layout.viewportEndOffset
    if (fullyVisible) return
    val rowPx = layout.visibleItemsInfo.firstOrNull()?.size
    val centerSlot = if (rowPx == null) {
      1
    } else {
      ((layout.viewportEndOffset - layout.viewportStartOffset) / (rowPx + spacingPx))
        .coerceAtLeast(1) / 2
    }
    val anchor = (targetRow - centerSlot).coerceAtLeast(0)
    if (anchor != listState.firstVisibleItemIndex) {
      listState.requestScrollToItem(anchor)
    }
  }

  // T-25：只预热选中行上下各一行的封面（显式 enqueue，320x180 + RGB565，与卡片同一 cache key）。
  // 这不是 Lazy 的空闲帧预组合（LiteNoPrefetch 保持不动），只是把下一行要用的图提前放进 Coil 内存缓存，
  // 让上下键滚到新行时不必等网络。
  val tileImageContext = LocalContext.current
  val tileImageLoader = tileImageContext.imageLoader
  val prefetchedTileUrls = remember(performancePolicy.imageMemoryCacheEnabled) { mutableStateSetOf<String>() }
  // T-29 A2：原来 key 是 selectedIndex，左右键（同行）也会重跑、每次写 state + enqueue 8 张图。
  // 改成按「当前行号」去重：只有上下换行或数据变化才重跑，左右移动不再产生额外开销。
  val prefetchRow = selectedIndex / columns
  LaunchedEffect(prefetchRow, videos.size, performancePolicy.imageMemoryCacheEnabled) {
    val currentRow = prefetchRow
    listOf(currentRow + 1, currentRow - 1).forEach { row ->
      if (row < 0) return@forEach
      val first = row * columns
      if (first > videos.lastIndex) return@forEach
      val last = (first + columns - 1).coerceAtMost(videos.lastIndex)
      for (index in first..last) {
        val url = videos[index].pic
        if (url.isBlank() || !prefetchedTileUrls.add(url)) continue
        tileImageLoader.enqueue(
          buildVideoThumbnailRequest(
            context = tileImageContext,
            url = url,
            widthPx = LiteCoverWidthPx,
            heightPx = LiteCoverHeightPx,
            allowRgb565 = true,
            memoryCacheEnabled = performancePolicy.imageMemoryCacheEnabled,
          ),
        )
      }
    }
  }

  fun commitSelection(index: Int) {
    if (index < 0 || index > lastIndex) return
    if (selectedIndex != index) {
      selectedIndex = index
    }
    val video = videos.getOrNull(index) ?: return
    onFocusedIndexChange(index, video)
    val threshold = performancePolicy.loadMoreFocusThreshold
    if (index >= videos.size - threshold && videos.size != lastLoadMoreSize) {
      lastLoadMoreSize = videos.size
      onLoadMore()
    }
  }

  fun step(direction: Key): Boolean {
    val current = selectedIndex
    if (current < 0 || videos.isEmpty()) return false
    val row = current / columns
    val column = current % columns
    val target = when (direction) {
      Key.DirectionUp ->
        if (row == 0) null else ((row - 1) * columns + column).coerceAtMost(lastIndex)
      Key.DirectionDown ->
        if (current + columns > lastIndex) null else (current + columns).coerceAtMost(lastIndex)
      Key.DirectionLeft ->
        if (column == 0) null else current - 1
      Key.DirectionRight ->
        if (column == columns - 1 || current + 1 > lastIndex) null else current + 1
      else -> null
    }
    // T-29 A4：末行按 DOWN 原来返回 false 冒泡出去，整页重组一把（冷启态尤其贵）。
    // 现在停在末行把它消费掉：焦点不动、不冒泡，连续按也稳定。UP / LEFT 仍保留去 Tab / 侧栏的入口。
    if (target == null) {
      return when (direction) {
        Key.DirectionUp -> {
          commitSelection(current)
          onMoveUpFromFirstRow()
        }
        Key.DirectionLeft -> {
          commitSelection(current)
          onMoveLeftToNav()
        }
        Key.DirectionDown -> {
          commitSelection(current)
          true
        }
        else -> false
      }
    }
    commitSelection(target)
    centerRow(target)
    return true
  }

  LaunchedEffect(restoreFocusRequestKey, videos.size) {
    if (restoreFocusRequestKey <= 0 || videos.isEmpty()) return@LaunchedEffect
    val target = restoredFocusIndex.coerceIn(0, videos.lastIndex)
    selectedIndex = target
    centerRow(target)
    runCatching { firstItemFocusRequester.requestFocus() }
    onRestoreFocusHandled(restoreFocusRequestKey)
  }

  LaunchedEffect(videos.size, requestInitialFocus) {
    if (requestInitialFocus && videos.isNotEmpty()) {
      runCatching { firstItemFocusRequester.requestFocus() }
      onInitialFocusRequested()
    }
  }

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .onFocusChanged { gridFocused = it.isFocused }
      .focusRequester(firstItemFocusRequester)
      .focusable()
      .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) {
          return@onPreviewKeyEvent false
        }
        when (event.key) {
          Key.Back -> onBackKey?.invoke() ?: false
          Key.DirectionUp,
          Key.DirectionDown,
          Key.DirectionLeft,
          Key.DirectionRight -> step(event.key)
          Key.DirectionCenter,
          Key.Enter,
          Key.NumPadEnter -> {
            val video = videos.getOrNull(selectedIndex)
            if (video != null) {
              commitSelection(selectedIndex)
              onVideoSelected(video)
              true
            } else {
              false
            }
          }
          else -> false
        }
      },
  ) {
    val rowCount = if (videos.isEmpty()) 0 else (videos.size + columns - 1) / columns
    val spacing = BiliSizing.VideoGridSpacing
    val cardWidth = (maxWidth - horizontalPadding * 2 - spacing * (columns - 1)) / columns
    // 封面 16:9 横向：高 = 宽 * 9/16（不是乘 16/9）
    val coverHeight = cardWidth * (9f / 16f)
    val rowHeight = coverHeight + LiteInfoBlockHeight

    LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(
        start = horizontalPadding,
        top = topPadding,
        end = horizontalPadding,
        bottom = BiliSizing.VideoGridBottomPadding,
      ),
      verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
      items(
        count = rowCount,
        key = { row ->
          val firstIndexOfRow = row * columns
          "lite-row-$row-${keyFactory(firstIndexOfRow, videos[firstIndexOfRow])}"
        },
        contentType = { "lite-video-row" },
      ) { row ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight),
          horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
          repeat(columns) { column ->
            val index = row * columns + column
            if (index < videos.size) {
              // 每张卡只观察「自己是否被选中」，并用容器真实焦点封口：
              // 顶部 tab 持有焦点时 selectedIndex 仍保留用于恢复，但不得再画第二套焦点框。
              val selectedState = remember(index) {
                derivedStateOf { shouldDrawLiteSelection(gridFocused, index, selectedIndex) }
              }
              LiteVideoCard(
                video = videos[index],
                selectedState = selectedState,
                cardWidth = cardWidth,
                coverHeight = coverHeight,
              )
            } else {
              Spacer(modifier = Modifier.width(cardWidth))
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LiteVideoCard(
  video: VideoSummary,
  selectedState: State<Boolean>,
  cardWidth: Dp,
  coverHeight: Dp,
) {
  val selected = selectedState.value
  val colors = LocalHomeColors.current
  val performancePolicy = LocalBiliPerformancePolicy.current
  val context = LocalContext.current
  val title = convertChineseText(video.title)
  val owner = convertChineseText(video.ownerName)
  val duration = formatLiteDuration(video.duration)
  val description = remember(title, owner, duration) {
    listOf(title, owner, duration).filter { it.isNotBlank() }.joinToString("，")
  }
  // 首页极简档：封面固定 320x180 + RGB565，解码/显存成本减半，且不再随「效果档位」变大。
  val request = remember(video.pic) {
    buildVideoThumbnailRequest(
      context = context,
      url = video.pic,
      widthPx = LiteCoverWidthPx,
      heightPx = LiteCoverHeightPx,
      allowRgb565 = true,
      memoryCacheEnabled = performancePolicy.imageMemoryCacheEnabled,
    )
  }
  val placeholder = remember(colors.cardSurface) { ColorPainter(colors.cardSurface) }
  val cardShape = RoundedCornerShape(BiliRadius.Card)

  Column(
    modifier = Modifier
      .width(cardWidth)
      .height(coverHeight + LiteInfoBlockHeight)
      // 焦点框在 draw 阶段统一读取同一个 selectedState，不再由每张卡各自
      // 在 composition 里做边框；这样切换卡片时不会出现旧框+新框各画一帧。
      .drawWithContent {
        drawContent()
        if (selectedState.value) {
          drawRoundRect(
            color = colors.accent,
            cornerRadius = CornerRadius(BiliRadius.Card.toPx()),
            style = Stroke(width = LiteGridFocusBorderWidth.toPx()),
          )
        }
      }
      .padding(LiteGridCardInnerPadding)
      .semantics(mergeDescendants = true) { contentDescription = description },
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(coverHeight - LiteGridCardInnerPadding * 2)
        .background(colors.cardSurface, cardShape),
    ) {
      AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        placeholder = placeholder,
        error = placeholder,
        modifier = Modifier.fillMaxSize(),
      )
      Text(
        text = duration,
        color = colors.textPrimary,
        fontSize = BiliTypography.CardMeta,
        maxLines = 1,
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .background(colors.cardInfoSurface, RoundedCornerShape(3.dp))
          .padding(horizontal = 4.dp, vertical = 1.dp),
      )
    }
    Spacer(modifier = Modifier.height(4.dp))
    Text(
      text = title,
      color = if (selected) colors.textPrimary else colors.textSecondary,
      fontSize = BiliTypography.CardTitle,
      lineHeight = BiliTypography.CardTitleLineHeight,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.fillMaxWidth(),
    )
    Text(
      text = owner,
      color = colors.textTertiary,
      fontSize = BiliTypography.CardMeta,
      lineHeight = BiliTypography.CardMetaLineHeight,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

private fun formatLiteDuration(totalSeconds: Int): String {
  if (totalSeconds <= 0) return ""
  val hours = totalSeconds / 3600
  val minutes = (totalSeconds % 3600) / 60
  val seconds = totalSeconds % 60
  return if (hours > 0) {
    "%d:%02d:%02d".format(hours, minutes, seconds)
  } else {
    "%d:%02d".format(minutes, seconds)
  }
}
