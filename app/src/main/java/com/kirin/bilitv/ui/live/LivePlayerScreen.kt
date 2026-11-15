package com.kirin.bilitv.ui.live

import android.graphics.Color
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kirin.bilitv.BiliTvApplication
import com.kirin.bilitv.R
import com.kirin.bilitv.core.app.AppBackgroundRelease
import com.kirin.bilitv.core.app.PlaybackOwners
import com.kirin.bilitv.core.live.LiveDanmakuClient
import com.kirin.bilitv.core.live.LiveDanmakuMessage
import com.kirin.bilitv.core.live.LiveDanmakuState
import com.kirin.bilitv.core.live.LiveDefaults
import com.kirin.bilitv.core.live.LiveLaunchClock
import com.kirin.bilitv.core.live.LiveQuality
import com.kirin.bilitv.core.live.LiveRepository
import com.kirin.bilitv.core.live.LiveRoomInfo
import com.kirin.bilitv.core.live.LiveStreamInfo
import com.kirin.bilitv.core.player.BiliMediaDataSourceFactory
import com.kirin.bilitv.core.player.createTvPlaybackLoadControl
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DanmakuMaxLines = 8
private const val LiveTitleWidthFraction = 0.62f

/**
 * 直播播放页（vc143）：
 * - 画面走 SurfaceView（PlayerView 默认），不裁切 / 不圆角 / 不缩放 / 不变换；
 * - 默认 HLS 720P（qn=250），画质可在播放页里多档切换（档位来自 getRoomPlayInfo）；
 * - 右上有 B 站直播弹幕浮层与开关（弹幕走 websocket，见 LiveDanmakuClient）；
 * - 没有进度条、时长、seek：直播没有 duration，返回键只退出本页回直播列表。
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
  val repository = appContainer.liveRepository
  val danmakuScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

  var info by remember { mutableStateOf<LiveRoomInfo?>(null) }
  var errorText by remember { mutableStateOf("") }
  var streamUrl by remember { mutableStateOf("") }
  var currentQn by remember { mutableIntStateOf(requestedQn) }
  var servedQn by remember { mutableIntStateOf(0) }
  var qualities by remember { mutableStateOf<List<LiveQuality>>(emptyList()) }
  var firstFrameMs by remember { mutableLongStateOf(0L) }
  var rebufferCount by remember { mutableIntStateOf(0) }
  val prepareStartedAtMs = remember { mutableLongStateOf(0L) }
  val droppedFramesMax = remember { AtomicInteger(0) }

  var panelVisible by remember { mutableStateOf(false) }
  var panelIndex by remember { mutableIntStateOf(0) }
  var qualityError by remember { mutableStateOf("") }
  var danmakuEnabled by remember { mutableStateOf(true) }
  var danmakuState by remember { mutableStateOf(LiveDanmakuState.Connecting) }
  val danmakuMessages = remember { mutableStateListOf<LiveDanmakuMessage>() }

  val focusRequester = remember { FocusRequester() }
  val qualityFailedText = stringResource(R.string.live_player_quality_failed)
  val danmakuClient = remember {
    LiveDanmakuClient(
      scope = danmakuScope,
      onDanmaku = { message ->
        danmakuMessages.add(message)
        while (danmakuMessages.size > DanmakuMaxLines) {
          danmakuMessages.removeAt(0)
        }
      },
      onStateChanged = { state ->
        danmakuState = state
      },
    )
  }

  val player = remember {
    ExoPlayer.Builder(context)
      .setLoadControl(createTvPlaybackLoadControl())
      .build()
  }

  // 返回键只退出直播页，不退出应用（S2 判据 5 保持）。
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
    // T-30：直播播放页整段算「有播放任务」，退后台不回收播放器。
    AppBackgroundRelease.setOwnerActive(PlaybackOwners.LivePlayerScreen, true)
    onDispose {
      AppBackgroundRelease.setOwnerActive(PlaybackOwners.LivePlayerScreen, false)
      player.stop()
      player.release()
    }
  }

  DisposableEffect(danmakuClient) {
    onDispose {
      danmakuClient.disconnect()
      danmakuScope.cancel()
    }
  }

  LaunchedEffect(focusRequester) {
    runCatching { focusRequester.requestFocus() }
  }

  LaunchedEffect(roomId, currentQn) {
    errorText = ""
    qualityError = ""
    try {
      info = repository.getRoomInfo(roomId)
      val stream: LiveStreamInfo = repository.getStream(roomId, currentQn)
      streamUrl = stream.m3u8Url
      servedQn = stream.servedQn
      if (stream.qualities.isNotEmpty()) {
        qualities = stream.qualities
      }
      if (panelIndex == 0) {
        panelIndex = qualities.indexOfFirst { quality -> quality.qn == stream.servedQn }.coerceAtLeast(0)
      }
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
        "prepare room=$roomId qn_req=$currentQn qn_served=${stream.servedQn} " +
          "offset_ms=${LiveDefaults.LiveTargetOffsetMs} " +
          "qualities=${stream.qualities.joinToString { quality -> "${quality.qn}:${quality.desc}" }}",
      )
      player.setMediaSource(mediaSource)
      player.prepare()
      player.playWhenReady = true
      qualityError = ""
    } catch (error: Exception) {
      errorText = error.message.orEmpty()
      qualityError = qualityFailedText
      android.util.Log.e(LiveRepository.LogTag, "load_failed msg=${error.message}")
    }
  }

  // 弹幕：开启时取 token 连长连接；关闭（或换房间）时断开并清屏。
  LaunchedEffect(roomId, danmakuEnabled) {
    if (!danmakuEnabled) {
      danmakuClient.disconnect()
      danmakuMessages.clear()
      return@LaunchedEffect
    }
    val danmuInfo = runCatching { repository.getDanmuInfo(roomId) }.getOrNull()
    if (danmuInfo == null || danmuInfo.primaryHost.isBlank() || danmuInfo.token.isBlank()) {
      android.util.Log.e(LiveRepository.LogTag, "danmaku_info_unavailable room=$roomId")
      // vc144：token / host 拿不到就直接标记不可用，不再每 3 秒重连。
      danmakuState = LiveDanmakuState.Unavailable
      return@LaunchedEffect
    }
    danmakuState = LiveDanmakuState.Connecting
    danmakuClient.connect(
      host = danmuInfo.primaryHost,
      port = danmuInfo.wssPort,
      plainPort = danmuInfo.wsPort,
      token = danmuInfo.token,
      roomId = roomId,
    )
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
      // 按键修饰必须放在 focusable 之前，否则画质/弹幕面板收不到 D-pad。
      .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
          Key.Back -> {
            if (panelVisible) {
              panelVisible = false
              true
            } else {
              false
            }
          }
          Key.DirectionUp -> {
            if (!panelVisible) return@onPreviewKeyEvent false
            panelIndex = (panelIndex - 1).coerceAtLeast(0)
            true
          }
          Key.DirectionDown -> {
            if (!panelVisible) return@onPreviewKeyEvent false
            panelIndex = (panelIndex + 1).coerceAtMost(qualities.lastIndex + 1)
            true
          }
          Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
            if (!panelVisible) {
              panelIndex = qualities.indexOfFirst { quality -> quality.qn == currentQn }.coerceAtLeast(0)
              panelVisible = true
            } else {
              val quality = qualities.getOrNull(panelIndex)
              if (quality == null) {
                // 弹幕不可用（token/WS 连续失败）时这一行置灰且不可切换。
                if (danmakuState != LiveDanmakuState.Unavailable) {
                  danmakuEnabled = !danmakuEnabled
                }
              } else if (quality.qn != currentQn) {
                currentQn = quality.qn
                panelVisible = false
              } else {
                panelVisible = false
              }
            }
            true
          }
          else -> false
        }
      }
      .focusRequester(focusRequester)
      .focusable(),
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
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.fillMaxWidth(LiveTitleWidthFraction),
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
      if (qualityError.isNotBlank()) {
        Text(
          text = qualityError,
          color = BiliColors.BiliPink,
          fontSize = BiliTypography.PlayerStatus,
        )
      }
    }

    if (danmakuEnabled && danmakuMessages.isNotEmpty()) {
      Column(
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(top = BiliSpacing.Xxl, end = BiliSpacing.Xl)
          .width(BiliSizing.DanmakuOverlayWidth),
        verticalArrangement = Arrangement.spacedBy(BiliSpacing.Xxs),
      ) {
        danmakuMessages.forEach { message ->
          Row(horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Xs)) {
            if (message.userName.isNotBlank()) {
              Text(
                text = message.userName + "：",
                color = BiliColors.BiliPink,
                fontSize = BiliTypography.BodySmall,
                maxLines = 1,
              )
            }
            Text(
              text = message.text,
              color = BiliColors.TextPrimary,
              fontSize = BiliTypography.BodySmall,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }

    if (!panelVisible) {
      Text(
        text = stringResource(R.string.live_player_hint),
        color = BiliColors.TextTertiary,
        fontSize = BiliTypography.PlayerStatus,
        modifier = Modifier
          .align(Alignment.BottomStart)
          .padding(BiliSpacing.Xl),
      )
    }

    if (panelVisible) {
      LivePlayerPanel(
        qualities = qualities,
        currentQn = if (servedQn > 0) servedQn else currentQn,
        danmakuEnabled = danmakuEnabled,
        danmakuAvailable = danmakuState != LiveDanmakuState.Unavailable,
        selectedIndex = panelIndex,
        modifier = Modifier
          .align(Alignment.CenterEnd)
          .padding(end = BiliSpacing.Xl),
      )
    }
  }
}

@Composable
private fun LivePlayerPanel(
  qualities: List<LiveQuality>,
  currentQn: Int,
  danmakuEnabled: Boolean,
  danmakuAvailable: Boolean,
  selectedIndex: Int,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .width(BiliSizing.SearchKeyboardPanelWidth)
      .background(BiliColors.PlayerPanel, RoundedCornerShape(BiliRadius.Panel))
      .padding(BiliSpacing.Lg),
    verticalArrangement = Arrangement.spacedBy(BiliSpacing.Xs),
  ) {
    Text(
      text = stringResource(R.string.live_player_quality),
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.PlayerPanelTitle,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.padding(bottom = BiliSpacing.Xs),
    )
    qualities.forEachIndexed { index, quality ->
      LivePanelRow(
        label = quality.desc,
        value = if (quality.qn == currentQn) stringResource(R.string.live_player_danmaku_on) else "",
        selected = selectedIndex == index,
      )
    }
    if (qualities.isEmpty()) {
      Text(
        text = stringResource(R.string.live_loading),
        color = BiliColors.TextSecondary,
        fontSize = BiliTypography.BodySmall,
        modifier = Modifier.padding(vertical = BiliSpacing.Sm),
      )
    }
    LivePanelRow(
      label = stringResource(R.string.live_player_danmaku),
      value = when {
        !danmakuAvailable -> stringResource(R.string.live_player_danmaku_unavailable)
        danmakuEnabled -> stringResource(R.string.live_player_danmaku_on)
        else -> stringResource(R.string.live_player_danmaku_off)
      },
      selected = selectedIndex == qualities.size,
      enabled = danmakuAvailable,
    )
  }
}

@Composable
private fun LivePanelRow(
  label: String,
  value: String,
  selected: Boolean,
  enabled: Boolean = true,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(BiliSizing.SearchKeyboardButtonHeight)
      .background(
        if (selected) BiliColors.SurfaceSelected else BiliColors.SurfaceElevated,
        RoundedCornerShape(BiliRadius.Card),
      )
      .border(
        BorderStroke(
          if (selected) BiliFocus.BorderWidth else BiliFocus.RestingBorderWidth,
          if (selected) BiliColors.BiliPink else BiliColors.PlayerPanelDivider,
        ),
        RoundedCornerShape(BiliRadius.Card),
      )
      .padding(horizontal = BiliSpacing.Md),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = label,
      color = when {
        !enabled -> BiliColors.TextTertiary
        selected -> BiliColors.TextPrimary
        else -> BiliColors.TextSecondary
      },
      fontSize = BiliTypography.Body,
      fontWeight = if (selected && enabled) FontWeight.Bold else FontWeight.Medium,
      maxLines = 1,
    )
    if (value.isNotBlank()) {
      Text(
        text = value,
        color = if (enabled) BiliColors.BiliPink else BiliColors.TextTertiary,
        fontSize = BiliTypography.CardMeta,
        maxLines = 1,
      )
    }
  }
}

@Composable
internal fun Long.formatLiveOnlineText(): String {
  val wanSuffix = stringResource(R.string.live_online_wan)
  val qianSuffix = stringResource(R.string.live_online_qian)
  return when {
    this >= 10_000L -> String.format(
      java.util.Locale.US,
      wanSuffix,
      "${this / 10_000L}.${(this % 10_000L) / 1_000L}",
    )
    this in 1_000L..9_999L -> String.format(
      java.util.Locale.US,
      qianSuffix,
      "${this / 1_000L}.${(this % 1_000L) / 100L}",
    )
    else -> this.toString()
  }
}
