package com.kirin.bilitv.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.sp
import com.kirin.bilitv.R
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography

/**
 * Phase 2 互动浮层：
 * 1. 顶部 Toast：动作结果提示；点赞/收藏成功的 3 秒提示上直接带可见「撤销」；
 * 2. 投币选择面板：只负责「投 1 枚 / 投 2 枚」，左右选、确认键提交、返回取消。
 *
 * 面板不参与 Compose 焦点系统，焦点由 [PlayerTripleActions] 状态驱动，
 * 方向键 / 确认键在 PlayerScreen / FeaturedScreen 的按键入口统一分发。
 */
@Composable
internal fun BoxScope.PlayerTripleOverlay(actions: PlayerTripleActions) {
  actions.notice?.let { notice ->
    Row(
      modifier = Modifier
        .align(Alignment.TopCenter)
        .padding(top = 28.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(Color(0xE61B121F))
        .border(
          width = 1.dp,
          color = if (notice.undoKind != null) BiliColors.BiliPink.copy(alpha = 0.7f) else Color(0x33FFFFFF),
          shape = RoundedCornerShape(14.dp),
        )
        .padding(horizontal = 18.dp, vertical = 11.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = stringResource(notice.textRes, *notice.args.toTypedArray()),
        color = BiliColors.TextPrimary,
        fontSize = BiliTypography.PlayerMeta,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (notice.undoKind != null && actions.canUndoNotice) {
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(BiliColors.BiliPink)
            .clickable { actions.undoNotice() }
            .padding(horizontal = 11.dp, vertical = 5.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = stringResource(R.string.player_triple_undo),
            color = Color(0xFF210710),
            fontSize = BiliTypography.PlayerSettingValue,
            fontWeight = FontWeight.Black,
          )
        }
        Text(
          text = stringResource(R.string.player_triple_undo_hint),
          color = BiliColors.TextTertiary,
          fontSize = 9.sp,
          maxLines = 1,
        )
      }
    }
  }
  if (actions.coinPanelVisible) {
    PlayerCoinPanel(
      actions = actions,
      modifier = Modifier.align(Alignment.Center),
    )
  }
}

@Composable
private fun PlayerCoinPanel(
  actions: PlayerTripleActions,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(BiliRadius.Panel)
  val options = (1..actions.maxCoinChoices).toList()
  Column(
    modifier = modifier
      .width(if (options.size == 1) 300.dp else BiliSizing.PlayerTriplePanelWidth)
      .clip(shape)
      .background(Color(0xF21B121F))
      .border(1.dp, BiliColors.PlayerPanelDivider, shape)
      .padding(BiliSpacing.Lg),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.player_triple_coin_title),
        color = BiliColors.TextPrimary,
        fontSize = BiliTypography.PlayerPanelTitle,
        fontWeight = FontWeight.Bold,
      )
      Spacer(modifier = Modifier.width(BiliSpacing.Md))
      Text(
        text = stringResource(R.string.player_triple_coin_hint),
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
      options.forEach { count ->
        val index = count - 1
        val focused = index == actions.coinPanelIndex
        val label = stringResource(
          if (count == 1) R.string.player_triple_coin_one else R.string.player_triple_coin_two,
        )
        TripleMenuChoice(
          iconRes = R.drawable.ic_player_coin,
          label = label,
          stateText = if (count == actions.coinCount) {
            stringResource(R.string.player_triple_coin_status, count)
          } else {
            null
          },
          focused = focused,
          active = actions.coinCount >= count,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
private fun TripleMenuChoice(
  iconRes: Int,
  label: String,
  stateText: String?,
  focused: Boolean,
  active: Boolean,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(BiliRadius.Card)
  Column(
    modifier = modifier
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
    Icon(
      painter = painterResource(iconRes),
      contentDescription = label,
      tint = if (focused || active) BiliColors.BiliPink else BiliColors.TextPrimary,
      modifier = Modifier.size(BiliSizing.PlayerTripleIconSize),
    )
    Spacer(modifier = Modifier.height(BiliSpacing.Xs))
    Text(
      text = label,
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.PlayerSettingTitle,
      fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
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

/** 精选页用的点赞状态键（保留兼容）：只显示状态，不参与焦点、不抢方向键。 */
@Composable
internal fun PlayerTripleLikeBadge(
  liked: Boolean,
  @Suppress("UNUSED_PARAMETER") chargeProgress: Float = TripleChargeIdle,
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
  }
}

/** 充能圈保留给旧引用以免破坏资源与编译；新交互已不再使用长按充能。 */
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

/** 旧常量兼容：新交互不再有长按充能态，这里固定返回 -1f。 */
internal const val TripleChargeIdle = -1f