package com.kirin.bilitv.ui.player

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil.compose.AsyncImage
import com.kirin.bilitv.R
import com.kirin.bilitv.core.image.buildOwnerAvatarRequest
import com.kirin.bilitv.core.image.buildVideoThumbnailRequest
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.player.AirJumpSegment
import com.kirin.bilitv.core.player.DanmakuSettings
import com.kirin.bilitv.core.player.PlaybackInfo
import com.kirin.bilitv.core.player.PlaybackEpisode
import com.kirin.bilitv.core.player.PlaybackQuality
import com.kirin.bilitv.core.player.PlaybackRequest
import com.kirin.bilitv.core.player.PlaybackVideoMetadata
import com.kirin.bilitv.core.player.PlayerComment
import com.kirin.bilitv.core.player.VideoshotData
import com.kirin.bilitv.core.player.VideoshotFrame
import com.kirin.bilitv.ui.common.ClockOverlay
import com.kirin.bilitv.ui.glass.biliLiquidGlassSurface
import com.kirin.bilitv.ui.i18n.convertChineseText
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliMotion
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.V3Colors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * UIUX-02 / Phase 2：两界面唯一的一套播放控件语义，顺序固定为
 * 左「播放/暂停」→「点赞」→「投币」→「收藏」→「弹幕开关」→「内容入口（选集 / UP主视频）」→ 右「设置」。
 * 三个互动动作全部单击直接执行；长按不再承载任何隐藏功能（旧「长按三连」已移除）。
 * 画质、倍速从控件行移除，仍在设置面板里调；内容入口是选集与 UP 主视频两行，复用原有数据，不新增数据源。
 */

internal enum class PlayerTouchAction {
  Episodes,
  Up,
  Related,
  Comments,
  Settings,
}

@Composable
internal fun BoxScope.PlayerTouchOverlay(
  request: PlaybackRequest,
  info: PlaybackInfo,
  controlsVisible: Boolean,
  activePanel: PlayerPanel,
  positionState: State<Long>,
  durationState: State<Long>,
  bufferedPercentageState: State<Long>,
  airJumpSegments: List<AirJumpSegment>,
  previewPositionMs: Long?,
  showClock: Boolean,
  clockText: String,
  onBack: () -> Unit,
  onSeekStart: () -> Unit,
  onSeekPreview: (Long) -> Unit,
  onSeekCommit: (Long) -> Unit,
  onSeekCancel: () -> Unit,
  onPanelSelected: (PlayerPanel) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!controlsVisible || activePanel != PlayerPanel.None) return

  Box(modifier = modifier) {
    PlayerTouchTopOverlay(
      request = request,
      title = info.title,
      showClock = showClock,
      clockText = clockText,
      onBack = onBack,
      modifier = Modifier.align(Alignment.TopCenter),
    )
    PlayerTouchBottomOverlay(
      activePanel = activePanel,
      positionState = positionState,
      durationState = durationState,
      bufferedPercentageState = bufferedPercentageState,
      airJumpSegments = airJumpSegments,
      previewPositionMs = previewPositionMs,
      onSeekStart = onSeekStart,
      onSeekPreview = onSeekPreview,
      onSeekCommit = onSeekCommit,
      onSeekCancel = onSeekCancel,
      onPanelSelected = onPanelSelected,
      modifier = Modifier.align(Alignment.BottomCenter),
    )
  }
}

@Composable
private fun PlayerTouchTopOverlay(
  request: PlaybackRequest,
  title: String,
  showClock: Boolean,
  clockText: String,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val displayTitle = convertChineseText(title.ifBlank { request.title })
  val ownerName = convertChineseText(request.ownerName)
  Box(
    modifier = modifier
      .fillMaxWidth()
      .height(BiliSizing.PlayerTouchTopGradientHeight)
      .background(
        Brush.verticalGradient(
          colors = listOf(BiliColors.OverlayStrong, BiliColors.OverlayTransparent),
        ),
      ),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(
          start = BiliSizing.PlayerTouchOverlayHorizontalPadding,
          top = BiliSizing.PlayerTouchTopPadding,
          end = BiliSizing.PlayerTouchOverlayHorizontalPadding,
        ),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Sm),
    ) {
      PlayerTouchIconButton(
        iconRes = R.drawable.ic_player_chevron_left,
        contentDescription = stringResource(R.string.player_control_back),
        active = false,
        buttonSize = BiliSizing.PlayerTouchBackButtonSize,
        iconSize = BiliSizing.PlayerTouchBackIconSize,
        onClick = onBack,
      )
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(BiliSpacing.Sm),
      ) {
        Text(
          text = displayTitle,
          color = BiliColors.TextPrimary,
          fontSize = BiliTypography.PlayerTitle,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (ownerName.isNotBlank()) {
            PlayerMetaItem(
              iconRes = R.drawable.ic_nav_account,
              text = ownerName,
              modifier = Modifier.weight(1f, fill = false),
            )
          }
          request.formatPubdate()?.let { pubdate ->
            PlayerMetaItem(
              iconRes = R.drawable.ic_player_calendar,
              text = stringResource(R.string.player_meta_pubdate, pubdate),
            )
          }
          if (request.viewCount > 0) {
            PlayerMetaItem(
              iconRes = R.drawable.ic_video_play_count,
              text = stringResource(R.string.player_meta_view_count, request.viewCount.formatCompactCountText()),
            )
          }
        }
      }
      if (showClock) {
        ClockOverlay(clockText = clockText)
      }
    }
  }
}

@Composable
private fun PlayerTouchBottomOverlay(
  activePanel: PlayerPanel,
  positionState: State<Long>,
  durationState: State<Long>,
  bufferedPercentageState: State<Long>,
  airJumpSegments: List<AirJumpSegment>,
  previewPositionMs: Long?,
  onSeekStart: () -> Unit,
  onSeekPreview: (Long) -> Unit,
  onSeekCommit: (Long) -> Unit,
  onSeekCancel: () -> Unit,
  onPanelSelected: (PlayerPanel) -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .fillMaxWidth()
      .height(BiliSizing.PlayerBottomGradientHeight)
      .background(
        Brush.verticalGradient(
          colorStops = arrayOf(
            0.0f to BiliColors.OverlayTransparent,
            0.20f to BiliColors.OverlayMedium,
            0.52f to BiliColors.OverlayStrong,
            1.0f to BiliColors.OverlayStrong,
          ),
        ),
      )
      .padding(
        start = BiliSizing.PlayerTouchBottomOverlayHorizontalPadding,
        end = BiliSizing.PlayerTouchBottomOverlayHorizontalPadding,
        bottom = BiliSizing.PlayerTouchControlBarBottomPadding,
      ),
    contentAlignment = Alignment.BottomCenter,
  ) {
    val shape = RoundedCornerShape(BiliRadius.Panel)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(BiliSizing.PlayerTouchControlBarHeight)
        .playerTouchChromeSurface(shape = shape, active = false)
        .padding(horizontal = BiliSizing.PlayerTouchControlBarHorizontalPadding),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
    ) {
      PlayerTouchSlider(
        positionState = positionState,
        durationState = durationState,
        bufferedPercentageState = bufferedPercentageState,
        airJumpSegments = airJumpSegments,
        previewPositionMs = previewPositionMs,
        onSeekStart = onSeekStart,
        onSeekPreview = onSeekPreview,
        onSeekCommit = onSeekCommit,
        onSeekCancel = onSeekCancel,
        modifier = Modifier.weight(1f),
      )
      PlayerTouchTimeText(
        positionState = positionState,
        durationState = durationState,
        previewPositionMs = previewPositionMs,
      )
      Row(
        horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        PlayerTouchAction.entries.forEach { action ->
          PlayerTouchIconButton(
            iconRes = action.iconRes,
            contentDescription = stringResource(action.labelRes),
            active = action.isActive(activePanel),
            onClick = { onPanelSelected(action.panel) },
          )
        }
      }
    }
  }
}

@Composable
private fun PlayerTouchSlider(
  positionState: State<Long>,
  durationState: State<Long>,
  bufferedPercentageState: State<Long>,
  airJumpSegments: List<AirJumpSegment>,
  previewPositionMs: Long?,
  onSeekStart: () -> Unit,
  onSeekPreview: (Long) -> Unit,
  onSeekCommit: (Long) -> Unit,
  onSeekCancel: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var dragging by remember { mutableStateOf(false) }
  var dragTargetMs by remember { mutableLongStateOf(0L) }
  Canvas(
    modifier = modifier
      .fillMaxWidth()
      .height(BiliSizing.PlayerTouchSliderHeight)
      .pointerInput(durationState.value) {
        fun targetAt(x: Float): Long {
          val durationMs = durationState.value
          if (durationMs <= 0L || size.width <= 0) return 0L
          return ((x.coerceIn(0f, size.width.toFloat()) / size.width.toFloat()) * durationMs).toLong()
            .coerceIn(0L, durationMs)
        }

        detectDragGestures(
          onDragStart = { offset ->
            val durationMs = durationState.value
            if (durationMs <= 0L) return@detectDragGestures
            dragging = true
            dragTargetMs = targetAt(offset.x)
            onSeekStart()
            onSeekPreview(dragTargetMs)
          },
          onDrag = { change, _ ->
            if (!dragging) return@detectDragGestures
            change.consume()
            dragTargetMs = targetAt(change.position.x)
            onSeekPreview(dragTargetMs)
          },
          onDragEnd = {
            if (dragging) {
              onSeekCommit(dragTargetMs)
            }
            dragging = false
          },
          onDragCancel = {
            if (dragging) {
              onSeekCancel()
            }
            dragging = false
          },
        )
      },
  ) {
    val durationMs = durationState.value
    val buffered = (bufferedPercentageState.value / 100f).coerceIn(0f, 1f)
    val displayedPositionMs = when {
      dragging -> dragTargetMs
      previewPositionMs != null -> previewPositionMs
      else -> positionState.value
    }
    val progress = progressFraction(displayedPositionMs, durationMs)
    val barHeight = BiliSizing.PlayerTouchSliderTrackHeight.toPx()
    val centerY = size.height / 2f
    val radius = barHeight / 2f
    val thumbSize = if (dragging) {
      BiliSizing.PlayerTouchSliderExpandedThumbSize.toPx()
    } else {
      BiliSizing.PlayerTouchSliderThumbSize.toPx()
    }
    val knobCenterX = (size.width * progress).coerceIn(thumbSize / 2f, size.width - thumbSize / 2f)

    drawRoundBar(1f, centerY, barHeight, radius, BiliColors.TextPrimary.copy(alpha = BiliFocus.PlayerTouchSliderTrackAlpha))
    drawRoundBar(buffered, centerY, barHeight, radius, BiliColors.TextPrimary.copy(alpha = BiliFocus.PlayerTouchSliderBufferedAlpha))
    drawRoundBar(progress, centerY, barHeight, radius, BiliColors.BiliPink)
    drawAirJumpSegments(airJumpSegments, durationMs, centerY, barHeight, radius)
    drawCircle(
      color = BiliColors.TextPrimary.copy(alpha = BiliFocus.PlayerTouchSliderThumbSurfaceAlpha),
      radius = thumbSize / 2f,
      center = Offset(knobCenterX, centerY),
    )
    drawCircle(
      color = BiliColors.BiliPink,
      radius = thumbSize * 0.28f,
      center = Offset(knobCenterX, centerY),
    )
  }
}

@Composable
private fun PlayerTouchTimeText(
  positionState: State<Long>,
  durationState: State<Long>,
  previewPositionMs: Long?,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = (previewPositionMs ?: positionState.value).toPlayerTime(),
      color = BiliColors.BiliPink,
      fontSize = BiliTypography.PlayerTime,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
    )
    Text(
      text = " / ${durationState.value.toPlayerTime()}",
      color = BiliColors.TextTertiary,
      fontSize = BiliTypography.PlayerTime,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
    )
  }
}

@Composable
private fun PlayerTouchIconButton(
  @DrawableRes iconRes: Int,
  contentDescription: String,
  active: Boolean,
  onClick: () -> Unit,
  buttonSize: androidx.compose.ui.unit.Dp = BiliSizing.PlayerTouchActionButtonSize,
  iconSize: androidx.compose.ui.unit.Dp = BiliSizing.PlayerTouchActionIconSize,
) {
  val shape = CircleShape
  Box(
    modifier = Modifier
      .size(buttonSize)
      .playerTouchChromeSurface(shape = shape, active = active)
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(iconRes),
      contentDescription = contentDescription,
      tint = if (active) BiliColors.BiliPink else BiliColors.TextPrimary,
      modifier = Modifier.size(iconSize),
    )
  }
}

@Composable
private fun Modifier.playerTouchChromeSurface(
  shape: Shape,
  active: Boolean,
): Modifier {
  val performancePolicy = LocalBiliPerformancePolicy.current
  val refined = performancePolicy.cinematicVisualEffectsEnabled
  val surfaceAlpha = when {
    performancePolicy.lowSpecMode -> BiliFocus.PlayerTouchChromeSmoothSurfaceAlpha
    refined -> BiliFocus.PlayerTouchChromeRefinedSurfaceAlpha
    else -> BiliFocus.PlayerTouchChromeBalancedSurfaceAlpha
  }
  val borderAlpha = when {
    active -> BiliFocus.PlayerTouchChromeRefinedBorderAlpha
    performancePolicy.lowSpecMode -> BiliFocus.PlayerTouchChromeSmoothBorderAlpha
    refined -> BiliFocus.PlayerTouchChromeRefinedBorderAlpha
    else -> BiliFocus.PlayerTouchChromeBalancedBorderAlpha
  }
  return clip(shape).biliLiquidGlassSurface(
    enabled = refined && performancePolicy.liquidGlassCardsEnabled,
    shape = shape,
    surfaceColor = BiliColors.PlayerPanel.copy(alpha = surfaceAlpha),
    borderColor = (if (active) BiliColors.BiliPink else BiliColors.TextPrimary).copy(alpha = borderAlpha),
    borderWidth = BiliFocus.RestingBorderWidth,
  )
}
