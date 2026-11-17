package com.kirin.bilitv.ui.featured

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kirin.bilitv.R
import com.kirin.bilitv.ui.player.PlayerIconButton
import com.kirin.bilitv.ui.player.TripleChargeRing
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import kotlin.math.abs

/**
 * vc151：精选信息层用的一排控件（主人要求「跟普通播放页几乎一样的逻辑」）。
 *
 * 只复用普通播放页的绘制件（[PlayerIconButton] / 充能圈 / 进度条 / 清晰度面板），
 * 不另造一套观感；精选之所以要独立成枚举，是因为它没有选集/UP/相关这些只有详情页才有的入口。
 */
internal enum class FeaturedControl(
  @param:DrawableRes val iconRes: Int,
  @param:StringRes val labelRes: Int,
) {
  Like(R.drawable.ic_player_like, R.string.player_control_like),
  Favorite(R.drawable.ic_player_favorite, R.string.player_triple_favorite),
  PlayPause(R.drawable.ic_player_play, R.string.player_control_play_pause),
  Quality(R.drawable.ic_player_hd, R.string.player_settings_quality),
  Danmaku(R.drawable.ic_player_subtitles, R.string.player_settings_danmaku_toggle),
  Speed(R.drawable.ic_player_speed, R.string.player_settings_speed),
}

/** 精选信息层当前把焦点放在哪儿：视频区 / 进度条 / 控件行。 */
internal enum class FeaturedFocusArea {
  Video,
  Progress,
  Control,
}

@Composable
internal fun FeaturedControlBar(
  playing: Boolean,
  liked: Boolean,
  favorited: Boolean,
  chargeProgress: Float,
  danmakuEnabled: Boolean,
  speed: Float,
  focusedControl: FeaturedControl?,
  onActivate: (FeaturedControl) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Xl),
  ) {
    FeaturedControl.entries.forEach { control ->
      val focused = focusedControl == control
      val tint = when (control) {
        FeaturedControl.Like -> if (liked) BiliColors.BiliPink else BiliColors.TextPrimary
        FeaturedControl.Favorite -> if (favorited) BiliColors.BiliPink else BiliColors.TextPrimary
        FeaturedControl.Danmaku -> if (danmakuEnabled) BiliColors.BiliPink else BiliColors.TextTertiary
        FeaturedControl.Speed -> if (abs(speed - 1f) > SpeedActiveTolerance) BiliColors.BiliPink else BiliColors.TextPrimary
        else -> BiliColors.TextPrimary
      }
      val iconRes = if (control == FeaturedControl.PlayPause && playing) {
        R.drawable.ic_player_pause
      } else {
        control.iconRes
      }
      Box(contentAlignment = Alignment.Center) {
        PlayerIconButton(
          iconRes = iconRes,
          contentDescription = stringResource(control.labelRes),
          focused = focused,
          tint = tint,
          onClick = { onActivate(control) },
        )
        if (control == FeaturedControl.Like && chargeProgress >= 0f) {
          TripleChargeRing(
            progress = chargeProgress,
            modifier = Modifier.size(BiliSizing.PlayerControlIconButtonSize),
          )
        }
      }
    }
    Spacer(modifier = Modifier.weight(1f))
    if (abs(speed - 1f) > SpeedActiveTolerance) {
      Text(
        text = formatSpeed(speed),
        color = BiliColors.BiliPink,
        fontSize = BiliTypography.PlayerSettingValue,
        fontWeight = FontWeight.Medium,
      )
    }
  }
}

private fun formatSpeed(speed: Float): String {
  val rounded = kotlin.math.round(speed * 100f) / 100f
  return if (abs(rounded - rounded.toInt().toFloat()) < 0.001f) {
    "${rounded.toInt()}.0X"
  } else {
    "${rounded}X"
  }
}

private const val SpeedActiveTolerance = 0.01f
