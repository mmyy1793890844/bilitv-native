package com.kirin.bilitv.ui.player

import com.kirin.bilitv.core.logging.BiliLog

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kirin.bilitv.R
import com.kirin.bilitv.core.app.AppBackgroundRelease
import com.kirin.bilitv.core.app.PlaybackOwners
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.model.isWatchCompleted
import com.kirin.bilitv.core.model.shouldAdvanceToNextHistoryEpisode
import com.kirin.bilitv.core.network.VideoRepository
import com.kirin.bilitv.core.player.AirJumpSegment
import com.kirin.bilitv.core.player.BiliMediaDataSourceFactory
import com.kirin.bilitv.core.player.DanmakuEntry
import com.kirin.bilitv.core.player.DanmakuSettings
import com.kirin.bilitv.core.player.DanmakuSettingsStore
import com.kirin.bilitv.core.player.PlaybackInfo
import com.kirin.bilitv.core.player.PlaybackCodecPreference
import com.kirin.bilitv.core.player.PlaybackQualityPreference
import com.kirin.bilitv.core.player.PlaybackRepository
import com.kirin.bilitv.core.player.PlaybackRequest
import com.kirin.bilitv.core.player.PlaybackTrack
import com.kirin.bilitv.core.player.PlayerComment
import com.kirin.bilitv.core.player.VideoshotData
import com.kirin.bilitv.core.settings.PlaybackAutoPlayMode
import com.kirin.bilitv.core.player.withPlaybackEpisode
import com.kirin.bilitv.core.player.createTvPlaybackLoadControl
import com.kirin.bilitv.core.social.VideoInteractionRepository
import com.kirin.bilitv.ui.common.ClockOverlay
import com.kirin.bilitv.ui.common.FeedStatusScreen
import com.kirin.bilitv.ui.common.currentClockMinuteKey
import com.kirin.bilitv.ui.common.currentClockText
import com.kirin.bilitv.ui.glass.biliLiquidGlassSurface
import com.kirin.bilitv.ui.i18n.LocalChineseTextConverter
import com.kirin.bilitv.ui.input.InteractionMode
import com.kirin.bilitv.ui.input.LocalInteractionMode
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliMotion
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import okhttp3.OkHttpClient
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.coroutines.resume

@Composable
internal fun PlayerTouchGestureLayer(
  enabled: Boolean,
  activePanel: PlayerPanel,
  controlsVisible: Boolean,
  previewPositionMs: Long?,
  completionReported: Boolean,
  showUnfollowConfirm: Boolean,
  playbackSpeed: Float,
  player: ExoPlayer,
  audioManager: AudioManager?,
  activity: Activity?,
  onSingleTap: () -> Unit,
  onDoubleTap: () -> Unit,
  onSpeedBoostStart: () -> Unit,
  onSpeedBoostEnd: () -> Unit,
  onTouchSeekStart: () -> Unit,
  onTouchSeekPreview: (Long, Long) -> Unit,
  onTouchSeekEnd: () -> Unit,
  onTouchSeekCancel: () -> Unit,
  onExitGesture: () -> Unit,
  onBrightnessChanged: (Int) -> Unit,
  onVolumeChanged: (Int) -> Unit,
  onTouchAdjustmentEnd: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!enabled) return

  val density = LocalDensity.current
  val edgeSwipeWidthPx = with(density) { BiliSizing.PlayerTouchEdgeSwipeWidth.toPx() }
  val bottomGestureIgnoreHeightPx = with(density) { BiliSizing.PlayerTouchBottomGestureIgnoreHeight.toPx() }
  var speedBoostActive by remember { mutableStateOf(false) }

  fun endSpeedBoostIfNeeded() {
    if (speedBoostActive) {
      speedBoostActive = false
      onSpeedBoostEnd()
    }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .pointerInput(
        activePanel,
        controlsVisible,
        previewPositionMs,
        completionReported,
        showUnfollowConfirm,
        playbackSpeed,
      ) {
        detectTapGestures(
          onTap = {
            if (!showUnfollowConfirm) {
              onSingleTap()
            }
          },
          onDoubleTap = {
            if (!showUnfollowConfirm && activePanel == PlayerPanel.None && previewPositionMs == null && !completionReported) {
              endSpeedBoostIfNeeded()
              onDoubleTap()
            }
          },
          onLongPress = {
            if (
              !showUnfollowConfirm &&
              activePanel == PlayerPanel.None &&
              previewPositionMs == null &&
              !completionReported &&
              player.isPlaying
            ) {
              speedBoostActive = true
              onSpeedBoostStart()
            }
          },
          onPress = {
            try {
              tryAwaitRelease()
            } finally {
              endSpeedBoostIfNeeded()
            }
          },
        )
      }
      .pointerInput(
        activePanel,
        completionReported,
        showUnfollowConfirm,
        edgeSwipeWidthPx,
        bottomGestureIgnoreHeightPx,
        speedBoostActive,
      ) {
        var dragStart = Offset.Zero
        var dragTotal = Offset.Zero
        var dragMode: PlayerTouchDragMode? = null
        var initialSeekPositionMs = 0L
        var seekDurationMs = 0L
        var seekTargetMs = -1L
        var initialBrightness = TouchDefaultBrightness
        var initialVolume = 0
        var maxVolume = 1

        detectDragGestures(
          onDragStart = { offset ->
            dragStart = offset
            dragTotal = Offset.Zero
            dragMode = null
            initialSeekPositionMs = 0L
            seekDurationMs = 0L
            seekTargetMs = -1L
            initialBrightness = currentWindowBrightness(activity)
            maxVolume = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 1
            initialVolume = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC)?.coerceIn(0, maxVolume) ?: 0
            if (
              showUnfollowConfirm ||
              activePanel != PlayerPanel.None ||
              completionReported ||
              speedBoostActive ||
              offset.y > size.height - bottomGestureIgnoreHeightPx
            ) {
              dragMode = PlayerTouchDragMode.Ignored
            }
          },
          onDrag = { change, dragAmount ->
            if (dragMode == PlayerTouchDragMode.Ignored) {
              return@detectDragGestures
            }

            dragTotal += dragAmount
            val width = size.width.toFloat().coerceAtLeast(1f)
            val height = size.height.toFloat().coerceAtLeast(1f)
            if (dragMode == null) {
              val deltaX = abs(dragTotal.x)
              val deltaY = abs(dragTotal.y)
              dragMode = when {
                deltaX > deltaY -> {
                  if (dragStart.x > width - edgeSwipeWidthPx) {
                    PlayerTouchDragMode.EdgeBack
                  } else {
                    initialSeekPositionMs = player.currentPosition.takeIf { it >= 0L } ?: 0L
                    seekDurationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                    seekTargetMs = initialSeekPositionMs
                    onTouchSeekStart()
                    PlayerTouchDragMode.Seek
                  }
                }
                deltaY > deltaX -> {
                  if (dragStart.x < width / 2f) {
                    PlayerTouchDragMode.Brightness
                  } else {
                    PlayerTouchDragMode.Volume
                  }
                }
                else -> null
              }
            }

            when (dragMode) {
              PlayerTouchDragMode.Seek -> {
                change.consume()
                val seekChangeMs = ((dragTotal.x / width) * TouchSeekRangeMs).roundToLong()
                val maxSeek = seekDurationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                val nextTargetMs = (initialSeekPositionMs + seekChangeMs).coerceIn(0L, maxSeek)
                if (nextTargetMs != seekTargetMs) {
                  seekTargetMs = nextTargetMs
                  onTouchSeekPreview(nextTargetMs, nextTargetMs - initialSeekPositionMs)
                }
              }
              PlayerTouchDragMode.Brightness -> {
                change.consume()
                val nextBrightness = (initialBrightness + (-dragTotal.y / height))
                  .coerceIn(TouchMinimumBrightness, 1f)
                setWindowBrightness(activity, nextBrightness)
                onBrightnessChanged((nextBrightness * 100f).roundToInt().coerceIn(0, 100))
              }
              PlayerTouchDragMode.Volume -> {
                change.consume()
                val nextVolume = (initialVolume + ((-dragTotal.y / height) * maxVolume))
                  .roundToInt()
                  .coerceIn(0, maxVolume)
                audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, nextVolume, 0)
                val percent = ((nextVolume.toFloat() / maxVolume.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
                onVolumeChanged(percent)
              }
              PlayerTouchDragMode.EdgeBack -> {
                change.consume()
              }
              PlayerTouchDragMode.Ignored,
              null -> Unit
            }
          },
          onDragEnd = {
            val width = size.width.toFloat().coerceAtLeast(1f)
            when (dragMode) {
              PlayerTouchDragMode.Seek -> onTouchSeekEnd()
              PlayerTouchDragMode.Brightness,
              PlayerTouchDragMode.Volume -> onTouchAdjustmentEnd()
              PlayerTouchDragMode.EdgeBack -> {
                val commitDistancePx = edgeSwipeWidthPx * TouchEdgeBackCommitRatio
                val rightEdgeBack = dragStart.x > width - edgeSwipeWidthPx && dragTotal.x < -commitDistancePx
                if (rightEdgeBack) {
                  onExitGesture()
                }
              }
              PlayerTouchDragMode.Ignored,
              null -> Unit
            }
            dragMode = null
          },
          onDragCancel = {
            when (dragMode) {
              PlayerTouchDragMode.Seek -> onTouchSeekCancel()
              PlayerTouchDragMode.Brightness,
              PlayerTouchDragMode.Volume -> onTouchAdjustmentEnd()
              PlayerTouchDragMode.EdgeBack,
              PlayerTouchDragMode.Ignored,
              null -> Unit
            }
            dragMode = null
          },
        )
      },
  )
}

@Composable
internal fun PlayerTouchFeedbackOverlay(
  feedback: PlayerTouchFeedback,
  modifier: Modifier = Modifier,
) {
  val performancePolicy = LocalBiliPerformancePolicy.current
  val refined = performancePolicy.cinematicVisualEffectsEnabled
  val shape = RoundedCornerShape(BiliRadius.Panel)
  val feedbackSize = when {
    performancePolicy.lowSpecMode -> BiliSizing.PlayerTouchFeedbackCompactSize
    refined -> BiliSizing.PlayerTouchFeedbackRefinedSize
    else -> BiliSizing.PlayerTouchFeedbackSize
  }
  val iconSize = if (refined) {
    BiliSizing.PlayerTouchFeedbackRefinedIconSize
  } else {
    BiliSizing.PlayerTouchFeedbackIconSize
  }
  val surfaceAlpha = when {
    performancePolicy.lowSpecMode -> BiliFocus.PlayerTouchFeedbackSmoothSurfaceAlpha
    refined -> BiliFocus.PlayerTouchFeedbackRefinedSurfaceAlpha
    else -> BiliFocus.PlayerTouchFeedbackBalancedSurfaceAlpha
  }
  val borderAlpha = when {
    performancePolicy.lowSpecMode -> BiliFocus.PlayerTouchFeedbackSmoothBorderAlpha
    refined -> BiliFocus.PlayerTouchFeedbackRefinedBorderAlpha
    else -> BiliFocus.PlayerTouchFeedbackBalancedBorderAlpha
  }
  val iconRes = when (feedback.type) {
    PlayerTouchFeedbackType.Brightness -> R.drawable.ic_player_brightness
    PlayerTouchFeedbackType.Volume -> R.drawable.ic_player_volume
    PlayerTouchFeedbackType.SpeedBoost -> R.drawable.ic_player_speed_boost
  }
  val contentDescription = when (feedback.type) {
    PlayerTouchFeedbackType.Brightness -> stringResource(R.string.player_touch_brightness, feedback.percent)
    PlayerTouchFeedbackType.Volume -> stringResource(R.string.player_touch_volume, feedback.percent)
    PlayerTouchFeedbackType.SpeedBoost -> stringResource(R.string.player_touch_speed_boost)
  }

  Box(
    modifier = modifier
      .size(feedbackSize)
      .clip(shape)
      .biliLiquidGlassSurface(
        enabled = refined && performancePolicy.liquidGlassCardsEnabled,
        shape = shape,
        surfaceColor = BiliColors.PlayerPanel.copy(alpha = surfaceAlpha),
        borderColor = BiliColors.TextPrimary.copy(alpha = borderAlpha),
        borderWidth = BiliFocus.RestingBorderWidth,
      )
      .background(
        color = BiliColors.Transparent,
        shape = RoundedCornerShape(BiliRadius.Panel),
      ),
    contentAlignment = Alignment.Center,
  ) {
    if (feedback.type != PlayerTouchFeedbackType.SpeedBoost) {
      PlayerTouchFeedbackProgressRing(
        percent = feedback.percent,
        modifier = Modifier
          .fillMaxSize()
          .padding(BiliSpacing.Sm),
      )
    }
    Icon(
      painter = painterResource(iconRes),
      contentDescription = contentDescription,
      tint = BiliColors.TextPrimary,
      modifier = Modifier.size(iconSize),
    )
  }
}

@Composable
internal fun PlayerTouchSpeedBoostOverlay(
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(BiliSizing.PlayerTouchSpeedBoostHeight / 2)
  Row(
    modifier = modifier
      .size(
        width = BiliSizing.PlayerTouchSpeedBoostWidth,
        height = BiliSizing.PlayerTouchSpeedBoostHeight,
      )
      .background(
        color = BiliColors.PlayerPanel.copy(alpha = BiliFocus.PlayerTouchFeedbackBalancedSurfaceAlpha),
        shape = shape,
      )
      .border(
        width = BiliFocus.RestingBorderWidth,
        color = BiliColors.BiliPink.copy(alpha = BiliFocus.PlayerTouchFeedbackTrackAlpha),
        shape = shape,
      )
      .padding(
        horizontal = BiliSizing.PlayerTouchSpeedBoostHorizontalPadding,
        vertical = BiliSizing.PlayerTouchSpeedBoostVerticalPadding,
      ),
    horizontalArrangement = Arrangement.spacedBy(
      space = BiliSpacing.Sm,
      alignment = Alignment.CenterHorizontally,
    ),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      painter = painterResource(R.drawable.ic_player_speed_boost),
      contentDescription = stringResource(R.string.player_touch_speed_boost),
      tint = BiliColors.BiliPink,
      modifier = Modifier.size(BiliSizing.PlayerTouchSpeedBoostIconSize),
    )
    Text(
      text = stringResource(R.string.player_touch_speed_boost_badge),
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.PlayerStatus,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
    )
  }
}

@Composable
private fun PlayerTouchFeedbackProgressRing(
  percent: Int,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    val strokeWidth = BiliSizing.PlayerTouchFeedbackRingStroke.toPx()
    val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
    drawArc(
      color = BiliColors.TextPrimary.copy(alpha = BiliFocus.PlayerTouchFeedbackTrackAlpha),
      startAngle = -90f,
      sweepAngle = 360f,
      useCenter = false,
      style = stroke,
    )
    drawArc(
      color = BiliColors.BiliPink,
      startAngle = -90f,
      sweepAngle = percent.coerceIn(0, 100) * 3.6f,
      useCenter = false,
      style = stroke,
    )
  }
}

private fun currentWindowBrightness(activity: Activity?): Float {
  val brightness = activity?.window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
  return brightness.takeIf { value -> value >= 0f } ?: TouchDefaultBrightness
}

private fun setWindowBrightness(activity: Activity?, brightness: Float) {
  val window = activity?.window ?: return
  val attributes = window.attributes
  attributes.screenBrightness = brightness.coerceIn(TouchMinimumBrightness, 1f)
  window.attributes = attributes
}

private enum class PlayerTouchDragMode {
  Seek,
  Brightness,
  Volume,
  EdgeBack,
  Ignored,
}

internal const val SeekStepMs = 10_000L

/** 拖动加速诊断日志（只在每次播放的头几条打）。 */
internal const val SeekLogTag = "BiliTVNative:Seek"
internal const val SeekLogLimit = 40
internal const val SpeedMatchTolerance = 0.001f
internal const val TouchSeekRangeMs = 90_000L
internal const val TouchSpeedBoostRate = 2.0f
internal const val TouchDefaultBrightness = 0.5f
internal const val TouchMinimumBrightness = 0.02f
internal const val TouchEdgeBackCommitRatio = 0.625f
internal const val OnlineCountRefreshMs = 60_000L
internal const val HiddenProgressPollMs = 1_000L
internal const val ExitConfirmWindowMs = 3_000L
internal const val ExitFrameTimeoutMs = 350L
internal const val CompletedProgressSeconds = -1
internal const val CompletionActionDelayMs = 3_000L
internal const val PlayerWakeLockTimeoutMs = 10 * 60 * 1000L
internal const val AirJumpWarningLeadMs = 3_500L
internal const val AirJumpCompletionToastSuppressMs = 1_500L
internal const val AirJumpRewindResetThresholdMs = 2_000L
internal const val AirJumpRewindResetLeadMs = 1_000L
internal const val PlayerDanmakuLogTag = "BiliTVNative:Danmaku"
internal const val PlayerCompletionLogTag = "BiliTVNative:Completion"
internal const val PreEndPromptPollMs = 200L

/** 无下一集时，提前这么多毫秒预取相关推荐，保证片尾前 5 秒弹卡时目标已就绪。 */
internal const val RelatedPreloadBufferMs = 5_000L
