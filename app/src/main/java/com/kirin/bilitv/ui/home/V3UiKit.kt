package com.kirin.bilitv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kirin.bilitv.ui.theme.V3Colors

/** V3 通用玻璃面板：深色粉紫底、细白描边、19px→13dp 圆角。 */
@Composable
internal fun V3Panel(
  modifier: Modifier = Modifier,
  paddingHorizontal: Int = 12,
  paddingVertical: Int = 11,
  content: @Composable ColumnScope.() -> Unit,
) {
  val shape = RoundedCornerShape(14.dp)
  Column(
    modifier = modifier
      .background(V3Colors.Panel, shape)
      .border(1.dp, Color(0x14FFFFFF), shape)
      .padding(horizontal = paddingHorizontal.dp, vertical = paddingVertical.dp),
    content = content,
  )
}

/** V3 主按钮 / 次按钮。primary 为粉橙渐变实心按钮，ghost 为深色玻璃描边按钮。 */
@Composable
internal fun V3PillButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  primary: Boolean = false,
  danger: Boolean = false,
  small: Boolean = false,
  onLeftEdge: (() -> Boolean)? = null,
) {
  val shape = RoundedCornerShape(if (small) 8.dp else 11.dp)
  val height = if (small) 25.dp else 32.dp
  V3FocusSurface(
    modifier = modifier
      .height(height)
      .then(
        if (onLeftEdge != null) {
          Modifier.onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
              onLeftEdge()
            } else {
              false
            }
          }
        } else {
          Modifier
        },
      ),
    shape = shape,
    restingBg = if (primary) Color.Transparent else Color(0x1FFFFFFF),
    focusedBg = if (primary) Color.Transparent else Color(0x40FB7299),
    restingBorderColor = if (primary) Color.Transparent else Color(0x26FFFFFF),
    focusedBorderColor = V3Colors.Pink,
    restingBorderWidth = 1f,
    focusedBorderWidth = 2f,
    focusedScale = 1.04f,
    onClick = onClick,
  ) {
    if (primary) {
      Box(
        modifier = Modifier
          .matchParentSize()
          .background(Brush.linearGradient(listOf(Color(0xFFFF8EB2), V3Colors.Pink)), shape),
      )
    }
    Row(
      modifier = Modifier
        .height(height)
        .padding(horizontal = if (small) 9.dp else 13.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      Text(
        text = text,
        color = when {
          primary -> Color(0xFF2A0B15)
          danger -> Color(0xFFFF9DAD)
          else -> V3Colors.TextPrimary
        },
        fontSize = if (small) 8.sp else 9.5.sp,
        lineHeight = if (small) 8.sp else 9.5.sp,
        fontWeight = if (primary) FontWeight.ExtraBold else FontWeight.Bold,
        maxLines = 1,
      )
    }
  }
}

/** V3 标签胶囊（可聚焦）：用于搜索历史/热搜/筛选项/设置选项。 */
@Composable
internal fun V3Chip(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  selected: Boolean = false,
  leading: (@Composable () -> Unit)? = null,
) {
  val shape = RoundedCornerShape(8.dp)
  V3FocusSurface(
    modifier = modifier,
    shape = shape,
    restingBg = if (selected) Color(0x33FB7299) else Color(0x0CFFFFFF),
    focusedBg = Color(0x40FB7299),
    restingBorderColor = if (selected) Color(0x7AFB7299) else Color(0x1FFFFFFF),
    focusedBorderColor = V3Colors.Pink,
    restingBorderWidth = 1f,
    focusedBorderWidth = 2f,
    focusedScale = 1.04f,
    onClick = onClick,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      if (leading != null) leading()
      Text(
        text = text,
        color = if (selected) Color(0xFFFFB0CA) else Color(0xFFEBE2E8),
        fontSize = 8.5.sp,
        lineHeight = 8.5.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        maxLines = 1,
      )
    }
  }
}

/** V3 选项卡片（设置右侧详情用）：标题 + 描述，选中时粉边。 */
@Composable
internal fun V3OptionCard(
  title: String,
  description: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  swatchGradient: Brush? = null,
) {
  val shape = RoundedCornerShape(11.dp)
  V3FocusSurface(
    modifier = modifier,
    shape = shape,
    restingBg = if (selected) Color(0x24FB7299) else Color(0x0AFFFFFF),
    focusedBg = if (selected) Color(0x30FB7299) else Color(0x1FFB7299),
    restingBorderColor = if (selected) Color(0xD1FB7299) else Color(0x1CFFFFFF),
    focusedBorderColor = V3Colors.Pink,
    restingBorderWidth = 1f,
    focusedBorderWidth = 2f,
    focusedScale = 1.03f,
    onClick = onClick,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 9.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      if (swatchGradient != null) {
        Box(
          modifier = Modifier
            .height(18.dp)
            .fillMaxWidth(0.36f)
            .background(swatchGradient, RoundedCornerShape(6.dp))
            .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(6.dp)),
        )
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = title,
          color = V3Colors.TextPrimary,
          fontSize = 9.sp,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
          maxLines = 1,
        )
        if (selected) {
          Text(text = "✓", color = V3Colors.PinkSoft, fontSize = 9.sp, fontWeight = FontWeight.Black)
        }
      }
      Text(
        text = description,
        color = V3Colors.TextTertiary,
        fontSize = 7.5.sp,
        lineHeight = 10.sp,
        maxLines = 2,
      )
    }
  }
}

/** V3 顶栏右侧时钟文字：固定 82dp 宽、右对齐，保证各页右边缘与左起点都稳定。 */
@Composable
internal fun V3ClockLabel(modifier: Modifier = Modifier) {
  Text(
    text = rememberV3ClockText(),
    modifier = modifier.width(82.dp),
    color = Color(0xFFB8AAB7),
    fontSize = 8.5.sp,
    lineHeight = 11.sp,
    fontWeight = FontWeight.Medium,
    textAlign = TextAlign.End,
    maxLines = 1,
  )
}