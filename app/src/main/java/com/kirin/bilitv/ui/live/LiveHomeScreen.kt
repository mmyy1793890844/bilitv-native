package com.kirin.bilitv.ui.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.kirin.bilitv.R
import com.kirin.bilitv.core.image.buildVideoThumbnailRequest
import com.kirin.bilitv.core.live.LiveArea
import com.kirin.bilitv.core.live.LiveRoomSummary
import com.kirin.bilitv.ui.i18n.convertChineseText
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.LocalHomeColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val BlockFollowing = 0
private const val BlockRecommend = 1
private const val BlockAreas = 2
private const val LiveCardCoverWidthPx = 320
private const val LiveCardCoverHeightPx = 180
private const val MaxRoomIdLength = 12
private const val CoverAspect = 9f / 16f
// TODO(vc144 收尾删除)：本轮验证用的临时诊断日志。
private const val DiagLiveHomeLogs = false
private const val DiagLiveHomeTag = "LiveHomeDiag"

/**
 * 顶部栏「直播」页：三块竖排 —— 关注主播 / 推荐主播 / 分区。
 *
 * 焦点模型：整页一个可聚焦容器接管 D-pad（与首页极简网格同一套思路），
 * 上下切块、左右选卡片、确认进直播间，不依赖 Compose 默认最近邻搜索。
 * 返回键顺序：房间号键盘 → 分区内房间 → 顶部栏。
 */
@Composable
internal fun LiveHomeScreen(
  viewModel: LiveHomeViewModel,
  firstItemFocusRequester: FocusRequester,
  onMoveLeftToNav: () -> Boolean,
  onRoomSelected: (Long) -> Unit,
  onBackToHeader: () -> Unit,
  enterDownTick: Int = 0,
  onEnterDownHandled: () -> Unit = {},
) {
  val viewState by viewModel.viewState.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()
  val invalidFormatText = stringResource(R.string.live_room_invalid_format)
  val invalidRoomText = stringResource(R.string.live_room_invalid)

  LaunchedEffect(viewModel) {
    viewModel.load()
  }

  val followingRooms = (viewState.following as? LiveRowState.Ready)?.rooms.orEmpty()
  val recommendRooms = (viewState.recommend as? LiveRowState.Ready)?.rooms.orEmpty()
  val areaRooms = (viewState.areaRooms as? LiveRowState.Ready)?.rooms.orEmpty()
  val areas = (viewState.areas as? LiveAreasState.Ready)?.areas.orEmpty()
  val areaDetail = viewState.selectedArea != null

  // vc144：进页默认停在最上面一块（关注主播）。之前默认 BlockRecommend 会让人以为「下键没反应」
  // ——第一下实际只是把焦点从顶部栏送进内容区，块索引已经在中段，再按下也看不到位移。
  var selectedBlock by remember { mutableIntStateOf(BlockFollowing) }
  var followingIndex by remember { mutableIntStateOf(0) }
  var recommendIndex by remember { mutableIntStateOf(0) }
  var areaIndex by remember { mutableIntStateOf(0) }
  var keypadVisible by remember { mutableStateOf(false) }
  var roomInput by remember { mutableStateOf("") }
  var keypadCell by remember { mutableIntStateOf(KeypadConfirm) }
  var keypadError by remember { mutableStateOf("") }
  var validating by remember { mutableStateOf(false) }

  val followingListState = rememberLazyListState()
  val recommendListState = rememberLazyListState()
  val areaListState = rememberLazyListState()

  // 三块竖着排，一屏放不下：整页一个滚动容器，切块时把目标块滚进视野。
  val pageScrollState = rememberScrollState()
  val blockTops = remember { IntArray(3) }
  // vc144：切块时用「把它滚进视野」代替手算像素位置（页面高度会随数据回来而变）。
  val blockBringIntoView = remember { List(3) { BringIntoViewRequester() } }

  fun cellCount(block: Int): Int = when (block) {
    BlockFollowing -> followingRooms.size
    BlockRecommend -> recommendRooms.size
    // vc144：分区块在「已进某个分区但房间还没回来」的瞬间也不能算 0 格，
    // 否则 availableBlocks 会短暂丢掉这一块，把选中块顶回第一块（焦点环跳回关注主播）。
    else -> if (areaDetail) areaRooms.size.coerceAtLeast(1) else areas.size + 1
  }

  fun indexOf(block: Int): Int = when (block) {
    BlockFollowing -> followingIndex
    BlockRecommend -> recommendIndex
    else -> areaIndex
  }

  fun setIndexOf(block: Int, value: Int) {
    when (block) {
      BlockFollowing -> followingIndex = value
      BlockRecommend -> recommendIndex = value
      else -> areaIndex = value
    }
  }

  /** 选中卡片离开可视窗口时才滚动，避免每次左右都跳。 */
  fun ensureVisible(listState: LazyListState, index: Int) {
    if (index < 0) return
    val visible = listState.layoutInfo.visibleItemsInfo.any { info -> info.index == index }
    if (!visible) {
      listState.requestScrollToItem(index.coerceAtLeast(0))
    }
  }

  // vc144：三块恒在，不再按「有没有卡片」过滤。  // 之前一进页面数据还没回来，推荐块被滤掉，clamp 把选中块顶到最下面的「分类」，
  // 于是第一下按键等于已经到了最后一块，画面一点不动（监工实测的就是这个现象）。
  fun moveBlock(direction: Int): Boolean {
    val current = selectedBlock
    val target = current + direction
    if (target < BlockFollowing || target > BlockAreas) {
      // 已经在最上面一块再按上 = 回顶部栏；最下面一块按下则原地不动。
      if (direction < 0) {
        onBackToHeader()
      }
      return true
    }
    selectedBlock = target
    val listState = when (target) {
      BlockFollowing -> followingListState
      BlockRecommend -> recommendListState
      else -> areaListState
    }
    ensureVisible(listState, indexOf(target))
    if (DiagLiveHomeLogs) {
      android.util.Log.i(
        DiagLiveHomeTag,
        "moveBlock dir=$direction from=$current target=$target tops=${blockTops.joinToString(",")} max=${pageScrollState.maxValue}",
      )
    }
    // 用 BringIntoView 让垂直滚动容器自己把目标块滚进来，不再依赖手算的像素 top。
    scope.launch { runCatching { blockBringIntoView[target].bringIntoView() } }
    return true
  }

  // vc144：顶部栏按「下」进直播页时，那一下本身已经被顶部栏消费掉了（只负责把焦点送进来）。
  // 用这个 tick 让页面自己再往下切一块，做到「第一次按下键就滚到推荐主播」。
  LaunchedEffect(enterDownTick) {
    if (enterDownTick > 0) {
      moveBlock(1)
      onEnterDownHandled()
    }
  }

  fun moveInBlock(direction: Int): Boolean {
    val block = selectedBlock
    val count = cellCount(block)
    if (count <= 0) return true
    val target = (indexOf(block) + direction).coerceIn(0, count - 1)
    setIndexOf(block, target)
    val listState = when (block) {
      BlockFollowing -> followingListState
      BlockRecommend -> recommendListState
      else -> areaListState
    }
    ensureVisible(listState, target)
    return true
  }

  fun openKeypad() {
    roomInput = ""
    keypadError = ""
    keypadCell = KeypadConfirm
    keypadVisible = true
  }

  fun submitRoom() {
    val roomId = roomInput.toLongOrNull()
    if (roomId == null || roomId <= 0L) {
      keypadError = invalidFormatText
      return
    }
    validating = true
    keypadError = ""
    scope.launch {
      val result = runCatching { viewModel.validateRoom(roomId) }
      validating = false
      result.onSuccess {
        keypadVisible = false
        onRoomSelected(roomId)
      }.onFailure {
        keypadError = invalidRoomText
      }
    }
  }

  fun activateSelected() {
    when (selectedBlock) {
      BlockFollowing -> followingRooms.getOrNull(followingIndex)?.let { room -> onRoomSelected(room.roomId) }
      BlockRecommend -> recommendRooms.getOrNull(recommendIndex)?.let { room -> onRoomSelected(room.roomId) }
      else -> {
        if (areaDetail) {
          areaRooms.getOrNull(areaIndex)?.let { room -> onRoomSelected(room.roomId) }
        } else if (areaIndex >= areas.size) {
          openKeypad()
        } else {
          areas.getOrNull(areaIndex)?.let { area ->
            areaIndex = 0
            viewModel.openArea(area)
          }
        }
      }
    }
  }

  fun handlePageKey(key: Key): Boolean {
    return when (key) {
      Key.Back -> {
        if (areaDetail) {
          viewModel.closeArea()
          areaIndex = 0
          true
        } else {
          onBackToHeader()
          true
        }
      }
      Key.DirectionUp -> moveBlock(-1)
      Key.DirectionDown -> moveBlock(1)
      Key.DirectionLeft -> if (indexOf(selectedBlock) == 0) onMoveLeftToNav() else moveInBlock(-1)
      Key.DirectionRight -> moveInBlock(1)
      Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
        activateSelected()
        true
      }
      else -> false
    }
  }

  fun handleKeypadKey(key: Key): Boolean {
    return when (key) {
      Key.Back -> {
        keypadVisible = false
        true
      }
      Key.DirectionLeft, Key.DirectionRight -> {
        keypadCell = moveKeypadCell(keypadCell, key == Key.DirectionRight)
        true
      }
      Key.DirectionUp -> {
        keypadCell = moveKeypadCellVertically(keypadCell, up = true)
        true
      }
      Key.DirectionDown -> {
        keypadCell = moveKeypadCellVertically(keypadCell, up = false)
        true
      }
      Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
        activateKeypadCell(
          cell = keypadCell,
          onDigit = { digit ->
            if (roomInput.length < MaxRoomIdLength) {
              roomInput += digit
              keypadError = ""
            }
          },
          onBackspace = {
            if (roomInput.isNotEmpty()) {
              roomInput = roomInput.dropLast(1)
              keypadError = ""
            }
          },
          onClear = {
            roomInput = ""
            keypadError = ""
          },
          onConfirm = { submitRoom() },
        )
        true
      }
      else -> false
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      // 按键修饰必须放在 focusable 之前（否则它落在聚焦节点内侧，收不到按键）。
      .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) {
          false
        } else if (keypadVisible) {
          handleKeypadKey(event.key)
        } else {
          if (DiagLiveHomeLogs) {
            android.util.Log.i(DiagLiveHomeTag, "key=${event.key} block=$selectedBlock tick=$enterDownTick")
          }
          handlePageKey(event.key)
        }
      }
      .focusRequester(firstItemFocusRequester)
      .focusable(),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(
          start = BiliSpacing.Lg,
          end = BiliSpacing.Lg,
          top = BiliSpacing.Sm,
          bottom = BiliSpacing.Sm,
        )
        .verticalScroll(pageScrollState),
      verticalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
    ) {
      Box(
        modifier = Modifier.bringIntoViewRequester(blockBringIntoView[BlockFollowing]).onGloballyPositioned { coords -> blockTops[BlockFollowing] = coords.positionInParent().y.roundToInt() },
      ) {
        LiveRoomsBlock(
          title = stringResource(R.string.live_section_following),
          hintText = when (val state = viewState.following) {
            LiveRowState.NeedLogin -> stringResource(R.string.live_following_need_login)
            LiveRowState.Empty -> stringResource(R.string.live_following_empty)
            LiveRowState.Loading -> stringResource(R.string.live_loading)
            is LiveRowState.Failed -> stringResource(R.string.live_failed_with_message, state.message)
            is LiveRowState.Ready -> ""
          },
          rooms = followingRooms,
          selectedIndex = if (selectedBlock == BlockFollowing) followingIndex else -1,
          listState = followingListState,
        )
      }
      Box(
        modifier = Modifier.bringIntoViewRequester(blockBringIntoView[BlockRecommend]).onGloballyPositioned { coords -> blockTops[BlockRecommend] = coords.positionInParent().y.roundToInt() },
      ) {
        LiveRoomsBlock(
          title = stringResource(R.string.live_section_recommend),
          hintText = when (val state = viewState.recommend) {
            LiveRowState.Empty -> stringResource(R.string.live_recommend_empty)
            LiveRowState.Loading -> stringResource(R.string.live_loading)
            is LiveRowState.Failed -> stringResource(R.string.live_failed_with_message, state.message)
            else -> stringResource(R.string.live_recommend_empty)
          },
          rooms = recommendRooms,
          selectedIndex = if (selectedBlock == BlockRecommend) recommendIndex else -1,
          listState = recommendListState,
        )
      }
      Box(
        modifier = Modifier.bringIntoViewRequester(blockBringIntoView[BlockAreas]).onGloballyPositioned { coords -> blockTops[BlockAreas] = coords.positionInParent().y.roundToInt() },
      ) {
        LiveAreasBlock(
          title = stringResource(R.string.live_section_areas),
          areas = areas,
          areasState = viewState.areas,
          areaDetail = areaDetail,
          selectedAreaName = viewState.selectedArea?.let { area -> convertChineseText(area.name) }.orEmpty(),
          areaRooms = areaRooms,
          areaRoomsState = viewState.areaRooms,
          selectedIndex = if (selectedBlock == BlockAreas) areaIndex else -1,
          keypadSelected = selectedBlock == BlockAreas && !areaDetail && areaIndex >= areas.size,
          listState = areaListState,
        )
      }
    }

    if (keypadVisible) {
      LiveRoomKeypad(
        roomInput = roomInput,
        error = keypadError,
        validating = validating,
        selectedCell = keypadCell,
      )
    }
  }
}

@Composable
private fun LiveRoomsBlock(
  title: String,
  hintText: String,
  rooms: List<LiveRoomSummary>,
  selectedIndex: Int,
  listState: LazyListState,
) {
  val cardHeight = BiliSizing.VideoCardWidth * CoverAspect + BiliSizing.VideoTextHeight
  Column(modifier = Modifier.fillMaxWidth()) {
    LiveBlockHeader(title = title)
    Spacer(modifier = Modifier.height(BiliSpacing.Xs))
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(cardHeight),
      contentAlignment = Alignment.CenterStart,
    ) {
      if (rooms.isEmpty()) {
        Text(
          text = hintText,
          color = LocalHomeColors.current.textTertiary,
          fontSize = BiliTypography.BodySmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      } else {
        LazyRow(
          state = listState,
          horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
          contentPadding = PaddingValues(end = BiliSpacing.Xl),
        ) {
          items(count = rooms.size, key = { index -> "live-room-${rooms[index].roomId}" }) { index ->
            LiveRoomCard(room = rooms[index], selected = index == selectedIndex, cardHeight = cardHeight)
          }
        }
      }
    }
  }
}

@Composable
private fun LiveAreasBlock(
  title: String,
  areas: List<LiveArea>,
  areasState: LiveAreasState,
  areaDetail: Boolean,
  selectedAreaName: String,
  areaRooms: List<LiveRoomSummary>,
  areaRoomsState: LiveRowState,
  selectedIndex: Int,
  keypadSelected: Boolean,
  listState: LazyListState,
) {
  val homeColors = LocalHomeColors.current
  val cardHeight = BiliSizing.VideoCardWidth * CoverAspect + BiliSizing.VideoTextHeight
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      LiveBlockHeader(
        title = if (areaDetail && selectedAreaName.isNotBlank()) "$title · $selectedAreaName" else title,
      )
      Spacer(modifier = Modifier.weight(1f))
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(BiliRadius.Pill))
          .border(
            BorderStroke(
              if (keypadSelected) BiliFocus.BorderWidth else BiliFocus.RestingBorderWidth,
              if (keypadSelected) homeColors.accent else BiliColors.Transparent,
            ),
            RoundedCornerShape(BiliRadius.Pill),
          )
          .background(homeColors.cardSurface, RoundedCornerShape(BiliRadius.Pill))
          .padding(horizontal = BiliSpacing.Lg, vertical = BiliSpacing.Xs),
      ) {
        Text(
          text = stringResource(R.string.live_action_room_input),
          color = if (keypadSelected) homeColors.accent else homeColors.textSecondary,
          fontSize = BiliTypography.BodySmall,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
        )
      }
    }
    Spacer(modifier = Modifier.height(BiliSpacing.Xs))
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(if (areaDetail) cardHeight else BiliSizing.LiveAreaTileHeight),
      contentAlignment = Alignment.CenterStart,
    ) {
      when {
        areaDetail && areaRooms.isEmpty() -> Text(
          text = when (areaRoomsState) {
            LiveRowState.Empty -> stringResource(R.string.live_area_rooms_empty)
            is LiveRowState.Failed -> stringResource(R.string.live_area_rooms_failed)
            else -> stringResource(R.string.live_loading)
          },
          color = homeColors.textTertiary,
          fontSize = BiliTypography.BodySmall,
        )
        areaDetail -> LazyRow(
          state = listState,
          horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
          contentPadding = PaddingValues(end = BiliSpacing.Xl),
        ) {
          items(count = areaRooms.size, key = { index -> "live-area-room-${areaRooms[index].roomId}" }) { index ->
            LiveRoomCard(room = areaRooms[index], selected = index == selectedIndex, cardHeight = cardHeight)
          }
        }
        areas.isEmpty() -> Text(
          text = when (areasState) {
            LiveAreasState.Empty -> stringResource(R.string.live_areas_empty)
            is LiveAreasState.Failed -> stringResource(R.string.live_area_rooms_failed)
            else -> stringResource(R.string.live_loading)
          },
          color = homeColors.textTertiary,
          fontSize = BiliTypography.BodySmall,
        )
        else -> LazyRow(
          state = listState,
          horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
          contentPadding = PaddingValues(end = BiliSpacing.Xl),
        ) {
          items(count = areas.size, key = { index -> "live-area-${areas[index].id}" }) { index ->
            LiveAreaTile(area = areas[index], selected = index == selectedIndex)
          }
        }
      }
    }
  }
}

@Composable
private fun LiveBlockHeader(title: String) {
  Text(
    text = title,
    color = LocalHomeColors.current.textSecondary,
    fontSize = BiliTypography.SectionTitle,
    fontWeight = FontWeight.Bold,
    maxLines = 1,
  )
}

@Composable
private fun LiveRoomCard(
  room: LiveRoomSummary,
  selected: Boolean,
  cardHeight: androidx.compose.ui.unit.Dp,
) {
  val homeColors = LocalHomeColors.current
  val performancePolicy = LocalBiliPerformancePolicy.current
  val context = LocalContext.current
  val shape = RoundedCornerShape(BiliRadius.Card)
  val request = remember(room.cover, performancePolicy.imageMemoryCacheEnabled) {
    buildVideoThumbnailRequest(
      context = context,
      url = room.cover,
      widthPx = LiveCardCoverWidthPx,
      heightPx = LiveCardCoverHeightPx,
      allowRgb565 = true,
      memoryCacheEnabled = performancePolicy.imageMemoryCacheEnabled,
    )
  }
  val placeholder = remember(homeColors.cardSurface) { ColorPainter(homeColors.cardSurface) }
  val title = convertChineseText(room.title).ifBlank { convertChineseText(room.anchorName) }
  val anchor = convertChineseText(room.anchorName)
  val coverHeight = BiliSizing.VideoCardWidth * CoverAspect

  Column(
    modifier = Modifier
      .width(BiliSizing.VideoCardWidth)
      .height(cardHeight)
      .border(
        BorderStroke(
          if (selected) BiliFocus.BorderWidth else BiliFocus.RestingBorderWidth,
          if (selected) homeColors.accent else BiliColors.Transparent,
        ),
        shape,
      )
      .padding(BiliSpacing.Xs),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(coverHeight - BiliSpacing.Xs * 2)
        .clip(RoundedCornerShape(BiliRadius.Card))
        .background(homeColors.cardSurface),
    ) {
      AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        placeholder = placeholder,
        error = placeholder,
        modifier = Modifier.fillMaxSize(),
      )
      LiveBadge(
        modifier = Modifier
          .align(Alignment.TopStart)
          .padding(BiliSpacing.Xxs),
      )
      if (room.online >= 0) {
        Text(
          text = room.online.formatLiveOnlineText(),
          color = BiliColors.TextPrimary,
          fontSize = BiliTypography.CardMeta,
          maxLines = 1,
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(BiliSpacing.Xxs)
            .background(homeColors.cardInfoSurface, RoundedCornerShape(BiliRadius.Card))
            .padding(horizontal = BiliSpacing.Xs, vertical = BiliSpacing.Xxs),
        )
      }
    }
    Spacer(modifier = Modifier.height(BiliSpacing.Xs))
    Text(
      text = title,
      color = if (selected) homeColors.textPrimary else homeColors.textSecondary,
      fontSize = BiliTypography.CardTitle,
      lineHeight = BiliTypography.CardTitleLineHeight,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.fillMaxWidth(),
    )
    Text(
      text = anchor,
      color = homeColors.textTertiary,
      fontSize = BiliTypography.CardMeta,
      lineHeight = BiliTypography.CardMetaLineHeight,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

@Composable
private fun LiveAreaTile(
  area: LiveArea,
  selected: Boolean,
) {
  val homeColors = LocalHomeColors.current
  val shape = RoundedCornerShape(BiliRadius.Card)
  Box(
    modifier = Modifier
      .width(BiliSizing.LiveAreaTileWidth)
      .height(BiliSizing.LiveAreaTileHeight)
      .clip(shape)
      .background(homeColors.cardSurface)
      .border(
        BorderStroke(
          if (selected) BiliFocus.BorderWidth else BiliFocus.RestingBorderWidth,
          if (selected) homeColors.accent else BiliColors.Transparent,
        ),
        shape,
      ),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = convertChineseText(area.name),
      color = if (selected) homeColors.accent else homeColors.textSecondary,
      fontSize = BiliTypography.Body,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      textAlign = TextAlign.Center,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = BiliSpacing.Sm),
    )
  }
}

@Composable
private fun LiveBadge(modifier: Modifier = Modifier) {
  Box(
    modifier = modifier
      .background(BiliColors.BiliPink, RoundedCornerShape(BiliRadius.Pill))
      .padding(horizontal = BiliSpacing.Xs, vertical = BiliSpacing.Xxs),
  ) {
    Text(
      text = stringResource(R.string.live_badge),
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.CardBadge,
      lineHeight = BiliTypography.CardBadgeLineHeight,
      maxLines = 1,
    )
  }
}
