package com.kirin.bilitv.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kirin.bilitv.core.image.buildVideoThumbnailRequest
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.V3Colors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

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
  val policy = LocalBiliPerformancePolicy.current
  // Phase 2 性能改造：V3 首页原先把 1100×480 / 560×320 的大图全部一次性请求，
  // 在 2GB 电视上 Graphics 峰值到 144MB。这里统一按效果档位收紧：
  // - 流畅优先：普通卡片 320×180（档位配额），Hero 保留 640 宽避免大图糊成马赛克；
  // - 受限/均衡：沿用调用方尺寸，但使用档位给出的 RGB565 配置。
  val effectiveWidth: Int
  val effectiveHeight: Int
  if (policy.lowSpecMode) {
    val capWidth = if (widthPx > 800) 640 else policy.videoThumbnailWidthPx
    effectiveWidth = widthPx.coerceAtMost(capWidth)
    val ratio = heightPx.toFloat() / widthPx.coerceAtLeast(1).toFloat()
    effectiveHeight = (effectiveWidth * ratio).roundToInt().coerceAtLeast(90)
  } else {
    effectiveWidth = widthPx
    effectiveHeight = heightPx
  }
  val allowRgb565 = policy.videoThumbnailRgb565Enabled
  val request = remember(context, url, effectiveWidth, effectiveHeight, allowRgb565) {
    buildVideoThumbnailRequest(
      context = context,
      url = url,
      widthPx = effectiveWidth,
      heightPx = effectiveHeight,
      allowRgb565 = allowRgb565,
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
  // 1.3.27：把整张卡片折叠为一个无障碍语义节点（单一朗读文本），避免系统无障碍服务在每次焦点移动时
  // 遍历卡片内 5~8 个文本/标签节点并反复计算 bounds；传 null 保持原行为。
  accessibilityLabel: String? = null,
  onFocusChanged: (Boolean) -> Unit = {},
  content: @Composable BoxScope.() -> Unit,
) {
  val focusState = remember { mutableStateOf(false) }
  val performancePolicy = LocalBiliPerformancePolicy.current
  // 流畅档关闭缩放动画与大图层动画，只保留边框/底色切换；均衡/精致档维持原动效。
  val animateScale = performancePolicy.motionEnabled && performancePolicy.focusShadowEnabled
  // 1.3.21：焦点变化只驱动绘制/图层阶段，不再写入组合期状态，避免整张卡片（含封面/文字）
  // 因焦点移动而重组；缩放动画也改由 Animatable 在图层阶段读取，不触发重组。
  val scale = remember { Animatable(1f) }
  LaunchedEffect(animateScale, focusedScale) {
    if (animateScale) {
      snapshotFlow { focusState.value }.collect { isFocused ->
        scale.animateTo(
          targetValue = if (isFocused) focusedScale else 1f,
          animationSpec = tween(durationMillis = 140),
        )
      }
    }
  }
  val interactionSource = remember { MutableInteractionSource() }
  // 1.3.24：只在需要缩放动画（均衡/精致档）时才隔离图层；
  // 流畅档没有缩放，独立 RenderNode 只会增加 GPU 离屏合成与显存带宽，
  // 实测反而把焦点移动帧耗时从 ~51ms 拉高到 ~65ms，因此回退为共享显示列表。
  val motionModifier = if (animateScale) {
    Modifier.graphicsLayer {
      scaleX = scale.value
      scaleY = scale.value
    }
  } else {
    Modifier
  }
  Box(
    modifier = modifier
      .then(motionModifier)
      // 1.3.25：不再用 Modifier.clip(shape)（它会给每张卡片创建一个独立 GraphicsLayer/RenderNode），
      // 改为在同一个绘制阶段用 Canvas clipPath 裁圆角；焦点变化仍然只改绘制属性、不重组。
      .drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val outlinePath = Path().also { it.addOutline(outline) }
        onDrawWithContent {
          val isFocused = focusState.value
          val contentScope = this
          clipPath(outlinePath) {
            drawRect(if (isFocused) focusedBg else restingBg)
            contentScope.drawContent()
          }
          val borderWidth = (if (isFocused) focusedBorderWidth else restingBorderWidth).dp.toPx()
          val borderColor = if (isFocused) focusedBorderColor else restingBorderColor
          if (borderWidth > 0f) {
            drawPath(outlinePath, borderColor, style = Stroke(width = borderWidth))
          }
        }
      }
      .onFocusChanged { focusStateValue ->
        focusState.value = focusStateValue.isFocused
        onFocusChanged(focusStateValue.isFocused)
      }
      .onPreviewKeyEvent { event ->
        if (
          event.type == KeyEventType.KeyDown &&
          event.nativeKeyEvent.repeatCount == 0 &&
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
      )
      .then(
        if (accessibilityLabel != null) {
          Modifier.clearAndSetSemantics { contentDescription = accessibilityLabel }
        } else {
          Modifier
        },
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
      .background(background, RoundedCornerShape(999.dp))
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
      .background(V3Colors.TextSecondary.copy(alpha = alpha), RoundedCornerShape(999.dp)),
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
      .background(Color(0x40FFFFFF), RoundedCornerShape(999.dp)),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
        .height(height.dp)
        .background(V3Colors.Pink, RoundedCornerShape(999.dp)),
    )
  }
}

/** 3:4 竖版海报卡（动漫/影视分区）。 */
@Composable
internal fun V3PosterPlaceholder(modifier: Modifier = Modifier, text: String = "加载中") {
  Box(
    modifier = modifier
      .background(V3Colors.Card, RoundedCornerShape(12.dp)),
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

