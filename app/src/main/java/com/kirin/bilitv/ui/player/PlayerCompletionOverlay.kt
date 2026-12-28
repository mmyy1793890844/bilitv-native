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

internal enum class PlayerCompletionKind {
  NextEpisode,
  NextVideo,
  Replay,
  Home,
  LoopStart,
}

internal data class PlayerCompletionPrompt(
  val kind: PlayerCompletionKind = PlayerCompletionKind.NextVideo,
  val title: String,
  val request: PlaybackRequest? = null,
  val clearMetadata: Boolean = false,
  val exitHome: Boolean = false,
  val replay: Boolean = false,
  val secondsRemaining: Int = 0,
)

@Composable
internal fun PlayerCompletionCountdownOverlay(
  prompt: PlayerCompletionPrompt,
  primaryFocused: Boolean,
  onCancel: () -> Unit,
  onPlayNow: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(20.dp)
  val headerRes = when (prompt.kind) {
    PlayerCompletionKind.NextEpisode -> R.string.player_completion_up_next_episode
    PlayerCompletionKind.NextVideo -> R.string.player_completion_up_next_video
    PlayerCompletionKind.Replay -> R.string.player_completion_replay_title
    PlayerCompletionKind.Home -> R.string.player_completion_home_title
    PlayerCompletionKind.LoopStart -> R.string.player_completion_loop_start_title
  }
  Column(
    modifier = modifier
      .width(400.dp)
      .clip(shape)
      .background(Color(0xF21A1A20))
      .border(1.dp, Color(0x40FB7299), shape)
      .padding(horizontal = 18.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier = Modifier
          .size(7.dp)
          .clip(RoundedCornerShape(50))
          .background(BiliColors.BiliPink),
      )
      Spacer(Modifier.width(8.dp))
      Text(
        text = stringResource(headerRes),
        color = BiliColors.BiliPink,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
      )
      Spacer(Modifier.weight(1f))
      if (!prompt.exitHome) {
        Text(
          text = stringResource(R.string.player_completion_countdown_wait, prompt.secondsRemaining),
          color = BiliColors.TextSecondary,
          fontSize = 13.sp,
        )
      }
    }
    Text(
      text = prompt.title,
      color = BiliColors.TextPrimary,
      fontSize = 18.sp,
      fontWeight = FontWeight.Bold,
      maxLines = 2,
      overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.End,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      CompletionActionButton(
        text = stringResource(R.string.player_completion_cancel),
        primary = false,
        focused = !primaryFocused,
        onClick = onCancel,
      )
      Spacer(Modifier.width(10.dp))
      CompletionActionButton(
        text = stringResource(R.string.player_completion_auto_play),
        primary = true,
        focused = primaryFocused,
        onClick = onPlayNow,
      )
    }
  }
}

@Composable
private fun CompletionActionButton(
  text: String,
  primary: Boolean,
  focused: Boolean,
  onClick: () -> Unit,
) {
  val shape = RoundedCornerShape(BiliRadius.Pill)
  val background = when {
    primary -> BiliColors.BiliPink
    focused -> Color(0x33FFFFFF)
    else -> Color(0x14FFFFFF)
  }
  val borderColor = when {
    focused && primary -> BiliColors.TextPrimary
    focused -> BiliColors.BiliPink
    primary -> Color(0x66FFFFFF)
    else -> Color(0x26FFFFFF)
  }
  val textColor = if (primary || focused) BiliColors.TextPrimary else BiliColors.TextSecondary
  Box(
    modifier = Modifier
      .clip(shape)
      .background(background)
      .border(if (focused) 2.dp else 1.dp, borderColor, shape)
      .clickable(onClick = onClick)
      .padding(horizontal = 18.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      color = textColor,
      fontSize = 14.sp,
      fontWeight = FontWeight.Bold,
    )
  }
}

@Composable
internal fun PlayerLoadingOverlay() {
  Box(
    modifier = Modifier.fillMaxSize(),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(BiliSpacing.Lg),
    ) {
      CircularProgressIndicator(color = BiliColors.BiliPink)
      Text(
        text = stringResource(R.string.player_loading),
        color = BiliColors.TextPrimary,
        fontSize = BiliTypography.Body,
      )
    }
  }
}

@Composable
internal fun PlayerFailedOverlay(
  message: String,
  touchMode: Boolean,
  onRetry: () -> Unit,
  onBack: () -> Unit,
) {
  Box(modifier = Modifier.fillMaxSize()) {
    FeedStatusScreen(
      message = message,
      actionLabel = stringResource(R.string.action_retry),
      onAction = onRetry,
    )
    if (touchMode) {
      PlayerFailedBackButton(
        onClick = onBack,
        modifier = Modifier
          .align(Alignment.TopStart)
          .padding(
            start = BiliSizing.PlayerTouchOverlayHorizontalPadding,
            top = BiliSizing.PlayerTouchTopPadding,
          ),
      )
    }
  }
}

@Composable
private fun PlayerFailedBackButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(BiliRadius.Pill)
  Box(
    modifier = modifier
      .size(BiliSizing.PlayerTouchBackButtonSize)
      .clip(shape)
      .background(BiliColors.PlayerPanel.copy(alpha = BiliFocus.PlayerTouchChromeBalancedSurfaceAlpha), shape)
      .border(
        width = BiliFocus.RestingBorderWidth,
        color = BiliColors.TextPrimary.copy(alpha = BiliFocus.PlayerTouchChromeBalancedBorderAlpha),
        shape = shape,
      )
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(R.drawable.ic_player_chevron_left),
      contentDescription = stringResource(R.string.player_control_back),
      tint = BiliColors.TextPrimary,
      modifier = Modifier.size(BiliSizing.PlayerTouchBackIconSize),
    )
  }
}
