package com.kirin.bilitv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Size
import com.kirin.bilitv.R
import com.kirin.bilitv.core.model.HomeSection
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.pgc.PgcCardItem
import com.kirin.bilitv.core.pgc.PgcRowType
import com.kirin.bilitv.core.pgc.pgcRows
import com.kirin.bilitv.ui.i18n.convertChineseText
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.LocalHomeColors
import com.kirin.bilitv.ui.shell.PageBackInterceptor
import com.kirin.bilitv.ui.shell.RegisterPageBackHandler
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 动漫 / 影视模块页：手机 B 站那种「一行横滑海报」。
 *
 * - 动漫：番剧(1) / 国创(4) / 漫剧(search) / 短剧(8)
 * - 影视：电影(2) / 电视剧(5) / 纪录片(3) / 综艺(7)
 *
 * B 站 PGC 只有 1~8 类，8 是真人竖屏短剧，没有「漫剧」类型；漫剧行用搜索接口取 UGC 卡片。
 */
private val RowTitleHeight = 26.dp
private val RowSpacing = 14.dp
private val CardGap = 10.dp
private val PageVerticalPadding = 8.dp
private const val CardsPerRow = 7

@Composable
internal fun PgcSectionScreen(
  section: HomeSection,
  viewport: PgcViewportState,
  viewModel: PgcHomeViewModel,
  contentFocusRequester: FocusRequester,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  requestInitialFocus: Boolean,
  onInitialFocusRequested: () -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onBackToHeader: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
  backInterceptor: PageBackInterceptor? = null,
) {
  val baseRows = section.pgcRows ?: return
  val allStates by viewModel.states.collectAsState()
  val sectionState = allStates[section.key]
  val rawRowStates = sectionState?.rowStates ?: baseRows.associateWith { PgcRowState.Loading }
  // vc148 问题B：漫剧行两次关键词都空时整行隐藏（不留空行、不显示「暂无内容」占位）。
  val rows = baseRows.filterNot { row ->
    row == PgcRowType.Manju && rawRowStates[row] is PgcRowState.Empty
  }
  val rowStates = rawRowStates

  androidx.compose.runtime.LaunchedEffect(section, viewModel) {
    viewModel.ensureLoaded(section)
  }

  val scope = rememberCoroutineScope()
  val homeColors = LocalHomeColors.current
  val density = LocalDensity.current

  var pageFocused by remember { mutableStateOf(false) }
  val selectedRow = (sectionState?.selectedRow ?: 0).coerceIn(0, rows.lastIndex)
  val selectedIndex = sectionState?.selectedIndex ?: 0

  // vc152 问题A 真根因：动漫/影视切换时整个 PgcSectionScreen 会换 section，
  // 之前用 remember(section.key) 把行/页滚动状态建在组合内部，key 一换状态就销毁重建，
  // 回到原栏目只能从 0 开始（表现为跳回第一页第一项、焦点框在屏幕外）。
  // 现在把「每栏目一份」的滚动视口提升到 RecommendScreen 的常驻 store 里，组合重建也能原样取回。
  val rowScrollStates = viewport.rowScrollStates
  // vc149 问题A：每行的「把选中卡滚进可视区」任务单独持有，后一次取消前一次，
  // 避免纵向移动和「换列/换行」两条路径同时 animateScrollToItem 打架。
  val rowRevealJobs = remember(section.key) { mutableMapOf<PgcRowType, Job>() }
  val pageScroll = viewport.pageScroll
  val rowTops = remember(section.key) { mutableMapOf<PgcRowType, Float>() }
  val rowHeights = remember(section.key) { mutableMapOf<PgcRowType, Float>() }
  var viewportHeightPx by remember { mutableIntStateOf(0) }
  var rowLayoutVersion by remember(section.key) { mutableIntStateOf(0) }
  var viewportRestored by remember(section.key) { mutableStateOf(false) }

  fun scrollToRow(rowIndex: Int, instant: Boolean = false): Boolean {
    val row = rows.getOrNull(rowIndex) ?: return false
    val top = rowTops[row] ?: return false
    val height = rowHeights[row] ?: 0f
    val viewport = viewportHeightPx.toFloat()
    if (viewport <= 0f) return false
    val paddingPx = with(density) { PageVerticalPadding.toPx() }
    val lower = top - paddingPx
    val upper = top + height + paddingPx - viewport
    val desired = if (lower > upper) lower else pageScroll.value.toFloat().coerceIn(lower, upper)
    val clamped = desired.coerceIn(0f, pageScroll.maxValue.toFloat())
    scope.launch {
      if (instant) pageScroll.scrollTo(clamped.toInt()) else pageScroll.animateScrollTo(clamped.toInt())
    }
    return true
  }

  /** 把目标行滚到「选中卡所在页的页首」，保证高亮卡落在屏幕上的固定列。 */
  fun revealCard(row: PgcRowType, index: Int, animate: Boolean = false) {
    val state = rowScrollStates[row] ?: return
    rowRevealJobs[row]?.cancel()
    rowRevealJobs[row] = scope.launch { alignRowToPage(state, index, animate) }
  }

  fun moveRow(delta: Int): Boolean {
    val target = selectedRow + delta
    // 到顶=回顶部导航（否则 PGC 页会把 UP 吃掉，焦点永远出不去内容区）；
    // 到底=原地不动，但不吞键会让默认焦点遍历乱跳，这里统一吃掉。
    if (target < 0) return onBackToHeader()
    if (target > rows.lastIndex) return true
    val targetRow = rows[target]
    val count = cardCount(rowStates[targetRow])
    // vc151 问题B（主人原话：按屏幕上的列位置往下走，不是按绝对序号）：
    // 所有行都是每页 CardsPerRow 张，所以「第几列」= 序号 % 页宽。跨行沿用同一个序号，
    // 再把目标行整页滚到该序号所在页的页首 —— 高亮卡就一定落在与源行相同的屏幕列。
    // 目标行条数不足时夹到该行最后一列（主人要的「行不足夹到最后一列」）。
    val index = if (count > 0) selectedIndex.coerceIn(0, count - 1) else selectedIndex
    viewModel.updateSelection(section, target, index)
    scrollToRow(target)
    if (count > 0) {
      // 纵向移动用瞬时对齐：动画过程中高亮会先落在错误列上，主人看到的就是「翻一页/跳第 3 列」。
      revealCard(targetRow, index, animate = false)
    }
    return true
  }

  fun moveColumn(delta: Int): Boolean {
    val row = rows[selectedRow]
    val count = cardCount(rowStates[row])
    if (count <= 0) return true
    val target = selectedIndex + delta
    if (target < 0) {
      return onMoveLeftToNav()
    }
    if (target > count - 1) return true
    viewModel.updateSelection(section, selectedRow, target)
    revealCard(row, target, animate = true)
    return true
  }

  fun confirm() {
    when (val state = rowStates[rows[selectedRow]]) {
      is PgcRowState.Ready -> {
        val item = state.items.getOrNull(selectedIndex) ?: return
        viewModel.openItem(section, item, onVideoSelected)
      }
      is PgcRowState.Failed -> viewModel.retryRow(section, rows[selectedRow])
      else -> Unit
    }
  }

  LaunchedEffect(restoreFocusRequestKey) {
    if (restoreFocusRequestKey > 0) {
      var focused = false
      repeat(3) {
        if (!focused) {
          withFrameNanos { }
          focused = runCatching { contentFocusRequester.requestFocus() }.isSuccess
        }
      }
      // 播放页覆盖期间本页被移出组合，回来先把「原来的行/卡片」滚回可视区。
      withFrameNanos { }
      scrollToRow(selectedRow)
      revealCard(rows[selectedRow], selectedIndex)
      onRestoreFocusHandled(restoreFocusRequestKey)
    }
  }
  // vc149 问题A：换行 / 该行数据到位（Loading→Ready）后，把选中卡补滚进可视区。
  // 这条只在「行变化」或「该行条数变化」时触发，不与左右移动的滚动作业抢同一个 Job。
  val activeRowType = rows[selectedRow]
  val activeRowCount = cardCount(rowStates[activeRowType])
  LaunchedEffect(selectedRow, activeRowType, activeRowCount, rowLayoutVersion) {
    if (activeRowCount > 0 && selectedIndex in 0 until activeRowCount) {
      withFrameNanos { }
      // vc152 问题A：栏目重新进入时行还没量过，先等 rowTops/rowHeights 到位，
      // 再把纵向页位恢复回上次离开的位置；只做一次，之后交给 moveRow 维护。
      if (!viewportRestored && scrollToRow(selectedRow, instant = true)) {
        viewportRestored = true
      }
      revealCard(activeRowType, selectedIndex)
    }
  }
  LaunchedEffect(requestInitialFocus) {
    if (requestInitialFocus) {
      runCatching { contentFocusRequester.requestFocus() }
      onInitialFocusRequested()
    }
  }
  LaunchedEffect(sectionState?.messageRes) {
    if (sectionState?.messageRes != null) {
      delay(2500)
      viewModel.consumeMessage(section)
    }
  }

  // FIX-BACK-01：分区页返回 = 回顶部栏。页面内的 onPreviewKeyEvent 在壳层根预览之后，
  // 此前被吞掉；这里注册给壳层，且只在页面真正持有焦点时生效。
  RegisterPageBackHandler(backInterceptor, enabled = pageFocused) {
    if (pageFocused) onBackToHeader() else false
  }

  BoxWithConstraints(
    modifier = Modifier
      .fillMaxSize()
      .onSizeChanged { viewportHeightPx = it.height }
      .focusRequester(contentFocusRequester)
      .onFocusChanged { pageFocused = it.isFocused }
      .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) {
          false
        } else {
          when {
            event.key == Key.DirectionUp -> moveRow(-1)
            event.key == Key.DirectionDown -> moveRow(1)
            event.key == Key.DirectionLeft -> moveColumn(-1)
            event.key == Key.DirectionRight -> moveColumn(1)
            event.key.isConfirmKey() -> {
              confirm()
              true
            }
            event.key == Key.Back -> onBackToHeader()
            else -> false
          }
        }
      }
      .focusable(),
  ) {
    val cardWidth = (maxWidth - CardGap * (CardsPerRow - 1)) / CardsPerRow
    val posterHeight = cardWidth * 4f / 3f

    Column(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(pageScroll)
        .padding(vertical = PageVerticalPadding),
      verticalArrangement = Arrangement.spacedBy(RowSpacing),
    ) {
      rows.forEachIndexed { rowIndex, row ->
        val rowCount = cardCount(rowStates[row])
        PgcRowBlock(
          row = row,
          state = rowStates[row],
          cardWidth = cardWidth,
          posterHeight = posterHeight,
          listState = viewport.rowState(row),
          selected = pageFocused && selectedRow == rowIndex,
          // 数据变少（刷新/换页）时把画出来的高亮夹回有效范围，避免高亮直接消失。
          selectedIndex = when {
            selectedRow != rowIndex -> -1
            rowCount > 0 -> selectedIndex.coerceIn(0, rowCount - 1)
            else -> -1
          },
          textPrimary = homeColors.textPrimary,
          textSecondary = homeColors.textSecondary,
          accent = homeColors.accent,
          onPositioned = { top, height ->
            val oldTop = rowTops[row]
            val oldHeight = rowHeights[row]
            rowTops[row] = top
            rowHeights[row] = height
            if (oldTop == null || oldHeight == null ||
              kotlin.math.abs(top - oldTop) > 0.5f || kotlin.math.abs(height - oldHeight) > 0.5f
            ) {
              rowLayoutVersion += 1
            }
          },
        )
      }
    }

    if (sectionState?.opening == true) {
      Box(
        modifier = Modifier
          .align(Alignment.Center)
          .background(BiliColorsScrim, RoundedCornerShape(BiliRadius.Panel))
          .padding(horizontal = 18.dp, vertical = 10.dp),
      ) {
        Text(
          text = stringResource(R.string.pgc_opening),
          color = homeColors.textPrimary,
          fontSize = 15.sp,
        )
      }
    }

    sectionState?.messageRes?.let { messageRes ->
      Text(
        text = stringResource(messageRes),
        color = homeColors.textPrimary,
        fontSize = 15.sp,
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .padding(bottom = 18.dp)
          .background(BiliColorsScrim, RoundedCornerShape(BiliRadius.Panel))
          .padding(horizontal = 18.dp, vertical = 10.dp),
      )
    }
  }
}

@Composable
private fun PgcRowBlock(
  row: PgcRowType,
  state: PgcRowState?,
  cardWidth: Dp,
  posterHeight: Dp,
  listState: LazyListState,
  selected: Boolean,
  selectedIndex: Int,
  textPrimary: Color,
  textSecondary: Color,
  accent: Color,
  onPositioned: (Float, Float) -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .onGloballyPositioned { coords ->
        onPositioned(coords.positionInParent().y, coords.size.height.toFloat())
      },
  ) {
    Row(
      modifier = Modifier.height(RowTitleHeight),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(row.titleRes),
        color = textPrimary,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
      )
    }

    when (state) {
      null, PgcRowState.Loading -> PgcRowMessageBlock(
        message = stringResource(R.string.pgc_loading),
        width = cardWidth,
        height = posterHeight,
        color = textSecondary,
        emphasized = selected,
        accent = accent,
      )
      PgcRowState.Empty -> PgcRowMessageBlock(
        message = stringResource(R.string.pgc_empty),
        width = cardWidth,
        height = posterHeight,
        color = textSecondary,
        emphasized = selected,
        accent = accent,
      )
      is PgcRowState.Failed -> PgcRowMessageBlock(
        message = stringResource(R.string.pgc_failed),
        width = cardWidth,
        height = posterHeight,
        color = textSecondary,
        emphasized = selected,
        accent = accent,
      )
      is PgcRowState.Ready -> LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(CardGap),
        modifier = Modifier.fillMaxWidth(),
      ) {
        itemsIndexed(
          items = state.items,
          key = { _, item -> item.key },
        ) { index, item ->
          PgcPosterCard(
            item = item,
            width = cardWidth,
            posterHeight = posterHeight,
            focused = selected && index == selectedIndex,
            accent = accent,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
          )
        }
      }
    }
  }
}

@Composable
private fun PgcRowMessageBlock(
  message: String,
  width: Dp,
  height: Dp,
  color: Color,
  emphasized: Boolean,
  accent: Color,
) {
  Box(
    modifier = Modifier
      .width(width)
      .height(height)
      .border(
        BiliFocus.BorderWidth.takeIf { emphasized } ?: BiliFocus.RestingBorderWidth,
        if (emphasized) accent else Color.Transparent,
        RoundedCornerShape(BiliRadius.Card),
      ),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = message,
      color = color,
      fontSize = 13.sp,
      textAlign = TextAlign.Center,
      maxLines = 2,
    )
  }
}

@Composable
private fun PgcPosterCard(
  item: PgcCardItem,
  width: Dp,
  posterHeight: Dp,
  focused: Boolean,
  accent: Color,
  textPrimary: Color,
  textSecondary: Color,
) {
  val context = LocalContext.current
  val shape = RoundedCornerShape(BiliRadius.Card)
  val displayTitle = convertChineseText(item.title)
  val displayBadge = convertChineseText(item.badge)
  val displayMeta = convertChineseText(item.meta)
  Box(
    modifier = Modifier
      .width(width)
      .height(posterHeight + 78.dp)
      .border(
        if (focused) BiliFocus.BorderWidth else BiliFocus.RestingBorderWidth,
        if (focused) accent else Color.Transparent,
        shape,
      )
      .padding(2.dp),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(posterHeight)
          .background(Color(0xFF1F1F24), shape),
      ) {
        if (item.cover.isNotBlank()) {
          AsyncImage(
            model = ImageRequest.Builder(context)
              .data(item.cover)
              .size(Size(width = 360, height = 480))
              .crossfade(false)
              .build(),
            imageLoader = context.imageLoader,
            contentDescription = displayTitle,
            contentScale = ContentScale.Crop,
            modifier = Modifier
              .fillMaxSize()
              .background(Color(0xFF1F1F24)),
          )
        }

        if (displayBadge.isNotBlank()) {
          Text(
            text = displayBadge,
            color = Color.White,
            fontSize = 11.sp,
            modifier = Modifier
              .align(Alignment.TopEnd)
              .padding(6.dp)
              .background(
                Brush.horizontalGradient(listOf(Color(0xCCFF6699), Color(0xCCFF8899))),
                RoundedCornerShape(BiliRadius.None),
              )
              .padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      Text(
        text = displayTitle,
        color = textPrimary,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )

      if (displayMeta.isNotBlank()) {
        Text(
          text = displayMeta,
          color = textSecondary,
          fontSize = 12.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(top = 2.dp),
        )
      }
    }
  }
}

private fun cardCount(state: PgcRowState?): Int {
  return when (state) {
    is PgcRowState.Ready -> state.items.size
    null, PgcRowState.Loading, PgcRowState.Empty, is PgcRowState.Failed -> 0
  }
}

private fun Key.isConfirmKey(): Boolean {
  return this == Key.Enter || this == Key.NumPadEnter || this == Key.DirectionCenter
}

private suspend fun alignRowToPage(state: LazyListState, index: Int, animate: Boolean) {
  // 页宽就是屏幕上能完整放下的卡数（卡片宽高按 maxWidth 均分，正好 CardsPerRow 张并列）。
  val pageStart = (index / CardsPerRow) * CardsPerRow
  if (state.layoutInfo.totalItemsCount == 0) {
    // 该行还没量过：先定位到页首，等首帧布局完成后再由行变化里的 reveal 收敛。
    state.scrollToItem(pageStart)
    return
  }
  // 已经停在页首就不用动；哪怕只偏几个像素也回正，避免「高亮落在第 3 列」。
  if (state.firstVisibleItemIndex == pageStart && state.firstVisibleItemScrollOffset == 0) return
  if (animate) {
    state.animateScrollToItem(pageStart)
  } else {
    state.scrollToItem(pageStart)
  }
}

/**
 * vc152 问题A：动漫/影视各自一份、跨组合重建仍存活的滚动视口。
 * 由 RecommendScreen 的 remember 持有（页面常驻），PgcSectionScreen 只借用。
 */
internal class PgcViewportState {
  val pageScroll = androidx.compose.foundation.ScrollState(0)
  val rowScrollStates = mutableMapOf<PgcRowType, LazyListState>()

  fun rowState(row: PgcRowType): LazyListState =
    rowScrollStates.getOrPut(row) { LazyListState() }
}

private val BiliColorsScrim = Color(0xE6101014)
