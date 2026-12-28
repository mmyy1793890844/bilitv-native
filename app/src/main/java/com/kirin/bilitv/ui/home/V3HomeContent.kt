package com.kirin.bilitv.ui.home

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.V3Colors

/** 推荐首页「为你推荐」用的 PGC 卡片条目（来自动漫/影视 PGC 首页数据）。 */
internal data class V3MixedPgcItem(
  val category: String,
  val title: String,
  val cover: String,
  val badge: String,
  val meta: String,
  val key: String,
  val onOpen: () -> Unit,
)

@Composable
internal fun V3RecommendContent(
  videos: List<VideoSummary>,
  mixedPgc: List<V3MixedPgcItem>,
  historyVideo: VideoSummary?,
  historyLoading: Boolean,
  isLoggedIn: Boolean,
  firstItemFocusRequester: FocusRequester,
  onMoveLeftToNav: () -> Boolean,
  onFocusUp: () -> Boolean,
  onPlayVideo: (VideoSummary) -> Unit,
  onContinueVideo: (VideoSummary) -> Unit,
  onRefresh: () -> Unit,
) {
  val hero = videos.firstOrNull()
  val rest = videos.drop(1)
  val mixedUgc = rest.take(4)
  // 精选给出的 20~40 条全部铺开，不再只截 8 条；「为你推荐」使用 PGC 时，UP 主视频从剩余 UGC 里取。
  val upVideos = if (mixedPgc.isNotEmpty()) rest else rest.drop(4)
  val upRows = upVideos.chunked(4)

  // Phase 2 性能改造：原 Column + verticalScroll 会一次性组合 43+ 张卡片和封面请求，
  // 2GB 电视实测 PSS 336MB / Graphics 144MB。改为 LazyColumn 行级懒组合，只组合屏幕内 2~3 行。
  LazyColumn(modifier = Modifier.fillMaxSize()) {
    item(key = "v3-rec-top") {
      // 顶部双卡：主推荐 + 继续观看
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
      ) {
        HeroBannerCard(
          video = hero,
          modifier = Modifier.weight(1.66f),
          focusRequester = firstItemFocusRequester,
          onMoveLeftToNav = onMoveLeftToNav,
          onFocusUp = onFocusUp,
          onPlay = { hero?.let(onPlayVideo) },
          onRefresh = onRefresh,
        )
        ContinueWatchingPanel(
          video = historyVideo,
          loading = historyLoading,
          isLoggedIn = isLoggedIn,
          modifier = Modifier.weight(0.9f),
          onFocusUp = onFocusUp,
          onPlay = { historyVideo?.let(onContinueVideo) },
        )
      }
      Spacer(Modifier.height(13.dp))
    }

    // 为你推荐：电影 / 纪录片 / 动画混排，4 列横版
    item(key = "v3-rec-heading") {
      V3SectionHeading(
        title = "为你推荐",
        subtitle = if (mixedPgc.isNotEmpty()) "电影、纪录片与动画混排，不再只有动漫" else "根据你的观看口味推荐",
      )
      Spacer(Modifier.height(7.dp))
    }

    val recColumns = 4
    item(key = "v3-rec-mixed") {
      if (mixedPgc.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          mixedPgc.take(recColumns).forEachIndexed { col, item ->
            V3MixedPosterCard(
              item = item,
              modifier = Modifier.weight(1f),
              moveLeftToNav = col == 0,
              onMoveLeftToNav = onMoveLeftToNav,
            )
          }
        }
      } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          mixedUgc.forEachIndexed { col, video ->
            V3UpVideoCard(
              video = video,
              modifier = Modifier.weight(1f),
              category = video.badge.ifBlank { "推荐" },
              moveLeftToNav = col == 0,
              onMoveLeftToNav = onMoveLeftToNav,
              onFocusDown = null,
              onClick = { onPlayVideo(video) },
            )
          }
        }
      }
      Spacer(Modifier.height(13.dp))
    }

    // 热门 UP 主视频：全部铺开，按 4 列排；最后一行再按 DOWN 不再落进侧栏「我的」。
    item(key = "v3-rec-up-heading") {
      V3SectionHeading(
        title = "热门 UP 主视频",
        subtitle = "共 ${upVideos.size} 条 · 生活 / 纪实 / 音乐 / 日常",
      )
      Spacer(Modifier.height(7.dp))
    }

    itemsIndexed(
      items = upRows,
      key = { rowIndex, rowItems -> "v3-rec-up-$rowIndex-${rowItems.firstOrNull()?.bvid.orEmpty()}" },
    ) { rowIndex, rowItems ->
      val isLastRow = rowIndex == upRows.lastIndex
      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        rowItems.forEachIndexed { col, video ->
          V3UpVideoCard(
            video = video,
            modifier = Modifier.weight(1f),
            category = video.badge.ifBlank { "UP 主" },
            moveLeftToNav = col == 0,
            onMoveLeftToNav = onMoveLeftToNav,
            onFocusDown = if (isLastRow) ({ true }) else null,
            onClick = { onPlayVideo(video) },
          )
        }
        repeat(recColumns - rowItems.size) {
          Spacer(Modifier.weight(1f))
        }
      }
    }

    item(key = "v3-rec-footer") {
      Text(
        text = "已加载 ${videos.size} 条推荐 · 下翻还会继续补充",
        color = V3Colors.TextTertiary,
        fontSize = 8.sp,
        modifier = Modifier.padding(top = 10.dp, bottom = 8.dp),
      )
    }
  }
}

@Composable
private fun HeroBannerCard(
  video: VideoSummary?,
  modifier: Modifier = Modifier,
  focusRequester: FocusRequester,
  onMoveLeftToNav: () -> Boolean,
  onFocusUp: () -> Boolean,
  onPlay: () -> Unit,
  onRefresh: () -> Unit,
) {
  val shape = RoundedCornerShape(18.dp)
  // 1.3.30：流畅档把首页大面积渐变改为纯色，减少 GPU 渐变着色器填充与显示列表指令。
  val flatVisuals = LocalBiliPerformancePolicy.current.lowSpecMode
  Box(
    modifier = modifier
      .height(146.dp)
      .clip(shape)
      .background(if (flatVisuals) SolidColor(Color(0xFF2A1A2A)) else Brush.linearGradient(listOf(Color(0xFF3A2135), Color(0xFF1D1220)))),
  ) {
    if (video != null) {
      V3Cover(
        url = video.pic,
        modifier = Modifier.fillMaxSize(),
        widthPx = 1100,
        heightPx = 480,
      )
    }
    if (flatVisuals) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color(0x8007060A)),
      )
    } else {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.horizontalGradient(
              0f to Color(0xF507060A),
              0.5f to Color(0xB307060A),
              0.82f to Color(0x2607060A),
              1f to Color(0x0507060A),
            ),
          ),
      )
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.verticalGradient(
              0f to Color(0x00000000),
              0.55f to Color(0x00000000),
              1f to Color(0x9907060A),
            ),
          ),
      )
    }
    Column(
      modifier = Modifier
        .align(Alignment.BottomStart)
        .padding(start = 17.dp, end = 120.dp, bottom = 12.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier
            .width(4.dp)
            .height(4.dp)
            .background(V3Colors.Pink, CircleShape),
        )
        Spacer(Modifier.width(5.dp))
        Text(
          text = "今日推荐 · 根据你的观看口味",
          color = V3Colors.PinkSoft,
          fontSize = 8.5.sp,
          fontWeight = FontWeight.Medium,
                  )
      }
      Spacer(Modifier.height(4.dp))
      Text(
        text = video?.title?.take(22) ?: "正在准备今日推荐…",
        color = V3Colors.TextPrimary,
        fontSize = 19.sp,
        fontWeight = FontWeight.Black,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
              )
      if (video != null) {
        Spacer(Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = video.ownerName.ifBlank { "哔哩哔哩" },
            color = V3Colors.TextSecondary,
            fontSize = 8.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
                      )
          V3Dot()
          Text(
            text = "${v3FormatCount(video.view)} 播放",
            color = V3Colors.TextSecondary,
            fontSize = 8.5.sp,
                      )
          if (video.duration > 0) {
            V3Dot()
            Text(
              text = v3FormatDuration(video.duration),
              color = V3Colors.TextSecondary,
              fontSize = 8.5.sp,
                          )
          }
        }
      }
      Spacer(Modifier.height(7.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        V3FocusSurface(
          modifier = Modifier
            .focusRequester(focusRequester)
            .height(29.dp)
            .onPreviewKeyEvent { event ->
              if (event.type != KeyEventType.KeyDown) false
              else when (event.key) {
                Key.DirectionLeft -> onMoveLeftToNav()
                Key.DirectionUp -> onFocusUp()
                else -> false
              }
            },
          shape = RoundedCornerShape(9.dp),
          restingBg = V3Colors.Pink,
          focusedBg = Color(0xFFFF8FB0),
          restingBorderColor = Color.Transparent,
          focusedBorderColor = Color.White,
          focusedScale = 1.05f,
          onClick = onPlay,
          accessibilityLabel = "立即播放",
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("▶", color = Color(0xFF1A0A12), fontSize = 9.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.width(5.dp))
            Text(
              text = "立即播放",
              color = Color(0xFF1A0A12),
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
                          )
          }
        }
        V3FocusSurface(
          modifier = Modifier
            .height(29.dp)
            .onPreviewKeyEvent { event ->
              if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) onFocusUp() else false
            },
          shape = RoundedCornerShape(9.dp),
          restingBg = Color(0x661C121D),
          focusedBg = Color(0x992E1E30),
          restingBorderColor = Color(0x33FFFFFF),
          focusedBorderColor = V3Colors.Pink,
          focusedScale = 1.05f,
          onClick = onRefresh,
          accessibilityLabel = "换一批",
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("↻", color = V3Colors.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(4.dp))
            Text(
              text = "换一批",
              color = V3Colors.TextPrimary,
              fontSize = 9.5.sp,
              fontWeight = FontWeight.Medium,
                          )
          }
        }
      }
    }
    // 右下轮播圆点
    Row(
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(end = 13.dp, bottom = 15.dp),
      horizontalArrangement = Arrangement.spacedBy(3.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      repeat(3) { index ->
        Box(
          modifier = Modifier
            .width(if (index == 0) 10.dp else 3.dp)
            .height(3.dp)
            .background(
              if (index == 0) V3Colors.Pink else Color(0x66FFFFFF),
              RoundedCornerShape(999.dp),
            ),
        )
      }
    }
  }
}

@Composable
private fun ContinueWatchingPanel(
  video: VideoSummary?,
  loading: Boolean,
  isLoggedIn: Boolean,
  modifier: Modifier = Modifier,
  onFocusUp: () -> Boolean,
  onPlay: () -> Unit,
) {
  val hasVideo = video != null
  val continueLabel = if (video != null) {
    "继续观看：${video.title}，上次看到 ${v3FormatDuration(video.progress)}"
  } else {
    "继续观看：暂无观看记录"
  }
  V3FocusSurface(
    modifier = modifier
      .height(146.dp)
      .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) onFocusUp() else false
      },
    shape = RoundedCornerShape(18.dp),
    restingBg = V3Colors.Panel,
    focusedBg = Color(0xE62A1B2B),
    restingBorderColor = V3Colors.PanelBorder,
    focusedBorderColor = V3Colors.Pink,
    focusedScale = 1.012f,
    onClick = { if (hasVideo) onPlay() },
    accessibilityLabel = continueLabel,
  ) {
    Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "继续观看",
          color = V3Colors.TextPrimary,
          fontSize = 10.5.sp,
          fontWeight = FontWeight.Bold,
                  )
        Spacer(Modifier.weight(1f))
        Text(
          text = if (hasVideo) "片单里查看全部" else "",
          color = V3Colors.TextTertiary,
          fontSize = 8.sp,
                  )
      }
      Spacer(Modifier.height(7.dp))
      if (video != null) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier = Modifier
              .width(126.dp)
              .aspectRatio(16f / 9f)
              .clip(RoundedCornerShape(9.dp))
              .background(Color(0xFF2A1B2B)),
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
                .background(Color(0x26000000)),
            )
            Box(
              modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 7.dp)
                .size(25.dp)
                .background(V3Colors.Pink, CircleShape),
              contentAlignment = Alignment.Center,
            ) {
              Text("▶", color = Color(0xFF1A0A12), fontSize = 9.sp, fontWeight = FontWeight.Black)
            }
            if (video.duration > 0) {
              val fraction = if (video.progress > 0) video.progress.toFloat() / video.duration else 0.04f
              V3ProgressBar(
                fraction = fraction,
                modifier = Modifier
                  .align(Alignment.BottomCenter)
                  .fillMaxWidth()
                  .padding(horizontal = 5.dp, vertical = 4.dp),
                height = 2,
              )
            }
          }
          Spacer(Modifier.width(9.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = video.title.take(16),
              color = V3Colors.TextPrimary,
              fontSize = 10.sp,
              lineHeight = 13.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
                          )
            Spacer(Modifier.height(4.dp))
            val label = buildString {
              append(video.historyPart.takeIf { it.isNotBlank() } ?: "继续看到上次位置")
            }
            Text(
              text = label,
              color = V3Colors.TextSecondary,
              fontSize = 8.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
                          )
            if (video.progress > 0 && video.duration > video.progress) {
              Spacer(Modifier.height(4.dp))
              V3ProgressBar(
                fraction = video.progress.toFloat() / video.duration,
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }
        }
        Spacer(Modifier.weight(1f))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = if (video.progress > 0) "上次看到 ${v3FormatDuration(video.progress)}" else "点击继续播放",
            color = V3Colors.TextTertiary,
            fontSize = 8.sp,
                      )
          Spacer(Modifier.weight(1f))
          Text(
            text = if (video.duration > video.progress && video.progress > 0) {
              "还剩 ${v3FormatDuration(video.duration - video.progress)}"
            } else "",
            color = V3Colors.TextTertiary,
            fontSize = 8.sp,
                      )
        }
      } else {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = when {
              loading -> "正在同步观看记录…"
              !isLoggedIn -> "登录后同步观看记录"
              else -> "还没有观看记录\n播放过的影片会出现在这里"
            },
            color = V3Colors.TextSecondary,
            fontSize = 9.sp,
            lineHeight = 14.sp,
                      )
        }
      }
    }
  }
}

@Composable
private fun V3MixedPosterCard(
  item: V3MixedPgcItem,
  modifier: Modifier = Modifier,
  moveLeftToNav: Boolean,
  onMoveLeftToNav: () -> Boolean,
) {
  val isScore = item.meta.trim().matches(Regex("^\\d+(\\.\\d+)?$"))
  val flatVisuals = LocalBiliPerformancePolicy.current.lowSpecMode
  V3FocusSurface(
    modifier = modifier
      .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft && moveLeftToNav) {
          onMoveLeftToNav()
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
    onClick = item.onOpen,
    accessibilityLabel = item.title + "，" + item.category + if (isScore) "，评分 ${item.meta}" else "",
  ) {
    Column {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(16f / 9.2f),
      ) {
        V3Cover(
          url = item.cover,
          modifier = Modifier.fillMaxSize(),
          widthPx = 480,
          heightPx = 270,
        )
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              if (flatVisuals) {
                SolidColor(Color(0x80000000))
              } else {
                Brush.verticalGradient(
                  0f to Color(0x00000000),
                  0.55f to Color(0x00000000),
                  1f to Color(0xCC000000),
                )
              },
            ),
        )
        V3BadgePill(
          text = item.category,
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(6.dp),
          background = Color(0xE6FB7299),
        )
        if (isScore) {
          Text(
            text = item.meta,
            modifier = Modifier
              .align(Alignment.BottomStart)
              .padding(start = 7.dp, bottom = 5.dp),
            color = V3Colors.Gold,
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic,
                      )
        }
        if (item.badge.isNotBlank() && item.badge != item.category) {
          V3BadgePill(
            text = item.badge,
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(6.dp),
            background = Color(0xCC000000),
          )
        }
      }
      Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
        Text(
          text = item.title,
          color = V3Colors.TextPrimary,
          fontSize = 10.sp,
          lineHeight = 12.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
                  )
        Spacer(Modifier.height(2.dp))
        Text(
          text = "${item.category} · ${if (item.badge.isNotBlank() && item.badge != item.category) item.badge else "精选片单"}" +
            if (isScore) " · 评分 ${item.meta}" else "",
          color = V3Colors.TextTertiary,
          fontSize = 8.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
                  )
      }
    }
  }
}

@Composable
private fun V3UpVideoCard(
  video: VideoSummary,
  modifier: Modifier = Modifier,
  category: String,
  moveLeftToNav: Boolean,
  onMoveLeftToNav: () -> Boolean,
  onFocusDown: (() -> Boolean)?,
  onClick: () -> Unit,
) {
  val flatVisuals = LocalBiliPerformancePolicy.current.lowSpecMode
  V3FocusSurface(
    modifier = modifier
      .onPreviewKeyEvent { event ->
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
    restingBg = Color(0x991C121D),
    focusedBg = V3Colors.CardFocused,
    restingBorderColor = Color(0x1AFFFFFF),
    focusedBorderColor = V3Colors.Pink,
    focusedScale = 1.03f,
    onClick = onClick,
    accessibilityLabel = "${video.title}，${video.ownerName.ifBlank { "哔哩哔哩 UP 主" }}，${v3FormatCount(video.view)} 次观看",
  ) {
    Column {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(16f / 8.6f),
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
              if (flatVisuals) {
                SolidColor(Color(0x66000000))
              } else {
                Brush.verticalGradient(
                  0f to Color(0x33000000),
                  0.6f to Color(0x00000000),
                  1f to Color(0xB3000000),
                )
              },
            ),
        )
        V3BadgePill(
          text = category,
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(6.dp),
          background = Color(0x99000000),
        )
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

@Composable
internal fun V3HotContent(
  videos: List<VideoSummary>,
  firstItemFocusRequester: FocusRequester,
  onMoveLeftToNav: () -> Boolean,
  onFocusUp: () -> Boolean,
  onPlayVideo: (VideoSummary) -> Unit,
  onRefresh: () -> Unit,
) {
  val ranked = videos
  val rankedRows = ranked.chunked(3)
  val refreshFocusRequester = remember { FocusRequester() }
  // Phase 2 性能改造：60 条热门一次全量组合 → LazyColumn 行级懒组合（仅组合可见 2~3 行）。
  LazyColumn(modifier = Modifier.fillMaxSize()) {
    item(key = "v3-hot-summary") {
    // 全站热门摘要条
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(64.dp)
        .background(
          Brush.horizontalGradient(
            listOf(Color(0xFF3A2136), Color(0xFF261728), Color(0xFF1D1220)),
          ),
          RoundedCornerShape(18.dp),
        ),
    ) {
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(34.dp)
            .background(Color(0x33FB7299), RoundedCornerShape(11.dp)),
          contentAlignment = Alignment.Center,
        ) {
          Text("★", color = V3Colors.Pink, fontSize = 15.sp)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "全站热门",
            color = V3Colors.TextPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Black,
                      )
          Spacer(Modifier.height(2.dp))
          Text(
            text = "按全站播放、弹幕与互动排序，点刷新可换一批",
            color = V3Colors.TextSecondary,
            fontSize = 8.5.sp,
                      )
        }
        Column(horizontalAlignment = Alignment.End) {
          Text(
            text = "${videos.size.coerceAtLeast(1)} 条热榜",
            color = V3Colors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
                      )
          Text(
            text = "已加载完整榜单",
            color = V3Colors.TextTertiary,
            fontSize = 8.sp,
                      )
        }
        Spacer(Modifier.width(12.dp))
        V3FocusSurface(
          modifier = Modifier
            .focusRequester(refreshFocusRequester)
            .height(28.dp)
            .onPreviewKeyEvent { event ->
              if (event.type != KeyEventType.KeyDown) false
              else when (event.key) {
                Key.DirectionLeft -> onMoveLeftToNav()
                Key.DirectionUp -> onFocusUp()
                else -> false
              }
            },
          shape = RoundedCornerShape(9.dp),
          restingBg = Color(0x26FFFFFF),
          focusedBg = Color(0x4DFB7299),
          restingBorderColor = Color(0x33FFFFFF),
          focusedBorderColor = V3Colors.Pink,
          focusedScale = 1.05f,
          onClick = onRefresh,
          accessibilityLabel = "刷新热门",
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("⟳", color = V3Colors.TextPrimary, fontSize = 10.sp)
            Spacer(Modifier.width(4.dp))
            Text(
              text = "刷新热门",
              color = V3Colors.TextPrimary,
              fontSize = 9.sp,
              fontWeight = FontWeight.Medium,
                          )
          }
        }
      }
    }
    }
    item(key = "v3-hot-heading") {
    Spacer(Modifier.height(11.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.Bottom,
    ) {
      V3SectionHeading(
        title = "正在流行",
        subtitle = "真实热门视频榜单",
        modifier = Modifier.weight(1f),
      )
      Text(
        text = "排名 01 - ${ranked.size.coerceAtLeast(1).toString().padStart(2, '0')}",
        color = V3Colors.TextTertiary,
        fontSize = 8.5.sp,
              )
    }
    Spacer(Modifier.height(7.dp))
    }

    itemsIndexed(
      items = rankedRows,
      key = { rowIndex, rowItems -> "v3-hot-row-$rowIndex-${rowItems.firstOrNull()?.bvid.orEmpty()}" },
    ) { rowIndex, rowItems ->
      val isLastRow = rowIndex == rankedRows.lastIndex
      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
      ) {
        rowItems.forEachIndexed { col, video ->
          val rank = rowIndex * 3 + col + 1
          val focusUpAction: (() -> Boolean)? = if (rowIndex == 0) {
            ({ runCatching { refreshFocusRequester.requestFocus() }.isSuccess })
          } else {
            null
          }
          val focusDownAction: (() -> Boolean)? = if (isLastRow) ({ true }) else null
          V3HotRankCard(
            rank = rank,
            video = video,
            modifier = Modifier.weight(1f),
            focusRequester = if (rank == 1) firstItemFocusRequester else null,
            moveLeftToNav = col == 0,
            onMoveLeftToNav = onMoveLeftToNav,
            onFocusUp = focusUpAction,
            onFocusDown = focusDownAction,
            onClick = { onPlayVideo(video) },
          )
        }
        repeat(3 - rowItems.size) {
          Spacer(Modifier.weight(1f))
        }
      }
    }

    item(key = "v3-hot-footer") {
      Text(
        text = "已显示 ${ranked.size} 条热门 · 下翻到末尾仍停留本页，不会跳到侧栏",
        color = V3Colors.TextTertiary,
        fontSize = 8.sp,
        modifier = Modifier.padding(top = 10.dp, bottom = 8.dp),
      )
    }
  }
}

@Composable
private fun V3HotRankCard(
  rank: Int,
  video: VideoSummary,
  modifier: Modifier = Modifier,
  focusRequester: FocusRequester?,
  moveLeftToNav: Boolean,
  onMoveLeftToNav: () -> Boolean,
  onFocusUp: (() -> Boolean)?,
  onFocusDown: (() -> Boolean)?,
  onClick: () -> Unit,
) {
  val flatVisuals = LocalBiliPerformancePolicy.current.lowSpecMode
  V3FocusSurface(
    modifier = modifier
      .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
      .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown) {
          when (event.key) {
            Key.DirectionLeft -> if (moveLeftToNav) onMoveLeftToNav() else false
            Key.DirectionUp -> onFocusUp?.invoke() ?: false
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
    focusedScale = 1.025f,
    onClick = onClick,
    accessibilityLabel = "第 ${rank} 名，${video.title}，${video.ownerName.ifBlank { "哔哩哔哩 UP 主" }}，${v3FormatCount(video.view)} 次观看",
  ) {
    Column {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(16f / 8.2f),
      ) {
        V3Cover(
          url = video.pic,
          modifier = Modifier.fillMaxSize(),
          widthPx = 560,
          heightPx = 320,
        )
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              if (flatVisuals) {
                SolidColor(Color(0x66000000))
              } else {
                Brush.verticalGradient(
                  0f to Color(0x22000000),
                  0.55f to Color(0x00000000),
                  1f to Color(0xCC000000),
                )
              },
            ),
        )
        if (video.badge.isNotBlank()) {
          V3BadgePill(
            text = video.badge,
            modifier = Modifier
              .align(Alignment.TopStart)
              .padding(7.dp),
            background = Color(0x99000000),
          )
        }
        Text(
          text = rank.toString().padStart(2, '0'),
          modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(start = 8.dp, bottom = 1.dp),
          color = Color.White,
          fontSize = 23.sp,
          fontWeight = FontWeight.Black,
          fontStyle = FontStyle.Italic,
        )
        if (video.duration > 0) {
          V3BadgePill(
            text = v3FormatDuration(video.duration),
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(7.dp),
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
