package com.kirin.bilitv.ui.player

import com.kirin.bilitv.core.logging.BiliLog

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kirin.bilitv.core.player.PlaybackCodecPreference
import com.kirin.bilitv.core.player.PlaybackInfo
import com.kirin.bilitv.core.player.PlaybackQuality
import com.kirin.bilitv.core.player.PlaybackQualityPreference
import com.kirin.bilitv.core.player.PlaybackRepository
import com.kirin.bilitv.core.player.PlaybackRequest
import com.kirin.bilitv.core.player.PlaybackTrack
import com.kirin.bilitv.core.player.PlaybackVideoMetadata
import com.kirin.bilitv.core.player.withPlaybackEpisode
import kotlinx.coroutines.CancellationException

internal data class PlayerLoadViewState(
  val activeRequest: PlaybackRequest,
  val displayRequest: PlaybackRequest,
  val screenState: PlayerScreenState,
  val metadata: PlaybackVideoMetadata?,
  val selectedQuality: PlaybackQuality?,
  val retryToken: Long,
)

internal sealed interface PlayerScreenState {
  data object Loading : PlayerScreenState
  data class Ready(
    val info: PlaybackInfo,
    val startPositionMs: Long,
  ) : PlayerScreenState
  data class Failed(val message: String) : PlayerScreenState
}

internal class PlayerLoadStateHolder(
  initialRequest: PlaybackRequest,
  private val playbackRepository: PlaybackRepository,
) {
  var viewState by mutableStateOf(
    PlayerLoadViewState(
      activeRequest = initialRequest,
      displayRequest = initialRequest,
      screenState = PlayerScreenState.Loading,
      metadata = null,
      selectedQuality = null,
      retryToken = 0L,
    ),
  )
    private set

  suspend fun load(
    codecPreference: PlaybackCodecPreference,
    qualityPreference: PlaybackQualityPreference,
    missingCidMessage: String,
    emptyTracksMessage: String,
  ): PlayerScreenState.Ready? {
    val loadRequest = viewState.activeRequest
    viewState = viewState.copy(screenState = PlayerScreenState.Loading)
    return try {
      val videoMetadata = fetchVideoMetadata(loadRequest)
      if (viewState.activeRequest != loadRequest) return null
      viewState = viewState.copy(metadata = videoMetadata)

      var effectiveRequest = loadRequest.withNextHistoryEpisodeIfNeeded(videoMetadata)
      if (effectiveRequest.canUseLatestSavedProgress()) {
        val latestSavedProgress = playbackRepository.getLatestSavedProgress(effectiveRequest.bvid)
        val latestSavedCid = latestSavedProgress?.cid?.takeIf { savedCid ->
          savedCid > 0L && videoMetadata.hasEpisodeCid(savedCid)
        }
        if (latestSavedCid != null) {
          effectiveRequest = effectiveRequest.withEpisodeCid(videoMetadata, latestSavedCid)
        }
      }

      // PGC 历史 oid 可能只是季 id，历史 cid 对应的才是真正要续播的一集；
      // cid 不在当前季分集列表里时退回元数据解析出的当前集，避免拿错 cid 配错 ep_id。
      val requestCid = effectiveRequest.cid.takeIf { cid -> cid > 0L }
      val cidInMetadata = requestCid != null && videoMetadata?.pages?.any { episode -> episode.cid == requestCid } == true
      val cid = (if (videoMetadata?.pgcMultiVersion == true || videoMetadata?.pages?.any { it.pgcEpId > 0L } == true) {
        requestCid.takeIf { cidInMetadata } ?: videoMetadata?.cid?.takeIf { it > 0L }
      } else {
        requestCid
      })
        ?: videoMetadata?.cid?.takeIf { it > 0L }
        ?: playbackRepository.resolveCid(effectiveRequest.bvid)
      if (cid <= 0L) {
        fail(missingCidMessage)
        return null
      }

      val resolvedRequest = effectiveRequest.withResolvedMetadata(
        metadata = videoMetadata,
        cid = cid,
      )
      if (viewState.activeRequest != loadRequest) return null
      viewState = viewState.copy(displayRequest = resolvedRequest)

      val info = playbackRepository.getPlaybackInfo(
        request = resolvedRequest,
        codecPreference = codecPreference,
        qualityPreference = qualityPreference,
      )
      if (info.videoTracks.isEmpty() || info.audioTracks.isEmpty()) {
        // 2026-12-25：PGC 试看/非 DASH 片源只给 durl 直链（progressiveUrl），不算空轨。
        if (info.progressiveUrl.isBlank()) {
          fail(emptyTracksMessage)
          return null
        }
      }

      val requestedStartPositionMs = if (resolvedRequest.preferredQualityId != null || resolvedRequest.forceStartPosition) {
        resolvedRequest.startPositionMs
      } else {
        playbackRepository.getSavedProgress(info.bvid, info.cid)?.positionMs
          ?: resolvedRequest.startPositionMs
      }
      val readyState = PlayerScreenState.Ready(
        info = info,
        startPositionMs = requestedStartPositionMs,
      )
      if (viewState.activeRequest == loadRequest) {
        viewState = viewState.copy(
          screenState = readyState,
          selectedQuality = info.selectedQuality,
        )
      }
      readyState
    } catch (error: CancellationException) {
      throw error
    } catch (error: Exception) {
      fail(error.message.orEmpty())
      null
    }
  }

  fun retry() {
    viewState = viewState.copy(
      screenState = PlayerScreenState.Loading,
      retryToken = viewState.retryToken + 1L,
    )
  }

  fun fail(message: String) {
    viewState = viewState.copy(screenState = PlayerScreenState.Failed(message))
  }

  fun startPlaybackRequest(nextRequest: PlaybackRequest, clearMetadata: Boolean) {
    viewState = viewState.copy(
      activeRequest = nextRequest,
      displayRequest = nextRequest,
      screenState = PlayerScreenState.Loading,
      metadata = if (clearMetadata) null else viewState.metadata,
      selectedQuality = if (nextRequest.preferredQualityId == null) null else viewState.selectedQuality,
    )
  }

  fun selectQuality(quality: PlaybackQuality, startPositionMs: Long) {
    viewState = viewState.copy(
      activeRequest = viewState.activeRequest.copy(
        startPositionMs = startPositionMs,
        preferredQualityId = quality.id,
      ),
      screenState = PlayerScreenState.Loading,
      selectedQuality = quality,
    )
  }

  suspend fun resolveDisplayMetadata(): PlaybackVideoMetadata? {
    viewState.metadata?.let { metadata -> return metadata }
    val request = viewState.displayRequest
    val videoMetadata = try {
      playbackRepository.getVideoMetadata(request)
    } catch (error: CancellationException) {
      throw error
    } catch (error: Exception) {
      BiliLog.w(PlayerUpVideosLogTag, "metadata resolve failed bvid=${request.bvid}: ${error.toLogBrief()}")
      null
    } ?: return null
    if (viewState.displayRequest == request) {
      applyResolvedMetadata(videoMetadata)
    }
    return videoMetadata
  }

  private fun applyResolvedMetadata(videoMetadata: PlaybackVideoMetadata): PlaybackRequest {
    val resolved = viewState.displayRequest.withResolvedMetadata(
      metadata = videoMetadata,
      cid = viewState.displayRequest.cid.takeIf { it > 0L } ?: videoMetadata.cid,
    )
    viewState = viewState.copy(
      metadata = videoMetadata,
      displayRequest = resolved,
    )
    return resolved
  }

  private suspend fun fetchVideoMetadata(request: PlaybackRequest): PlaybackVideoMetadata? {
    return try {
      playbackRepository.getVideoMetadata(request)
    } catch (error: CancellationException) {
      throw error
    } catch (_: Exception) {
      null
    }
  }
}

private fun PlaybackRequest.withNextHistoryEpisodeIfNeeded(
  metadata: PlaybackVideoMetadata?,
): PlaybackRequest {
  if (!advanceToNextHistoryEpisode || metadata == null) return this
  if (metadata.pgcMultiVersion) return this
  val currentIndex = metadata.pages.indexOfFirst { episode ->
    (pgcEpId > 0L && episode.pgcEpId == pgcEpId) || (cid > 0L && episode.cid == cid) ||
      (historyPage > 0 && episode.page == historyPage)
  }
  val nextEpisode = metadata.pages.getOrNull(currentIndex + 1) ?: return this
  return withPlaybackEpisode(episode = nextEpisode, metadata = metadata)
}

private fun PlaybackRequest.withEpisodeCid(
  metadata: PlaybackVideoMetadata?,
  cid: Long,
): PlaybackRequest {
  val episode = metadata?.pages?.firstOrNull { it.cid == cid }
  return if (episode != null) {
    withPlaybackEpisode(episode = episode, metadata = metadata, selectedQualityId = preferredQualityId)
      .copy(startPositionMs = startPositionMs, forceStartPosition = forceStartPosition)
  } else {
    copy(cid = cid)
  }
}

private fun PlaybackRequest.canUseLatestSavedProgress(): Boolean {
  return bvid.isNotBlank() && preferredQualityId == null && !forceStartPosition
}

private fun PlaybackVideoMetadata?.hasEpisodeCid(cid: Long): Boolean {
  if (cid <= 0L) return false
  if (this == null) return true
  return pages.isEmpty() || pages.any { episode -> episode.cid == cid }
}

private fun PlaybackRequest.withResolvedMetadata(
  metadata: PlaybackVideoMetadata?,
  cid: Long,
): PlaybackRequest {
  val episode = metadata?.pages?.firstOrNull { it.cid == cid }
  return copy(
    cid = cid,
    bvid = episode?.bvid?.takeIf { it.isNotBlank() } ?: bvid,
    // 2026-12-27：选集/历史续播换 cid 时必须同步 ep_id，否则 PGC playurl 会拿旧 ep_id 取流。
    pgcEpId = episode?.pgcEpId?.takeIf { it > 0L } ?: pgcEpId,
    pgcSeasonId = metadata?.pgcSeasonId?.takeIf { it > 0L } ?: pgcSeasonId,
    aid = aid.takeIf { it > 0L } ?: metadata?.aid ?: 0L,
    title = title.ifBlank { metadata?.title.orEmpty() },
    ownerName = ownerName.ifBlank { metadata?.ownerName.orEmpty() },
    ownerFace = ownerFace.ifBlank { metadata?.ownerFace.orEmpty() },
    ownerMid = ownerMid.takeIf { it > 0L } ?: metadata?.ownerMid ?: 0L,
    viewCount = viewCount.takeIf { it > 0 } ?: metadata?.viewCount ?: 0,
    danmakuCount = danmakuCount.takeIf { it > 0 } ?: metadata?.danmakuCount ?: 0,
    pubdate = pubdate.takeIf { it > 0L } ?: metadata?.pubdate ?: 0L,
  )
}

internal fun PlaybackTrack.codecLabel(): String {
  return codecs.codecLabelFromCodecs().orEmpty()
}

internal fun String.codecLabelFromCodecs(): String? {
  return when {
    contains("av01", ignoreCase = true) -> "AV1"
    contains("hev", ignoreCase = true) || contains("hvc", ignoreCase = true) -> "H.265"
    contains("avc", ignoreCase = true) -> "H.264"
    else -> null
  }
}
