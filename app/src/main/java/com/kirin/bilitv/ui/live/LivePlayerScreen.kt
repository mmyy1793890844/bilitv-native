package com.kirin.bilitv.ui.live

import android.graphics.Color
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kirin.bilitv.BiliTvApplication
import com.kirin.bilitv.R
import com.kirin.bilitv.core.app.AppBackgroundRelease
import com.kirin.bilitv.core.app.PlaybackOwners
import com.kirin.bilitv.core.live.LiveDanmakuClient
import com.kirin.bilitv.core.live.LiveDanmakuMessage
import com.kirin.bilitv.core.live.LiveDanmuInfo
import com.kirin.bilitv.core.live.LiveDanmakuState
import com.kirin.bilitv.core.live.LiveDefaults
import com.kirin.bilitv.core.live.LiveLaunchClock
import com.kirin.bilitv.core.live.LiveQuality
import com.kirin.bilitv.core.live.LiveRepository
import com.kirin.bilitv.core.live.LiveRoomInfo
import com.kirin.bilitv.core.live.LiveStreamInfo
import com.kirin.bilitv.core.live.IllegalLiveStateException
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// FIX-LIVE-DANMAKU-LAYOUT：原实现把直播弹幕做成右上角一列静态文字（宽 620dp ≈ 屏宽 57%），
// 视觉上正好压在画面中间挡住内容。现改为左下角一小块半透明区域，4 条轨道从右往左匀速滚过，
// 滚出左边即回收——弹幕不再占据画面主体，也不会有文字堆在中间不动。
private const val LiveDanmakuLaneCount = 4
private const val LiveDanmakuWidthFraction = 0.40f
private const val LiveDanmakuRollDurationMs = 9_000
// 兜底上限：滚完的条目由 onExpired 回收；若动画因页面切走等原因没回调，也不至于无限堆积。
private const val LiveDanmakuMaxPending = 24
private val LiveDanmakuLaneHeight = 26.dp
private val LiveDanmakuAreaCorner = 12.dp
private val LiveDanmakuAreaBackdrop = androidx.compose.ui.graphics.Color(0x24000000)
private const val LiveDanmakuTextAlpha = 0.92f
private const val LiveTitleWidthFraction = 0.62f
// FIX-REGRESSION-20261119：直播 Source error 常是 CDN 首包抖动，ExoPlayer 内部重试后
// 仍能出帧。红字必须等回退链全部失败并超过宽限期才显示，出帧/READY 后主动清除。
private const val LiveLoadErrorGraceMs = 8_000L
private const val LivePlayerErrorGraceMs = 10_000L
private const val LiveSourceMaxRetries = 2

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
) {
  val context = LocalContext.current
  val appContainer = (context.applicationContext as BiliTvApplication).appContainer
  val repository = appContainer.liveRepository
  val danmakuScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

  var info by remember { mutableStateOf<LiveRoomInfo?>(null) }
  var errorText by remember { mutableStateOf("") }
  var streamUrl by remember { mutableStateOf("") }
  var streamFormat by remember { mutableStateOf("") }
  var alternateUrls by remember { mutableStateOf<List<String>>(emptyList()) }
  var playbackHeaders by remember { mutableStateOf<com.kirin.bilitv.core.player.BiliPlaybackHeaders?>(null) }
  var activeAlternateIndex by remember { mutableIntStateOf(0) }
  var sourceRetryTick by remember { mutableIntStateOf(0) }
  var sourceRetryCount by remember { mutableIntStateOf(0) }
  var pendingPlayerError by remember { mutableStateOf("") }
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
  var playerPaused by remember { mutableStateOf(false) }
  // 每条弹幕带一个自增 id：滚动动画与回收都按 id 走，避免同一毫秒到达的多条互相顶替。
  val danmakuItems = remember { mutableStateListOf<LiveDanmakuUiItem>() }
  val danmakuSeq = remember { AtomicInteger(0) }

  val focusRequester = remember { FocusRequester() }
  val qualityFailedText = stringResource(R.string.live_player_quality_failed)
  val danmakuUiGeneration = remember { AtomicInteger(0) }
  val danmakuClient = remember {
    LiveDanmakuClient(
      scope = danmakuScope,
      onDanmaku = { message ->
        val ticket = danmakuUiGeneration.get()
        danmakuScope.launch(Dispatchers.Main.immediate) {
          if (ticket != danmakuUiGeneration.get()) return@launch
          danmakuItems.add(LiveDanmakuUiItem(id = danmakuSeq.incrementAndGet().toLong(), message = message))
          while (danmakuItems.size > LiveDanmakuMaxPending) {
            danmakuItems.removeAt(0)
          }
        }
      },
      onStateChanged = { state ->
        val ticket = danmakuUiGeneration.get()
        danmakuScope.launch(Dispatchers.Main.immediate) {
          if (ticket == danmakuUiGeneration.get()) danmakuState = state
        }
      },
    )
  }

  val player = remember {
    ExoPlayer.Builder(context)
      .setLoadControl(createTvPlaybackLoadControl())
      .build()
  }

  fun buildLiveMediaSource(
    url: String,
    format: String,
    headers: com.kirin.bilitv.core.player.BiliPlaybackHeaders,
  ): androidx.media3.exoplayer.source.MediaSource {
    val dataSourceFactory = DefaultDataSource.Factory(
      context,
      BiliMediaDataSourceFactory(
        client = appContainer.playbackHttpClient,
        headers = headers,
      ).create(),
    )
    val mediaItem = if (format == "flv") {
      MediaItem.Builder()
        .setUri(url)
        .build()
    } else {
      MediaItem.Builder()
        .setUri(url)
        .setLiveConfiguration(
          MediaItem.LiveConfiguration.Builder()
            .setTargetOffsetMs(LiveDefaults.LiveTargetOffsetMs)
            .build(),
        )
        .build()
    }
    return if (format == "flv") {
      ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
    } else {
      HlsMediaSource.Factory(dataSourceFactory)
        .setAllowChunklessPreparation(true)
        .createMediaSource(mediaItem)
    }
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
        // 已出帧说明回退成功，任何迟到/重试期间的错误提示都要主动清掉。
        errorText = ""
        pendingPlayerError = ""
        qualityError = ""
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == androidx.media3.common.Player.STATE_BUFFERING && firstFrameMs > 0L) {
          rebufferCount += 1
          android.util.Log.i(LiveRepository.LogTag, "rebuffer n=$rebufferCount")
        }
        if (playbackState == androidx.media3.common.Player.STATE_READY) {
          errorText = ""
          pendingPlayerError = ""
          qualityError = ""
        }
      }

      override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) {
          errorText = ""
          pendingPlayerError = ""
          qualityError = ""
        }
      }

      override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
        val message = error.message.orEmpty()
        android.util.Log.e(
          LiveRepository.LogTag,
          "player_error code=${error.errorCodeName} msg=$message " +
            "state=${player.playbackState} first_frame=$firstFrameMs " +
            "alternate=${activeAlternateIndex}/${alternateUrls.size} retry=$sourceRetryCount",
        )
        // Source error 在首帧前很常见，先静默走备用 CDN（多线路），不要立刻挂红字。
        if (firstFrameMs == 0L &&
          player.playbackState != androidx.media3.common.Player.STATE_READY &&
          !player.isPlaying
        ) {
          if (sourceRetryCount < LiveSourceMaxRetries && activeAlternateIndex < alternateUrls.size) {
            activeAlternateIndex += 1
            sourceRetryCount += 1
            sourceRetryTick += 1
            android.util.Log.i(
              LiveRepository.LogTag,
              "player_error_retry n=$sourceRetryCount url_index=$activeAlternateIndex",
            )
            return
          }
          // 回退链耗尽后仍不立即显示；由 pendingPlayerError 的宽限期决定是否挂红字。
          pendingPlayerError = message
        } else {
          errorText = ""
          pendingPlayerError = ""
        }
      }
    }
    player.addListener(listener)
    onDispose { player.removeListener(listener) }
  }

  DisposableEffect(player) {
    // T-30：直播播放页整段算「有播放任务」，退后台不回收播放器。
    AppBackgroundRelease.setOwnerActive(PlaybackOwners.LivePlayerScreen, true)
    // FIX-BG-PAUSE：只声明 owner 不注册，后台暂停遍历不到它 —— 切走后直播还在后台响。
    val unregister = AppBackgroundRelease.registerPlayer(player) { false }
    onDispose {
      AppBackgroundRelease.setOwnerActive(PlaybackOwners.LivePlayerScreen, false)
      unregister()
      player.stop()
      player.release()
    }
  }

  DisposableEffect(danmakuClient) {
    onDispose {
      danmakuUiGeneration.incrementAndGet()
      danmakuClient.disconnect()
      danmakuScope.cancel()
    }
  }

  LaunchedEffect(focusRequester) {
    runCatching { focusRequester.requestFocus() }
  }

  LaunchedEffect(roomId, currentQn) {
    errorText = ""
    pendingPlayerError = ""
    qualityError = ""
    firstFrameMs = 0L
    sourceRetryCount = 0
    activeAlternateIndex = 0
    sourceRetryTick = 0
    val loadStartedAtMs = android.os.SystemClock.elapsedRealtime()
    var lastError: Exception? = null
    // FIX-REGRESSION-20261119：直播取流偶发 CDN/风控抖动，不能在第一次失败就挂红字。
    // 先重试；全部失败后仍留 8 秒宽限，期间 ExoPlayer 若恢复出帧会主动清除。
    for (attempt in 0..1) {
      try {
        info = repository.getRoomInfo(roomId)
        val stream: LiveStreamInfo = repository.getStream(roomId, currentQn)
        streamUrl = stream.m3u8Url
        streamFormat = stream.format
        alternateUrls = stream.alternateUrls
        servedQn = stream.servedQn
        if (stream.qualities.isNotEmpty()) {
          qualities = stream.qualities
        }
        if (panelIndex == 0) {
          panelIndex = qualities.indexOfFirst { quality -> quality.qn == stream.servedQn }.coerceAtLeast(0)
        }
        val headers = repository.playbackHeaders()
        playbackHeaders = headers
        prepareStartedAtMs.longValue = android.os.SystemClock.elapsedRealtime()
        android.util.Log.i(
          LiveRepository.LogTag,
          "prepare room=$roomId qn_req=$currentQn qn_served=${stream.servedQn} " +
            "format=${stream.format} alternates=${stream.alternateUrls.size} " +
            "offset_ms=${LiveDefaults.LiveTargetOffsetMs} " +
            "qualities=${stream.qualities.joinToString { quality -> "${quality.qn}:${quality.desc}" }}",
        )
        player.setMediaSource(buildLiveMediaSource(stream.m3u8Url, stream.format, headers))
        player.prepare()
        player.playWhenReady = true
        playerPaused = false
        qualityError = ""
        lastError = null
        break
      } catch (error: Exception) {
        lastError = error
        runCatching { player.stop() }
        // 取流结构问题（如本房间没有 HLS）重试无意义；仓库已按 250→150→80 回退过。
        if (error is IllegalLiveStateException) break
        if (attempt == 0) delay(1_500L)
      }
    }
    if (lastError != null) {
      val waitedMs = android.os.SystemClock.elapsedRealtime() - loadStartedAtMs
      val remainMs = (LiveLoadErrorGraceMs - waitedMs).coerceAtLeast(0L)
      if (remainMs > 0) delay(remainMs)
      if (firstFrameMs == 0L) {
        errorText = lastError.message.orEmpty()
        qualityError = qualityFailedText
        android.util.Log.e(
          LiveRepository.LogTag,
          "load_failed_after_grace msg=${lastError.message} waited_ms=$waitedMs",
        )
      }
    }
  }

  // Source error 且首帧未到时，按备用 CDN 线路重建 MediaSource；不立刻显示红字。
  LaunchedEffect(sourceRetryTick) {
    if (sourceRetryTick == 0) return@LaunchedEffect
    val url = alternateUrls.getOrNull(activeAlternateIndex - 1) ?: return@LaunchedEffect
    val headers = playbackHeaders ?: return@LaunchedEffect
    errorText = ""
    pendingPlayerError = ""
    prepareStartedAtMs.longValue = android.os.SystemClock.elapsedRealtime()
    android.util.Log.i(
      LiveRepository.LogTag,
      "source_retry room=$roomId n=$sourceRetryCount url_index=$activeAlternateIndex " +
        "format=$streamFormat host=${runCatching { java.net.URI(url).host }.getOrDefault("?")}",
    )
    player.setMediaSource(buildLiveMediaSource(url, streamFormat.ifBlank { "ts" }, headers))
    player.prepare()
    player.playWhenReady = true
    playerPaused = false
  }

  // 回退链耗尽后的宽限期：期间首帧/READY 会清空 pendingPlayerError，红字不再出现。
  LaunchedEffect(pendingPlayerError) {
    val message = pendingPlayerError
    if (message.isBlank()) return@LaunchedEffect
    delay(LivePlayerErrorGraceMs)
    if (firstFrameMs == 0L &&
      player.playbackState != androidx.media3.common.Player.STATE_READY &&
      !player.isPlaying
    ) {
      errorText = message
      qualityError = qualityFailedText
      android.util.Log.e(LiveRepository.LogTag, "player_error_after_grace msg=$message")
    }
  }

  // 弹幕：开启时取 token 连长连接；关闭（或换房间）时断开并清屏。
  LaunchedEffect(roomId, danmakuEnabled) {
    danmakuUiGeneration.incrementAndGet()
    danmakuClient.disconnect()
    danmakuItems.clear()
    if (!danmakuEnabled) {
      return@LaunchedEffect
    }
    // FIX-LIVE-DANMAKU3：B 站把弹幕 token 与「取 token 时的身份」绑定。
    // 登录态下必须三件套一致（Cookie + auth 里的 uid + token），只带 Cookie 而 uid=0
    // 同样会被判定身份不符、101 后立刻 EOF。拿不到 mid 就整条走游客链路。
    val session = runCatching { appContainer.sessionStore.session.first() }.getOrNull()
    val loggedInMid = session?.mid?.takeIf { session.sessData?.isNotBlank() == true && it > 0L }
    val danmakuCookie = if (loggedInMid != null) {
      runCatching {
        com.kirin.bilitv.core.network.BiliHeaders.cookie(
          sessData = appContainer.sessionStore.sessData.first(),
          biliJct = appContainer.sessionStore.biliJct.first(),
          buvid3 = appContainer.sessionStore.buvid3.first(),
          buvid4 = appContainer.sessionStore.buvid4.first(),
        )
      }.getOrNull()
    } else {
      null
    }
    val danmuInfo =
      runCatching {
        var info: LiveDanmuInfo? = null
        // token 请求偶发 -352/超时；一次失败就整场置灰是“有时有、有时没有”的主因之一。
        for (attempt in 0..2) {
          info = runCatching { repository.getDanmuInfo(roomId, anonymous = loggedInMid == null) }.getOrNull()
          if (info?.token?.isNotBlank() == true && info?.primaryHost?.isNotBlank() == true) break
          if (attempt < 2) delay(1_500L * (attempt + 1))
        }
        info
      }.getOrNull()
    if (danmuInfo == null || danmuInfo.primaryHost.isBlank() || danmuInfo.token.isBlank()) {
      android.util.Log.e(LiveRepository.LogTag, "danmaku_info_unavailable room=$roomId")
      android.util.Log.i(LiveRepository.LogTag, "danmaku_state state=Unavailable reason=danmu_info_unavailable")
      // token / host 拿不到时仍允许用户关开一次弹幕触发重试，而不是永久置灰。
      danmakuState = LiveDanmakuState.Unavailable
      return@LaunchedEffect
    }
    danmakuState = LiveDanmakuState.Connecting
    danmakuClient.connect(
      hosts = danmuInfo.hosts.ifEmpty { listOf(danmuInfo.primaryHost) },
      port = danmuInfo.wssPort,
      plainPort = danmuInfo.wsPort,
      token = danmuInfo.token,
      roomId = roomId,
      uid = loggedInMid ?: 0L,
      cookie = danmakuCookie,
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
              // 直播不能真正“回到暂停点”继续：暂停时冻结当前画面，恢复时 seek 到直播边缘。
              playerPaused = !playerPaused
              if (playerPaused) {
                player.pause()
              } else {
                runCatching { player.seekToDefaultPosition() }
                player.play()
              }
            } else {
              val quality = qualities.getOrNull(panelIndex)
              if (quality == null) {
                // 弹幕不可用时允许关/开一次，触发 LaunchedEffect 重新取 token。
                danmakuEnabled = !danmakuEnabled
              } else if (quality.qn != currentQn) {
                currentQn = quality.qn
                panelVisible = false
              } else {
                panelVisible = false
              }
            }
            true
          }
          Key.Menu -> {
            panelVisible = !panelVisible
            if (panelVisible) {
              panelIndex = qualities.indexOfFirst { quality -> quality.qn == currentQn }.coerceAtLeast(0)
            }
            true
          }
          else -> false
        }
      }
      .focusRequester(focusRequester)
      .focusable(),
  ) {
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

    if (danmakuEnabled && danmakuItems.isEmpty() && !panelVisible) {
      Text(
        text = when (danmakuState) {
          LiveDanmakuState.Unavailable -> stringResource(R.string.live_player_danmaku_unavailable)
          LiveDanmakuState.Connecting -> stringResource(R.string.live_player_danmaku_connecting)
          LiveDanmakuState.Connected -> stringResource(R.string.live_player_danmaku_waiting)
        },
        color = if (danmakuState == LiveDanmakuState.Unavailable) BiliColors.TextTertiary else BiliColors.TextSecondary,
        fontSize = BiliTypography.PlayerStatus,
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(top = BiliSpacing.Xxl + BiliSpacing.Lg, end = BiliSpacing.Xl),
      )
    }

    // FIX-LIVE-DANMAKU-LAYOUT：弹幕落在左下角一小块半透明区域里滚动，不再压画面中间。
    if (danmakuEnabled && danmakuItems.isNotEmpty()) {
      LiveDanmakuRoller(
        items = danmakuItems,
        onExpired = { id -> danmakuItems.removeAll { it.id == id } },
        modifier = Modifier
          .align(Alignment.BottomStart)
          .padding(start = BiliSpacing.Xl, bottom = BiliSpacing.Xxl + BiliSpacing.Xl)
          .fillMaxWidth(LiveDanmakuWidthFraction)
          .height(LiveDanmakuLaneHeight * LiveDanmakuLaneCount),
      )
    }

    if (!panelVisible) {
      Text(
        text = if (playerPaused) {
          stringResource(R.string.live_player_paused)
        } else {
          stringResource(R.string.live_player_hint)
        },
        color = if (playerPaused) BiliColors.BiliPink else BiliColors.TextTertiary,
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

/** 直播弹幕的 UI 条目。id 只服务于滚动动画与回收，与弹幕内容无关。 */
private data class LiveDanmakuUiItem(
  val id: Long,
  val message: LiveDanmakuMessage,
)

/**
 * 左下角滚动弹幕区（FIX-LIVE-DANMAKU-LAYOUT）。
 *
 * 旧实现是右上角一列最多 8 行静态文字，宽 620dp，等于四百多像素横在画面中间；
 * 现在只在左下角占 40% 宽、4 条轨道的一小块半透明区域，每条从右边缘匀速滚到左边缘外，
 * 滚完就交给 [onExpired] 回收。画面主体不被遮挡，也不会有一堆文字定在中间不动。
 */
@Composable
private fun LiveDanmakuRoller(
  items: List<LiveDanmakuUiItem>,
  onExpired: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  BoxWithConstraints(
    modifier = modifier
      .clip(RoundedCornerShape(LiveDanmakuAreaCorner))
      .background(LiveDanmakuAreaBackdrop),
  ) {
    val density = LocalDensity.current
    val laneHeightPx = with(density) { LiveDanmakuLaneHeight.toPx() }
    val containerWidthPx = with(density) { maxWidth.toPx() }
    // 轨道轮转：新消息落到下一条轨道，同轨的两条天然错开，不必等前一条滚完。
    val laneCursor = remember { intArrayOf(0) }
    items.forEach { item ->
      key(item.id) {
        val lane = remember(item.id) {
          laneCursor[0].also { laneCursor[0] = (laneCursor[0] + 1) % LiveDanmakuLaneCount }
        }
        LiveDanmakuRollingLine(
          item = item,
          lane = lane,
          laneHeightPx = laneHeightPx,
          containerWidthPx = containerWidthPx,
          onExpired = onExpired,
        )
      }
    }
  }
}

@Composable
private fun LiveDanmakuRollingLine(
  item: LiveDanmakuUiItem,
  lane: Int,
  laneHeightPx: Float,
  containerWidthPx: Float,
  onExpired: (Long) -> Unit,
) {
  var textWidthPx by remember { mutableFloatStateOf(0f) }
  val progress = remember(item.id) { Animatable(1f) }
  LaunchedEffect(item.id, containerWidthPx) {
    if (containerWidthPx <= 0f) return@LaunchedEffect
    // 等文本量出宽度再起跑：宽度还是 0 就起跑的话，第一帧会按 0 算位移，左侧留半截。
    snapshotFlow { textWidthPx }.first { it > 0f }
    progress.snapTo(1f)
    progress.animateTo(
      targetValue = 0f,
      animationSpec = tween(durationMillis = LiveDanmakuRollDurationMs, easing = LinearEasing),
    )
    onExpired(item.id)
  }
  Row(
    modifier = Modifier
      .graphicsLayer {
        // progress=1 时整条在右边缘外，progress=0 时整条到左边缘外。
        translationX = progress.value * (containerWidthPx + textWidthPx) - textWidthPx
        translationY = lane * laneHeightPx
      }
      .height(LiveDanmakuLaneHeight)
      .onSizeChanged { textWidthPx = it.width.toFloat() },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Xs),
  ) {
    val shadowStyle = androidx.compose.ui.text.TextStyle(
      shadow = androidx.compose.ui.graphics.Shadow(
        color = androidx.compose.ui.graphics.Color(0xCC000000),
        offset = androidx.compose.ui.geometry.Offset(1f, 1f),
        blurRadius = 3f,
      ),
    )
    if (item.message.userName.isNotBlank()) {
      Text(
        text = item.message.userName + "：",
        color = BiliColors.BiliPink.copy(alpha = LiveDanmakuTextAlpha),
        fontSize = BiliTypography.BodySmall,
        maxLines = 1,
        softWrap = false,
        style = shadowStyle,
      )
    }
    Text(
      text = item.message.text,
      color = BiliColors.TextPrimary.copy(alpha = LiveDanmakuTextAlpha),
      fontSize = BiliTypography.BodySmall,
      maxLines = 1,
      softWrap = false,
      style = shadowStyle,
    )
  }
}
