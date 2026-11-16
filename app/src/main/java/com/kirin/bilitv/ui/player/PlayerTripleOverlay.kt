package com.kirin.bilitv.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kirin.bilitv.R
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography

/**
 * vc149 三连浮层：结果提示 + 三连菜单。
 *
 * 菜单不参与 Compose 焦点系统——它是控制栏里「点赞键」的延伸，
 * 焦点位置由 [PlayerTripleActions.menuIndex] 驱动，方向键与确认键在 PlayerScreen 里统一分发。
 */
@Composable
internal fun BoxScope.PlayerTripleOverlay(actions: PlayerTripleActions) {
  actions.notice?.let { notice ->
    Text(
      text = stringResource(notice.textRes, *notice.args.toTypedArray()),
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.PlayerMeta,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = BiliSizing.PlayerBottomGradientHeight)
        .clip(RoundedCornerShape(BiliRadius.Panel))
        .background(BiliColors.PlayerPanel)
        .padding(horizontal = BiliSpacing.Lg, vertical = BiliSpacing.Sm),
    )
  }
  if (actions.menuVisible) {
    PlayerTripleMenu(
      actions = actions,
      modifier = Modifier.align(Alignment.Center),
    )
  }
}

@Composable
private fun PlayerTripleMenu(
  actions: PlayerTripleActions,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(BiliRadius.Panel)
  Column(
    modifier = modifier
      .width(BiliSizing.PlayerTriplePanelWidth)
      .clip(shape)
      .background(BiliColors.PlayerPanel)
      .border(1.dp, BiliColors.PlayerPanelDivider, shape)
      .padding(BiliSpacing.Lg),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.player_triple_title),
        color = BiliColors.TextPrimary,
        fontSize = BiliTypography.PlayerPanelTitle,
        fontWeight = FontWeight.Bold,
      )
      Spacer(modifier = Modifier.width(BiliSpacing.Md))
      Text(
        text = stringResource(R.string.player_triple_hint),
        color = BiliColors.TextTertiary,
        fontSize = BiliTypography.PlayerSettingValue,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(modifier = Modifier.height(BiliSpacing.Md))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
    ) {
      TripleMenuItem(
        iconRes = R.drawable.ic_player_like,
        labelRes = R.string.player_control_like,
        stateText = if (actions.liked) stringResource(R.string.player_triple_liked) else null,
        focused = actions.menuIndex == TripleMenuLikeIndex,
        active = actions.liked,
        ringProgress = actions.chargeProgress,
      )
      TripleMenuItem(
        iconRes = R.drawable.ic_player_coin,
        labelRes = R.string.player_triple_coin,
        stateText = if (actions.coinCount > 0) {
          stringResource(R.string.player_triple_coin_ok, actions.coinCount)
        } else {
          null
        },
        focused = actions.menuIndex == TripleMenuCoinIndex,
        active = actions.coinCount > 0,
        ringProgress = TripleChargeIdle,
      )
      TripleMenuItem(
        iconRes = R.drawable.ic_player_favorite,
        labelRes = R.string.player_triple_favorite,
        stateText = if (actions.favorited) stringResource(R.string.player_triple_fav_ok) else null,
        focused = actions.menuIndex == TripleMenuFavoriteIndex,
        active = actions.favorited,
        ringProgress = TripleChargeIdle,
      )
    }
  }
}

@Composable
private fun TripleMenuItem(
  iconRes: Int,
  labelRes: Int,
  stateText: String?,
  focused: Boolean,
  active: Boolean,
  ringProgress: Float,
) {
  val shape = RoundedCornerShape(BiliRadius.Card)
  Column(
    modifier = Modifier
      .width(BiliSizing.PlayerTripleItemWidth)
      .height(BiliSizing.PlayerTripleItemHeight)
      .clip(shape)
      .background(if (focused) BiliColors.PlayerPanelFocused else BiliColors.PlayerControlIdle)
      .border(
        width = if (focused) 2.dp else 1.dp,
        color = if (focused) BiliColors.BiliPink else BiliColors.PlayerPanelDivider,
        shape = shape,
      ),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        painter = painterResource(iconRes),
        contentDescription = stringResource(labelRes),
        tint = if (active) BiliColors.BiliPink else BiliColors.TextPrimary,
        modifier = Modifier.size(BiliSizing.PlayerTripleIconSize),
      )
      if (ringProgress >= 0f) {
        TripleChargeRing(
          progress = ringProgress,
          modifier = Modifier.size(BiliSizing.PlayerTripleChargeRingSize),
        )
      }
    }
    Spacer(modifier = Modifier.height(BiliSpacing.Xs))
    Text(
      text = stringResource(labelRes),
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.PlayerSettingTitle,
      fontWeight = FontWeight.Medium,
      maxLines = 1,
    )
    Text(
      text = stateText ?: "",
      color = if (active) BiliColors.BiliPink else BiliColors.TextTertiary,
      fontSize = BiliTypography.PlayerSettingValue,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/** 精选页用的点赞状态键：只显示状态与充能，不参与焦点、不抢方向键。 */
@Composable
internal fun PlayerTripleLikeBadge(
  liked: Boolean,
  chargeProgress: Float,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(BiliRadius.Card)
  Box(
    modifier = modifier
      .size(BiliSizing.PlayerControlIconButtonSize)
      .clip(shape)
      .background(BiliColors.PlayerControlIdle)
      .border(1.dp, BiliColors.PlayerPanelDivider, shape),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(R.drawable.ic_player_like),
      contentDescription = stringResource(R.string.player_control_like),
      tint = if (liked) BiliColors.BiliPink else BiliColors.TextPrimary,
      modifier = Modifier.size(BiliSizing.PlayerControlIconSize),
    )
    if (chargeProgress >= 0f) {
      TripleChargeRing(
        progress = chargeProgress,
        modifier = Modifier.size(BiliSizing.PlayerControlIconButtonSize),
      )
    }
  }
}

/** 充能圈：一圈底环 + 一圈按进度填充的粉色弧，只有按住时才绘制。 */
@Composable
internal fun TripleChargeRing(
  progress: Float,
  modifier: Modifier = Modifier,
  strokeWidth: androidx.compose.ui.unit.Dp = BiliSizing.PlayerTripleChargeRingStroke,
  color: Color = BiliColors.BiliPink,
  trackColor: Color = BiliColors.PlayerPanelDivider,
) {
  Canvas(modifier = modifier) {
    val stroke = Stroke(width = strokeWidth.toPx())
    drawArc(
      color = trackColor,
      startAngle = 0f,
      sweepAngle = 360f,
      useCenter = false,
      style = stroke,
    )
    if (progress > 0f) {
      drawArc(
        color = color,
        startAngle = -90f,
        sweepAngle = 360f * progress.coerceIn(0f, 1f),
        useCenter = false,
        style = stroke,
      )
    }
  }
}
