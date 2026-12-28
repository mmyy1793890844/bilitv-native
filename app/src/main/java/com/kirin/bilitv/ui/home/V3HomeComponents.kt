package com.kirin.bilitv.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kirin.bilitv.core.image.buildVideoThumbnailRequest
import com.kirin.bilitv.ui.theme.V3Colors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** V3 统一封面图：带 B 站 Referer 的 Coil 请求，按目标形状请求接近尺寸。 */
@Composable
internal fun V3Cover(
  url: String,
  modifier: Modifier = Modifier,
  widthPx: Int = 640,
  heightPx: Int = 360,
  contentScale: ContentScale = ContentScale.Crop,
) {
  val context = LocalContext.current
  val request = remember(context, url, widthPx, heightPx) {
    buildVideoThumbnailRequest(
      context = context,
      url = url,
      widthPx = widthPx,
      heightPx = heightPx,
    )
  }
  if (url.isBlank()) {
    Box(
      modifier = modifier.background(
        Brush.linearGradient(listOf(Color(0xFF3A2438), Color(0xFF241722))),
      ),
    )
    return
  }
  AsyncImage(
    model = request,
    contentDescription = null,
    contentScale = contentScale,
    modifier = modifier,
  )
}

/**
 * V3 通用焦点卡片：圆角玻璃底、粉边焦点环、轻微放大。
 * 用 clickable 单焦点节点 + onPreviewKeyEvent 自己消费确认键，避免 TV 上双焦点。
 */
@Composable
internal fun V3FocusSurface(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(14.dp),
  restingBg: Color = Color.Transparent,
  focusedBg: Color = Color.Transparent,
  restingBorderColor: Color = Color.Transparent,
  focusedBorderColor: Color = V3Colors.Pink,
  restingBorderWidth: Float = 1f,
  focusedBorderWidth: Float = 2f,
  focusedScale: Float = 1.025f,
  contentAlignment: Alignment = Alignment.Center,
  onClick: () -> Unit,
  onFocusChanged: (Boolean) -> Unit = {},
  content: @Composable BoxScope.() -> Unit,
) {
  var focused by remember { mutableStateOf(false) }
  val scale by animateFloatAsState(if (focused) focusedScale else 1f, label = "v3focus")
  val interactionSource = remember { MutableInteractionSource() }
  Box(
    modifier = modifier
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
      }
      .clip(shape)
      .background(if (focused) focusedBg else restingBg)
      .border(
        width = (if (focused) focusedBorderWidth else restingBorderWidth).dp,
        color = if (focused) focusedBorderColor else restingBorderColor,
        shape = shape,
      )
      .onFocusChanged { focusState ->
        focused = focusState.isFocused
        onFocusChanged(focusState.isFocused)
      }
      .onPreviewKeyEvent { event ->
        if (
          event.type == KeyEventType.KeyDown &&
          (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
        ) {
          onClick()
          true
        } else {
          false
        }
      }
      .clickable(
        interactionSource = interactionSource,
        indication = null,
        onClick = onClick,
      ),
    contentAlignment = contentAlignment,
    content = content,
  )
}

/** 左上角小胶囊标签（如 电影 / 番剧 / 大会员）。 */
@Composable
internal fun V3BadgePill(
  text: String,
  modifier: Modifier = Modifier,
  background: Color = Color(0xE6FB7299),
  color: Color = Color.White,
) {
  if (text.isBlank()) return
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(999.dp))
      .background(background)
      .padding(horizontal = 6.dp, vertical = 2.5.dp),
  ) {
    Text(
      text = text,
      color = color,
      fontSize = 8.5.sp,
      lineHeight = 10.sp,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
          )
  }
}

@Composable
internal fun V3Dot(alpha: Float = 0.45f, size: Int = 3) {
  Box(
    modifier = Modifier
      .padding(horizontal = 4.dp)
      .width(size.dp)
      .height(size.dp)
      .clip(RoundedCornerShape(999.dp))
      .background(V3Colors.TextSecondary.copy(alpha = alpha)),
  )
}

/** 播放量：12345 -> 1.2万；123456789 -> 1.2亿。 */
internal fun v3FormatCount(value: Int): String {
  return when {
    value >= 100_000_000 -> String.format(Locale.US, "%.1f亿", value / 100_000_000.0)
    value >= 10_000 -> String.format(Locale.US, "%.1f万", value / 10_000.0)
    value > 0 -> value.toString()
    else -> ""
  }
}

/** 时长：125 -> 02:05；3725 -> 1:02:05。 */
internal fun v3FormatDuration(seconds: Int): String {
  if (seconds <= 0) return ""
  val h = seconds / 3600
  val m = (seconds % 3600) / 60
  val s = seconds % 60
  return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
  else String.format(Locale.US, "%02d:%02d", m, s)
}

/** 顶部时钟：21:34 · 周日 */
@Composable
internal fun rememberV3ClockText(): String {
  var text by remember { mutableStateOf(v3NowClockText()) }
  androidx.compose.runtime.LaunchedEffect(Unit) {
    while (true) {
      text = v3NowClockText()
      kotlinx.coroutines.delay(15_000L)
    }
  }
  return text
}

private fun v3NowClockText(): String {
  val now = Date()
  val time = SimpleDateFormat("HH:mm", Locale.US).format(now)
  val week = when (Calendar.getInstance().get(Calendar.DAY_OF_WEEK)) {
    Calendar.MONDAY -> "周一"
    Calendar.TUESDAY -> "周二"
    Calendar.WEDNESDAY -> "周三"
    Calendar.THURSDAY -> "周四"
    Calendar.FRIDAY -> "周五"
    Calendar.SATURDAY -> "周六"
    else -> "周日"
  }
  return "$time · $week"
}

/** 横向进度条（继续观看卡片用）。 */
@Composable
internal fun V3ProgressBar(
  fraction: Float,
  modifier: Modifier = Modifier,
  height: Int = 3,
) {
  Box(
    modifier = modifier
      .height(height.dp)
      .clip(RoundedCornerShape(999.dp))
      .background(Color(0x40FFFFFF)),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
        .height(height.dp)
        .clip(RoundedCornerShape(999.dp))
        .background(V3Colors.Pink),
    )
  }
}

/** 3:4 竖版海报卡（动漫/影视分区）。 */
@Composable
internal fun V3PosterPlaceholder(modifier: Modifier = Modifier, text: String = "加载中") {
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(12.dp))
      .background(V3Colors.Card),
    contentAlignment = Alignment.Center,
  ) {
    Text(text = text, color = V3Colors.TextTertiary, fontSize = 10.sp)
  }
}

/** 小节标题 + 右侧说明。 */
@Composable
internal fun V3SectionHeading(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String = "",
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.Bottom,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = title,
      color = V3Colors.TextPrimary,
      fontSize = 12.sp,
      fontWeight = FontWeight.Bold,
          )
    if (subtitle.isNotBlank()) {
      Text(
        text = subtitle,
        color = V3Colors.TextTertiary,
        fontSize = 9.sp,
              )
    }
  }
}

/** 空白占位，帮助保持文件内组件与引用都被使用（无实际绘制）。 */
@Composable
private fun UnusedSpacer() {
  Spacer(modifier = Modifier.size(0.dp))
}

private fun Modifier.size(value: androidx.compose.ui.unit.Dp): Modifier =
  this.then(Modifier.width(value).height(value))