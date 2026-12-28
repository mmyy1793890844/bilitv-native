package com.kirin.bilitv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kirin.bilitv.core.model.HomeSection
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.pgc.PgcCardItem
import com.kirin.bilitv.core.pgc.PgcRowType
import com.kirin.bilitv.core.pgc.pgcRows
import com.kirin.bilitv.ui.theme.V3Colors

private data class V3PgcEntry(
  val row: PgcRowType,
  val item: PgcCardItem,
)

private fun PgcRowType.v3Label(): String = when (this) {
  PgcRowType.Anime -> "番剧"
  PgcRowType.Guochuang -> "国创"
  PgcRowType.Manju -> "漫剧"
  PgcRowType.ShortPlay -> "短剧"
  PgcRowType.Movie -> "电影"
  PgcRowType.Tv -> "电视剧"
  PgcRowType.Documentary -> "纪录片"
  PgcRowType.Variety -> "综艺"
}

/**
 * UI v3 动漫 / 影视分区：顶部大图 Hero + 过滤胶囊 + 3:4 竖版海报 6 列网格。
 * 数据仍走原 [PgcHomeViewModel]，打开卡片仍走 openItem（含多版本/短剧解析）。
 */
@Composable
internal fun V3PgcSectionScreen(
  section: HomeSection,
  viewModel: PgcHomeViewModel,
  contentFocusRequester: FocusRequester,
  requestInitialFocus: Boolean,
  onInitialFocusRequested: () -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onFocusUp: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
) {
  val baseRows = section.pgcRows ?: return
  val allStates by viewModel.states.collectAsState()
  val sectionState = allStates[section.key]
  val rowStates = sectionState?.rowStates ?: baseRows.associateWith { PgcRowState.Loading }

  LaunchedEffect(section, viewModel) {
    viewModel.ensureLoaded(section)
  }
  LaunchedEffect(requestInitialFocus) {
    if (requestInitialFocus) {
      runCatching { contentFocusRequester.requestFocus() }
      onInitialFocusRequested()
    }
  }

  // 空行（如漫剧两次搜索都空）隐藏；仍在 Loading 的行保留。
  val visibleRows = baseRows.filterNot { row ->
    rowStates[row] is PgcRowState.Empty
  }
  var selectedRowName by remember(section.key) { mutableStateOf<String?>(null) }
  val selectedRow = visibleRows.firstOrNull { it.name == selectedRowName }

  val entries = visibleRows.flatMap { row ->
    val state = rowStates[row] as? PgcRowState.Ready
    state?.items.orEmpty().map { item -> V3PgcEntry(row, item) }
  }.distinctBy { entry -> entry.item.key }

  val filtered = if (selectedRow == null) entries else entries.filter { it.row == selectedRow }
  val heroEntry = filtered.firstOrNull() ?: entries.firstOrNull()
  val isLoading = entries.isEmpty() && visibleRows.any { rowStates[it] is PgcRowState.Loading }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState()),
  ) {
    PgcHero(
      section = section,
      hero = heroEntry,
      focusRequester = contentFocusRequester,
      onMoveLeftToNav = onMoveLeftToNav,
      onFocusUp = onFocusUp,
      onOpen = {
        val target = heroEntry?.item
        if (target != null) {
          viewModel.openItem(section, target) { video -> onVideoSelected(video) }
        }
      },
    )
    Spacer(Modifier.height(10.dp))

    // 过滤胶囊行
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      PgcFilterChip(
        label = "全部",
        selected = selectedRow == null,
        onClick = { selectedRowName = null },
        onFocusUp = onFocusUp,
        onMoveLeft = onMoveLeftToNav,
      )
      visibleRows.forEach { row ->
        Spacer(Modifier.width(7.dp))
        PgcFilterChip(
          label = row.v3Label(),
          selected = selectedRow == row,
          onClick = { selectedRowName = row.name },
          onFocusUp = onFocusUp,
        )
      }
      Spacer(Modifier.weight(1f))
      Text(
        text = "${filtered.size} 部精选内容",
        color = V3Colors.TextTertiary,
        fontSize = 9.sp,
              )
    }
    Spacer(Modifier.height(10.dp))

    when {
      isLoading -> {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(220.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text("正在加载精选内容…", color = V3Colors.TextSecondary, fontSize = 12.sp)
        }
      }
      filtered.isEmpty() -> {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(220.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text("这个分类暂时没有内容", color = V3Colors.TextSecondary, fontSize = 12.sp)
        }
      }
      else -> {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
          val gap: Dp = 8.dp
          val cardWidth = (maxWidth - gap * 5) / 6
          val posterRows = filtered.chunked(6)
          Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            posterRows.forEachIndexed { rowIndex, rowItems ->
              val isLastRow = rowIndex == posterRows.lastIndex
              Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                rowItems.forEachIndexed { colIndex, entry ->
                  PgcPosterCard(
                    entry = entry,
                    width = cardWidth,
                    moveLeftToNav = colIndex == 0,
                    moveUpToHeader = rowIndex == 0,
                    endOfList = isLastRow,
                    onMoveLeftToNav = onMoveLeftToNav,
                    onFocusUp = onFocusUp,
                    onClick = {
                      viewModel.openItem(section, entry.item) { video -> onVideoSelected(video) }
                    },
                  )
                }
              }
            }
          }
        }
      }
    }
    Spacer(Modifier.height(18.dp))
  }
}

@Composable
private fun PgcHero(
  section: HomeSection,
  hero: V3PgcEntry?,
  focusRequester: FocusRequester,
  onMoveLeftToNav: () -> Boolean,
  onFocusUp: () -> Boolean,
  onOpen: () -> Unit,
) {
  val isMovie = section == HomeSection.Movie
  val shape = RoundedCornerShape(20.dp)
  val eyebrow = if (isMovie) "影视 · 电影 / 电视剧 / 纪录片 / 综艺" else "动漫 · 番剧 / 国创 / 漫剧 / 短剧"
  val title = if (isMovie) "不止电影，好故事都在这里" else "追番看国创，名场面都在这里"
  val subtitle = if (isMovie) {
    "真人电影、家庭生活、自然纪实与华语剧场 · 默认最高画质"
  } else {
    "热门番剧、国创、漫剧与短剧 · 默认最高画质"
  }
  val buttonText = hero?.let { "探索《${it.item.title.take(10)}》" } ?: "探索精选"

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(128.dp)
      .clip(shape)
      .background(Brush.linearGradient(listOf(Color(0xFF3B2136), Color(0xFF1F1322)))),
  ) {
    if (hero != null) {
      V3Cover(
        url = hero.item.cover,
        modifier = Modifier.fillMaxSize(),
        widthPx = 1100,
        heightPx = 420,
      )
    }
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.horizontalGradient(
            0f to Color(0xF207060A),
            0.45f to Color(0xB307060A),
            0.78f to Color(0x3307060A),
            1f to Color(0x0D07060A),
          ),
        ),
    )
    Column(
      modifier = Modifier
        .align(Alignment.CenterStart)
        .padding(start = 22.dp, top = 14.dp, bottom = 14.dp),
      verticalArrangement = Arrangement.Center,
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
        Text(
          text = eyebrow,
          color = V3Colors.TextSecondary,
          fontSize = 8.5.sp,
          fontWeight = FontWeight.Medium,
                  )
      }
      Spacer(Modifier.height(5.dp))
      Text(
        text = title,
        color = V3Colors.TextPrimary,
        fontSize = 21.sp,
        fontWeight = FontWeight.Black,
              )
      Spacer(Modifier.height(3.dp))
      Text(
        text = subtitle,
        color = V3Colors.TextSecondary,
        fontSize = 9.sp,
              )
      Spacer(Modifier.height(9.dp))
      V3FocusSurface(
        modifier = Modifier
          .focusRequester(focusRequester)
          .height(31.dp)
          .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) false
            else when (event.key) {
              Key.DirectionLeft -> onMoveLeftToNav()
              Key.DirectionUp -> onFocusUp()
              else -> false
            }
          },
        shape = RoundedCornerShape(10.dp),
        restingBg = V3Colors.Pink,
        focusedBg = Color(0xFFFF8FB0),
        restingBorderColor = Color.Transparent,
        focusedBorderColor = Color.White,
        focusedScale = 1.04f,
        onClick = onOpen,
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 13.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier = Modifier
              .width(0.dp)
              .height(0.dp),
          )
          Text(
            text = "▶",
            color = Color(0xFF1A0A12),
            fontSize = 9.sp,
            fontWeight = FontWeight.Black,
          )
          Spacer(Modifier.width(6.dp))
          Text(
            text = buttonText,
            color = Color(0xFF1A0A12),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
                      )
        }
      }
    }
  }
}

@Composable
private fun PgcFilterChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  onFocusUp: (() -> Boolean)? = null,
  onMoveLeft: (() -> Boolean)? = null,
) {
  V3FocusSurface(
    modifier = Modifier
      .height(26.dp)
      .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) false
        else when (event.key) {
          Key.DirectionUp -> onFocusUp?.invoke() ?: false
          Key.DirectionLeft -> onMoveLeft?.invoke() ?: false
          else -> false
        }
      },
    shape = RoundedCornerShape(999.dp),
    restingBg = if (selected) V3Colors.Pink else V3Colors.Chip,
    focusedBg = if (selected) Color(0xFFFF8FB0) else Color(0x40FFFFFF),
    restingBorderColor = Color(0x1FFFFFFF),
    focusedBorderColor = Color.White,
    focusedScale = 1.05f,
    onClick = onClick,
  ) {
    Box(
      modifier = Modifier.padding(horizontal = 11.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = label,
        color = if (selected) Color(0xFF1A0A12) else V3Colors.TextPrimary,
        fontSize = 9.5.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        maxLines = 1,
              )
    }
  }
}

@Composable
private fun PgcPosterCard(
  entry: V3PgcEntry,
  width: Dp,
  moveLeftToNav: Boolean,
  moveUpToHeader: Boolean,
  endOfList: Boolean = false,
  onMoveLeftToNav: () -> Boolean,
  onFocusUp: () -> Boolean,
  onClick: () -> Unit,
) {
  val item = entry.item
  val category = entry.row.v3Label()
  val meta = item.meta.trim()
  val isScore = meta.matches(Regex("^\\d+(\\.\\d+)?$"))
  Column(modifier = Modifier.width(width)) {
    V3FocusSurface(
      modifier = Modifier
        .fillMaxWidth()
        .aspectRatio(0.75f)
        .onPreviewKeyEvent { event ->
          if (event.type != KeyEventType.KeyDown) false
          else when (event.key) {
            Key.DirectionLeft -> if (moveLeftToNav) onMoveLeftToNav() else false
            Key.DirectionUp -> if (moveUpToHeader) onFocusUp() else false
            Key.DirectionDown -> if (endOfList) true else false
            else -> false
          }
        },
      shape = RoundedCornerShape(12.dp),
      restingBg = V3Colors.Card,
      focusedBg = V3Colors.CardFocused,
      restingBorderColor = Color(0x1AFFFFFF),
      focusedBorderColor = V3Colors.Pink,
      focusedScale = 1.04f,
      onClick = onClick,
    ) {
      V3Cover(
        url = item.cover,
        modifier = Modifier.fillMaxSize(),
        widthPx = 360,
        heightPx = 480,
      )
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.verticalGradient(
              0f to Color(0x00000000),
              0.55f to Color(0x00000000),
              1f to Color(0xD9000000),
            ),
          ),
      )
      V3BadgePill(
        text = category,
        modifier = Modifier
          .align(Alignment.TopStart)
          .padding(6.dp),
        background = Color(0xE6FB7299),
        color = Color.White,
      )
      if (item.badge.isNotBlank() && item.badge != category) {
        V3BadgePill(
          text = item.badge,
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(6.dp),
          background = Color(0xB3000000),
          color = Color(0xFFF6F1F5),
        )
      }
      if (isScore) {
        Text(
          text = meta,
          modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(start = 7.dp, bottom = 5.dp),
          color = V3Colors.Gold,
          fontSize = 10.5.sp,
          fontWeight = FontWeight.Black,
          fontStyle = FontStyle.Italic,
                  )
      }
    }
    Spacer(Modifier.height(5.dp))
    Text(
      text = item.title,
      color = V3Colors.TextPrimary,
      fontSize = 10.5.sp,
      lineHeight = 13.sp,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
          )
    Spacer(Modifier.height(2.dp))
    Text(
      text = "$category · ${if (item.badge.isNotBlank() && item.badge != category) item.badge else "哔哩哔哩"}" +
        if (isScore) " · 评分 $meta" else "",
      color = V3Colors.TextTertiary,
      fontSize = 8.sp,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
          )
  }
}