package com.kirin.bilitv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliTypography

/**
 * 播放页按键提示（精选与普通播放共用同一组件、同一字号和间距）。
 *
 * [floating] 用于控件层收起时的首次进入提示：一层克制的深灰胶囊（#1F1F1F，非纯黑），
 * 保证亮画面下文字对比度仍 ≥4.5:1；信息层内则直接压字，不再叠底板。
 */
@Composable
internal fun PlayerKeyHint(
  text: String,
  modifier: Modifier = Modifier,
  floating: Boolean = false,
) {
  val textStyle = androidx.compose.ui.text.TextStyle(
    color = BiliColors.TextSecondary,
    fontSize = BiliTypography.PlayerStatus,
    fontWeight = FontWeight.Medium,
  )
  if (floating) {
    val shape = RoundedCornerShape(BiliRadius.Pill)
    Row(
      modifier = modifier
        .clip(shape)
        .background(BiliColors.PlayerHintSurface, shape)
        .padding(
          horizontal = BiliSizing.PlayerHintHorizontalPadding,
          vertical = BiliSizing.PlayerHintVerticalPadding,
        ),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(text = text, style = textStyle, maxLines = 1)
    }
  } else {
    Text(modifier = modifier, text = text, style = textStyle, maxLines = 1)
  }
}
