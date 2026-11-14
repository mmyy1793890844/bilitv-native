package com.kirin.bilitv.ui.featured

import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.player.BiliMediaDataSourceFactory
import com.kirin.bilitv.core.player.PlaybackCodecPreference
import com.kirin.bilitv.core.player.PlaybackQualityPreference
import com.kirin.bilitv.core.player.PlaybackRepository
import com.kirin.bilitv.core.player.PlaybackRequest
import com.kirin.bilitv.core.settings.FeaturedCompletionBehavior
import com.kirin.bilitv.ui.player.buildDashMediaItem
import com.kirin.bilitv.ui.theme.BiliColors
import okhttp3.OkHttpClient

/**
 * 精选页内嵌播放器（抖音式：就地播放、上下切片即播）。
 *
 * 约定（见 AGENTS.md）：
 * - 只用裸 SurfaceView 承载画面，不套 PlayerView，不做圆角/透明/缩放/采样；
 * - 播放器生命周期绑定当前条目，切条时先 release 上一个，避免双解码器叠加；
 * - 取流复用 PlaybackRepository.getPlaybackInfo（mcdn→httpCdn 回退与诊断日志保持原样）。
 */
@Composable
internal fun FeaturedInlinePlayer(
  video: VideoSummary,
  playbackRepository: PlaybackRepository,
  playbackHttpClient: OkHttpClient,
  codecPreference: PlaybackCodecPreference,
  qualityPreference: PlaybackQualityPreference,
  completionBehavior: FeaturedCompletionBehavior,
  manualNextToken: Int,
  onAutoNext: () -> Unit,
  onStateText: (String) -> Unit = {},
) {
  val context = LocalContext.current
  val player = remember { ExoPlayer.Builder(context).build() }
  var pendingManualNext by remember { mutableStateOf(false) }
  val latestAutoNext by rememberUpdatedState(onAutoNext)

  DisposableEffect(player) {
    onDispose { player.release() }
  }

  DisposableEffect(player, completionBehavior) {
    val listener = object : Player.Listener {
      override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState != Player.STATE_ENDED) {
          return
        }
        when (completionBehavior) {
          FeaturedCompletionBehavior.Loop -> {
            player.seekTo(0L)
            player.play()
          }
          FeaturedCompletionBehavior.AutoNext -> latestAutoNext()
          FeaturedCompletionBehavior.Manual -> pendingManualNext = true
        }
      }
    }
    player.addListener(listener)
    onDispose { player.removeListener(listener) }
  }

  // 手动模式：播完后收到确认键（manualNextToken 递增）才切下一条。
  LaunchedEffect(manualNextToken) {
    if (manualNextToken > 0 && pendingManualNext && completionBehavior == FeaturedCompletionBehavior.Manual) {
      pendingManualNext = false
      latestAutoNext()
    }
  }

  LaunchedEffect(video.bvid, codecPreference, qualityPreference) {
    pendingManualNext = false
    player.stop()
    player.clearMediaItems()
    onStateText("")
    // 推荐流（fresh_idx）不保证带 cid；缺 cid 时先按 bvid 解析，否则 playurl 会报 -400 请求错误。
    val inlineCid = video.cid.takeIf { cid -> cid > 0L } ?: playbackRepository.resolveCid(video.bvid)
    if (inlineCid <= 0L) {
      onStateText(InlineMissingCidMessage)
      return@LaunchedEffect
    }
    val info = runCatching {
      playbackRepository.getPlaybackInfo(
        request = video.toInlinePlaybackRequest(cid = inlineCid),
        codecPreference = codecPreference,
        qualityPreference = qualityPreference,
      )
    }.getOrElse { error ->
      onStateText(error.message.orEmpty())
      return@LaunchedEffect
    }
    val mediaSource = DashMediaSource.Factory(
      DefaultDataSource.Factory(
        context,
        BiliMediaDataSourceFactory(
          client = playbackHttpClient,
          headers = info.headers,
        ).create(),
      ),
    ).createMediaSource(buildDashMediaItem(info))
    player.setMediaSource(mediaSource)
    player.prepare()
    player.play()
    onStateText(info.selectedQuality.description)
  }

  Box(modifier = Modifier.fillMaxSize().background(BiliColors.Surface)) {
    AndroidView(
      factory = { viewContext ->
        SurfaceView(viewContext).also { view -> player.setVideoSurfaceView(view) }
      },
      modifier = Modifier.fillMaxSize(),
    )
  }
}

/** 精选页内嵌播放用：不续播历史进度，点进去从 0 开始（刷抖音手感）。 */
private const val InlineMissingCidMessage = "无法解析该视频 cid"

private fun VideoSummary.toInlinePlaybackRequest(cid: Long): PlaybackRequest {
  return PlaybackRequest(
    bvid = bvid,
    cid = cid,
    title = title,
    ownerName = ownerName,
    ownerFace = ownerFace,
    ownerMid = ownerMid,
    viewCount = view,
    danmakuCount = danmaku,
    pubdate = pubdate,
  )
}
