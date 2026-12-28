package com.kirin.bilitv.ui.featured

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.ui.home.V3BadgePill
import com.kirin.bilitv.ui.home.V3Cover
import com.kirin.bilitv.ui.home.V3FocusSurface
import com.kirin.bilitv.ui.home.V3SectionHeading
import com.kirin.bilitv.ui.home.v3FormatCount
import com.kirin.bilitv.ui.home.v3FormatDuration
import com.kirin.bilitv.ui.theme.V3Colors

/**
 * UI v3 精选页：不是固定片单，按口味动态推荐的「主卡 + 接下来也有队列 + 接着为你推荐」。
 * 规则说明文字按主人要求不展示；点击卡片直接进入正常播放器。
 */
@Composable
internal fun V3FeaturedScreen(
  viewModel: FeaturedViewModel,
  manualRefreshKey: Int,
  firstItemFocusRequester: FocusRequester,
  onMoveLeftToNav: () -> Boolean,
  onOpenVideo: (VideoSummary) -> Unit,
) {
  val state by viewModel.viewState.collectAsState()
  var batch by remember { mutableIntStateOf(1) }
  val refreshFocusRequester = remember { FocusRequester() }
  val moveUpToRefresh: () -> Boolean = {
    runCatching { refreshFocusRequester.requestFocus() }
    true
  }

  LaunchedEffect(viewModel) {
    viewModel.loadFirstPageIfEmpty()
  }
  LaunchedEffect(viewModel, manualRefreshKey) {
    if (viewModel.refreshForManualKey(manualRefreshKey)) {
      batch += 1
    }
  }

  val videos = state.videos
  val main = videos.firstOrNull()
  val queue = videos.drop(1).take(2)
  // 一批 20 条全部铺开，不再只显示 8 条；首批加载完后自动续页到至少 35 条。
  val nextCards = if (videos.size > 3) videos.drop(3) else emptyList()

  LaunchedEffect(state.videos.size, state.loading, state.loadingMore, state.endReached) {
    if (
      state.videos.isNotEmpty() &&
      state.videos.size < 35 &&
      !state.loading &&
      !state.loadingMore &&
      !state.endReached &&
      state.failedMessage.isBlank()
    ) {
      viewModel.loadNextPage()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState()),
  ) {
    // 头部：精选 · 为你精选 · 第 N 批 + 换一批；时钟由外壳固定槽绘制，右侧预留等宽空位。
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(34.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "精选",
        color = V3Colors.TextPrimary,
        fontSize = 15.sp,
        fontWeight = FontWeight.Black,
      )
      Spacer(Modifier.width(7.dp))
      Box(
        modifier = Modifier
          .width(4.dp)
          .height(4.dp)
          .clip(RoundedCornerShape(999.dp))
          .background(V3Colors.Pink),
      )
      Spacer(Modifier.width(6.dp))
      Text(
        text = "为你精选 · 第 $batch 批",
        color = V3Colors.Pink,
        fontSize = 9.sp,
        fontWeight = FontWeight.Medium,
      )
      Spacer(Modifier.weight(1f))
      V3FocusSurface(
        modifier = Modifier
          .height(27.dp)
          .focusRequester(refreshFocusRequester)
          .onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) {
              when (event.key) {
                Key.DirectionLeft -> onMoveLeftToNav()
                // 顶部第一行没有更上面的内容，UP 留在原地，禁止几何拾取跳到侧栏。
                Key.DirectionUp -> true
                else -> false
              }
            } else {
              false
            }
          },
        shape = RoundedCornerShape(9.dp),
        restingBg = V3Colors.Chip,
        focusedBg = Color(0x40FB7299),
        restingBorderColor = Color(0x26FFFFFF),
        focusedBorderColor = V3Colors.Pink,
        focusedScale = 1.05f,
        onClick = {
          batch += 1
          viewModel.refreshBatch()
        },
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 11.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("⟳", color = V3Colors.TextPrimary, fontSize = 10.sp)
          Spacer(Modifier.width(4.dp))
          Text("换一批", color = V3Colors.TextPrimary, fontSize = 9.sp, fontWeight = FontWeight.Medium)
        }
      }
      Spacer(Modifier.width(96.dp))
    }
    Spacer(Modifier.height(8.dp))

    when {
      state.loading && videos.isEmpty() -> {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(V3Colors.Panel),
          contentAlignment = Alignment.Center,
        ) {
          Text("正在为你挑选这一批内容…", color = V3Colors.TextSecondary, fontSize = 11.sp)
        }
      }
      videos.isEmpty() -> {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(V3Colors.Panel),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = state.failedMessage.ifBlank { "暂时没有可推荐的内容，点右上角换一批试试" },
            color = V3Colors.TextSecondary,
            fontSize = 11.sp,
          )
        }
      }
      else -> {
        // 主卡 + 接下来也有队列
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .height(168.dp),
          horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
          FeaturedMainCard(
            video = main!!,
            modifier = Modifier.weight(1.62f),
            focusRequester = firstItemFocusRequester,
            onMoveLeftToNav = onMoveLeftToNav,
            onFocusUp = moveUpToRefresh,
            onPlay = { onOpenVideo(main) },
          )
          FeaturedQueuePanel(
            items = queue,
            modifier = Modifier.weight(0.92f),
            onMoveLeftToNav = onMoveLeftToNav,
            onFocusUp = moveUpToRefresh,
            onOpen = onOpenVideo,
          )
        }
        Spacer(Modifier.height(12.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          V3SectionHeading(
            title = "接着为你推荐",
            subtitle = "生活、纪实、音乐与动画混排",
            modifier = Modifier.weight(1f),
          )
          Text(
            text = "已看过降权 · 减少重复",
            color = V3Colors.TextTertiary,
            fontSize = 8.5.sp,
          )
        }
        Spacer(Modifier.height(7.dp))
        val cards = nextCards
        val cardRows = cards.chunked(4)
        Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
          cardRows.forEachIndexed { rowIndex, rowItems ->
            val isLastRow = rowIndex == cardRows.lastIndex
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              rowItems.forEachIndexed { col, video ->
                FeaturedSmallCard(
                  video = video,
                  modifier = Modifier.weight(1f),
                  moveLeftToNav = col == 0,
                  onMoveLeftToNav = onMoveLeftToNav,
                  onFocusDown = if (isLastRow) ({ true }) else null,
                  onClick = { onOpenVideo(video) },
                )
              }
              repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
          }
        }
        Spacer(Modifier.height(9.dp))
        Text(
          text = "已加载 ${videos.size} 条 · 右上角可换一批，每次换 20 条",
          color = V3Colors.TextTertiary,
          fontSize = 8.sp,
        )
        Spacer(Modifier.height(8.dp))
      }
    }
  }
}

@Composable
private fun FeaturedMainCard(
  video: VideoSummary,
  modifier: Modifier = Modifier,
  focusRequester: FocusRequester,
  onMoveLeftToNav: () -> Boolean,
  onFocusUp: () -> Boolean,
  onPlay: () -> Unit,
) {
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(18.dp))
      .background(Color(0xFF241722)),
  ) {
    V3Cover(
      url = video.pic,
      modifier = Modifier.fillMaxSize(),
      widthPx = 1100,
      heightPx = 520,
    )
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.horizontalGradient(
            0f to Color(0xF207060A),
            0.52f to Color(0xA607060A),
            1f to Color(0x1A07060A),
          ),
        ),
    )
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(Brush.verticalGradient(listOf(Color(0x00000000), Color(0x9907060A)))),
    )
    Column(
      modifier = Modifier
        .align(Alignment.BottomStart)
        .padding(start = 16.dp, end = 90.dp, bottom = 11.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier
            .width(4.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(V3Colors.Pink),
        )
        Spacer(Modifier.width(5.dp))
        Text("猜你会喜欢", color = V3Colors.PinkSoft, fontSize = 8.5.sp, fontWeight = FontWeight.Medium)
      }
      Spacer(Modifier.height(3.dp))
      Text(
        text = video.title,
        color = V3Colors.TextPrimary,
        fontSize = 18.sp,
        fontWeight = FontWeight.Black,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(2.dp))
      Text(
        text = listOf(
          video.ownerName.ifBlank { "哔哩哔哩 UP 主" },
          "${v3FormatCount(video.view)} 次观看",
          v3FormatDuration(video.duration),
        ).filter { it.isNotBlank() }.joinToString(" · "),
        color = V3Colors.TextSecondary,
        fontSize = 8.5.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(7.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        V3FocusSurface(
          modifier = Modifier
            .focusRequester(focusRequester)
            .height(29.dp)
            .onPreviewKeyEvent { event ->
              if (event.type == KeyEventType.KeyDown) {
                when (event.key) {
                  Key.DirectionLeft -> onMoveLeftToNav()
                  Key.DirectionUp -> onFocusUp()
                  else -> false
                }
              } else {
                false
              }
            },
          shape = RoundedCornerShape(9.dp),
          restingBg = V3Colors.Pink,
          focusedBg = Color(0xFFFF8FB0),
          restingBorderColor = Color.Transparent,
          focusedBorderColor = Color.White,
          focusedScale = 1.05f,
          onClick = onPlay,
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("▶", color = Color(0xFF1A0A12), fontSize = 9.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.width(5.dp))
            Text("查看并播放", color = Color(0xFF1A0A12), fontSize = 10.sp, fontWeight = FontWeight.Bold)
          }
        }
        }
    }
  }
}

@Composable
private fun FeaturedQueuePanel(
  items: List<VideoSummary>,
  modifier: Modifier = Modifier,
  onMoveLeftToNav: () -> Boolean,
  onFocusUp: () -> Boolean,
  onOpen: (VideoSummary) -> Unit,
) {
  Box(
    modifier = modifier
      .fillMaxSize()
      .clip(RoundedCornerShape(18.dp))
      .background(V3Colors.Panel),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("接下来也有", color = V3Colors.TextPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        Text("不重复当前内容", color = V3Colors.TextTertiary, fontSize = 7.5.sp)
      }
      Spacer(Modifier.height(5.dp))
      if (items.isEmpty()) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
          Text("换一批后会有更多候选", color = V3Colors.TextTertiary, fontSize = 8.5.sp)
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
          items.forEachIndexed { index, video ->
            V3FocusSurface(
              modifier = Modifier
                .fillMaxWidth()
                .onPreviewKeyEvent { event ->
                  if (event.type == KeyEventType.KeyDown) {
                    when {
                      event.key == Key.DirectionUp -> onFocusUp()
                      event.key == Key.DirectionLeft && index == 0 -> onMoveLeftToNav()
                      else -> false
                    }
                  } else {
                    false
                  }
                },
              shape = RoundedCornerShape(9.dp),
              restingBg = Color(0x33FFFFFF),
              focusedBg = Color(0x4DFB7299),
              restingBorderColor = Color(0x14FFFFFF),
              focusedBorderColor = V3Colors.Pink,
              focusedScale = 1.02f,
              onClick = { onOpen(video) },
            ) {
              Row(
                modifier = Modifier.padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(
                  modifier = Modifier
                    .width(72.dp)
                    .aspectRatio(16f / 10f)
                    .clip(RoundedCornerShape(6.dp)),
                ) {
                  V3Cover(
                    url = video.pic,
                    modifier = Modifier.fillMaxSize(),
                    widthPx = 300,
                    heightPx = 190,
                  )
                  if (video.duration > 0) {
                    V3BadgePill(
                      text = v3FormatDuration(video.duration),
                      modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp),
                      background = Color(0xB3000000),
                    )
                  }
                }
                Spacer(Modifier.width(7.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = video.title,
                    color = V3Colors.TextPrimary,
                    fontSize = 8.5.sp,
                    lineHeight = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontWeight = FontWeight.Bold),
                  )
                  Spacer(Modifier.height(1.dp))
                  Text(
                    text = "${video.ownerName.ifBlank { "UP 主" }} · ${v3FormatCount(video.view)}",
                    color = V3Colors.TextTertiary,
                    fontSize = 7.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }
      }
      Spacer(Modifier.weight(1f))
      Text(
        text = "✓  刷新不会打断浏览，新内容会直接替换本批",
        color = V3Colors.TextTertiary,
        fontSize = 7.5.sp,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun FeaturedSmallCard(
  video: VideoSummary,
  modifier: Modifier = Modifier,
  moveLeftToNav: Boolean,
  onMoveLeftToNav: () -> Boolean,
  onFocusDown: (() -> Boolean)?,
  onClick: () -> Unit,
) {
  V3FocusSurface(
    modifier = modifier.onPreviewKeyEvent { event ->
      if (event.type == KeyEventType.KeyDown) {
        when (event.key) {
          Key.DirectionLeft -> if (moveLeftToNav) onMoveLeftToNav() else false
          Key.DirectionDown -> onFocusDown?.invoke() ?: false
          else -> false
        }
      } else {
        false
      }
    },
    shape = RoundedCornerShape(12.dp),
    restingBg = V3Colors.Card,
    focusedBg = V3Colors.CardFocused,
    restingBorderColor = Color(0x1AFFFFFF),
    focusedBorderColor = V3Colors.Pink,
    focusedScale = 1.03f,
    onClick = onClick,
  ) {
    Column {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(16f / 9f),
      ) {
        V3Cover(
          url = video.pic,
          modifier = Modifier.fillMaxSize(),
          widthPx = 480,
          heightPx = 270,
        )
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              Brush.verticalGradient(
                0f to Color(0x22000000),
                0.6f to Color(0x00000000),
                1f to Color(0xCC000000),
              ),
            ),
        )
        if (video.badge.isNotBlank()) {
          V3BadgePill(
            text = video.badge,
            modifier = Modifier
              .align(Alignment.TopStart)
              .padding(6.dp),
            background = Color(0x99000000),
          )
        }
        if (video.duration > 0) {
          V3BadgePill(
            text = v3FormatDuration(video.duration),
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(6.dp),
            background = Color(0xCC000000),
          )
        }
      }
      Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
        Text(
          text = video.title,
          color = V3Colors.TextPrimary,
          fontSize = 10.sp,
          lineHeight = 12.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
          text = "${video.ownerName.ifBlank { "哔哩哔哩 UP 主" }} · ${v3FormatCount(video.view)} 次观看",
          color = V3Colors.TextTertiary,
          fontSize = 8.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}