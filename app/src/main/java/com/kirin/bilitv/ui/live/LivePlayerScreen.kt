package com.kirin.bilitv.ui.live

import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.BackHandler
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kirin.bilitv.BiliTvApplication
import com.kirin.bilitv.R
import com.kirin.bilitv.core.live.LiveDefaults
import com.kirin.bilitv.core.live.LiveLaunchClock
import com.kirin.bilitv.core.live.LiveRoomInfo
import com.kirin.bilitv.core.live.LiveStreamInfo
import com.kirin.bilitv.core.live.LiveRepository
import com.kirin.bilitv.core.player.BiliMediaDataSourceFactory
import com.kirin.bilitv.core.player.createTvPlaybackLoadControl
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicInteger
import java.util.Locale

/**
 * S2 最小直播播放页：只做「单个固定房间号出画面」。
 * - 画面用 SurfaceView（PlayerView 默认），不裁切 / 不圆角 / 不缩放 / 不变换；
 * - 信息层只有 LIVE 标记 / 标题 / 主播 / 在线人数，没有进度条、时长、seek（直播无 duration）；
 * - 所有统计都走 Log.i(LivePlayer)，供监工按 logcat 原文复核。
 */
@Composable
fun LivePlayerScreen(
  roomId: Long,
  requestedQn: Int,
  onExit: () -> Unit,
  diagTextureView: Boolean = false,
) {
  val context = LocalContext.current
  val appContainer = (context.applicationContext as BiliTvApplication).appContainer
  val repository = remember {
    LiveRepository(
      apiClient = appContainer.apiClient,
      sessionStore = appContainer.sessionStore,
    )
  }

  var info by remember { mutableStateOf<LiveRoomInfo?>(null) }
  var errorText by remember { mutableStateOf("") }
  var streamUrl by remember { mutableStateOf("") }
  var firstFrameMs by remember { mutableLongStateOf(0L) }
  var rebufferCount by remember { mutableIntStateOf(0) }
  val prepareStartedAtMs = remember { mutableLongStateOf(0L) }
  val droppedFramesMax = remember { AtomicInteger(0) }

  val player = remember {
    ExoPlayer.Builder(context)
      .setLoadControl(createTvPlaybackLoadControl())
      .build()
  }

  // 返回键只退出直播页，不退出应用（S2 判据 5）。
  BackHandler {
    android.util.Log.i(LiveRepository.LogTag, "back_pressed exit_live")
    onExit()
  }

  DisposableEffect(player) {
    val listener = object : androidx.media3.common.Player.Listener {
      override fun onRenderedFirstFrame() {
        if (firstFrameMs == 0L && prepareStartedAtMs.longValue > 0L) {
          val elapsed = android.os.SystemClock.elapsedRealtime() - prepareStartedAtMs.longValue
          firstFrameMs = elapsed
          android.util.Log.i(
            LiveRepository.LogTag,
            "first_frame_ms=$elapsed since=prepare_start since_create_ms=" + LiveLaunchClock.sinceStartMs(),
          )
        }
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == androidx.media3.common.Player.STATE_BUFFERING && firstFrameMs > 0L) {
          rebufferCount += 1
          android.util.Log.i(LiveRepository.LogTag, "rebuffer n=$rebufferCount")
        }
      }

      override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
        errorText = error.message.orEmpty()
        android.util.Log.e(
          LiveRepository.LogTag,
          "player_error code=${error.errorCodeName} msg=${error.message}",
        )
      }
    }
    player.addListener(listener)
    onDispose { player.removeListener(listener) }
  }

  DisposableEffect(player) {
    onDispose {
      player.stop()
      player.release()
    }
  }

  LaunchedEffect(roomId, requestedQn) {
    try {
      info = repository.getRoomInfo(roomId)
      val stream: LiveStreamInfo = repository.getStream(roomId, requestedQn)
      streamUrl = stream.m3u8Url
      val headers = repository.playbackHeaders()
      val dataSourceFactory = DefaultDataSource.Factory(
        context,
        BiliMediaDataSourceFactory(
          client = appContainer.playbackHttpClient,
          headers = headers,
        ).create(),
      )
      val mediaItem = MediaItem.Builder()
        .setUri(stream.m3u8Url)
        .setLiveConfiguration(
          MediaItem.LiveConfiguration.Builder()
            .setTargetOffsetMs(LiveDefaults.LiveTargetOffsetMs)
            .build(),
        )
        .build()
      val mediaSource = HlsMediaSource.Factory(dataSourceFactory)
        .setAllowChunklessPreparation(true)
        .createMediaSource(mediaItem)
      prepareStartedAtMs.longValue = android.os.SystemClock.elapsedRealtime()
      android.util.Log.i(
        LiveRepository.LogTag,
        "prepare room=$roomId qn_req=$requestedQn qn_served=${stream.servedQn} " +
          "offset_ms=${LiveDefaults.LiveTargetOffsetMs}",
      )
      player.setMediaSource(mediaSource)
      player.prepare()
      player.playWhenReady = true
    } catch (error: Exception) {
      errorText = error.message.orEmpty()
      android.util.Log.e(LiveRepository.LogTag, "load_failed msg=${error.message}")
    }
  }

  LaunchedEffect(player) {
    var elapsedSec = 0
    while (true) {
      delay(1000)
      elapsedSec += 1
      player.videoDecoderCounters?.let { counters ->
        val dropped = counters.droppedBufferCount
        if (dropped > droppedFramesMax.get()) droppedFramesMax.set(dropped)
      }
      if (elapsedSec == 10 || elapsedSec == 30 || elapsedSec == 60) {
        val format = player.videoFormat
        android.util.Log.i(
          LiveRepository.LogTag,
          "stats t=${elapsedSec}s pos=${player.currentPosition}ms " +
            "buffered=${player.bufferedPercentage}% rebuffer=$rebufferCount " +
            "dropped=${droppedFramesMax.get()} playing=${player.isPlaying} " +
            "fmt=${format?.let { "${it.width}x${it.height}:${it.codecs}:br=${it.bitrate}" }.orEmpty()}",
        )
      }
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(BiliColors.VideoBlack),
  ) {
    if (diagTextureView) {
      // 仅取证用：screencap 抓不到 SurfaceView 视频平面（F3 已确认），临时走 TextureView 交叉验证
      // 真出画。交付路径默认 SurfaceView，本开关只能由 adb 显式 extra 打开。
      AndroidView(
        factory = { viewContext -> android.view.TextureView(viewContext) },
        update = { view -> player.setVideoTextureView(view) },
        onRelease = { player.clearVideoTextureView(it) },
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      AndroidView(
        factory = { viewContext ->
          PlayerView(viewContext).apply {
            useController = false
            keepScreenOn = true
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(Color.BLACK)
            this.player = player
          }
        },
        update = { view ->
          view.keepScreenOn = true
          view.player = player
        },
        modifier = Modifier.fillMaxSize(),
      )
    }

    Column(
      modifier = Modifier
        .align(Alignment.TopStart)
        .padding(BiliSpacing.Xl),
      verticalArrangement = Arrangement.spacedBy(BiliSpacing.Sm),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Sm),
      ) {
        Box(
          modifier = Modifier
            .background(BiliColors.BiliPink, RoundedCornerShape(BiliRadius.Pill))
            .padding(horizontal = BiliSpacing.Sm, vertical = BiliSpacing.Xxs),
        ) {
          Text(
            text = stringResource(R.string.live_badge),
            color = BiliColors.TextPrimary,
            fontSize = BiliTypography.CardBadge,
          )
        }
        info?.anchorName?.takeIf { it.isNotBlank() }?.let { anchor ->
          Text(
            text = anchor,
            color = BiliColors.TextPrimary,
            fontSize = BiliTypography.PlayerMeta,
          )
        }
        info?.let {
          Text(
            text = stringResource(R.string.live_online, it.online.formatLiveOnlineText()),
            color = BiliColors.TextSecondary,
            fontSize = BiliTypography.PlayerStatus,
          )
        }
      }
      info?.title?.takeIf { it.isNotBlank() }?.let { title ->
        Text(
          text = title,
          color = BiliColors.TextPrimary,
          fontSize = BiliTypography.PlayerTitle,
        )
      }
      if (streamUrl.isBlank() && errorText.isBlank()) {
        Text(
          text = stringResource(R.string.live_connecting),
          color = BiliColors.TextSecondary,
          fontSize = BiliTypography.PlayerStatus,
        )
      }
      if (errorText.isNotBlank()) {
        Text(
          text = stringResource(R.string.live_error, errorText),
          color = BiliColors.BiliPink,
          fontSize = BiliTypography.PlayerStatus,
        )
      }
    }
  }
}

@Composable
private fun Long.formatLiveOnlineText(): String {
  val wanSuffix = stringResource(R.string.live_online_wan)
  val qianSuffix = stringResource(R.string.live_online_qian)
  return when {
    this >= 10_000L -> String.format(
      Locale.US,
      wanSuffix,
      "${this / 10_000L}.${(this % 10_000L) / 1_000L}",
    )
    this in 1_000L..9_999L -> String.format(
      Locale.US,
      qianSuffix,
      "${this / 1_000L}.${(this % 1_000L) / 100L}",
    )
    else -> this.toString()
  }
}
