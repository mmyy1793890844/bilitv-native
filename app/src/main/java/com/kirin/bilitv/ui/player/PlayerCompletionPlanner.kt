package com.kirin.bilitv.ui.player

import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.player.PlaybackRequest
import com.kirin.bilitv.core.player.PlaybackVideoMetadata
import com.kirin.bilitv.core.player.withPlaybackEpisode

internal data class PlayerNextEpisodeCompletion(
  val request: PlaybackRequest,
  val title: String,
)

internal fun PlaybackRequest.nextEpisodeCompletion(
  metadata: PlaybackVideoMetadata?,
  selectedQualityId: Int?,
): PlayerNextEpisodeCompletion? {
  // 电影多版本（原版/中文）是同一部片的两个配音版本，播完原版不能自动跳去中文。
  if (metadata?.pgcMultiVersion == true) return null
  val pages = metadata?.pages.orEmpty()
  val currentIndex = pages.indexOfFirst { episode ->
    (pgcEpId > 0L && episode.pgcEpId == pgcEpId) || episode.cid == cid ||
      (historyPage > 0 && episode.page == historyPage)
  }
  val nextEpisode = pages.getOrNull(currentIndex + 1) ?: return null
  val nextRequest = withPlaybackEpisode(
    episode = nextEpisode,
    metadata = metadata,
    selectedQualityId = selectedQualityId,
  )
  return PlayerNextEpisodeCompletion(
    request = nextRequest,
    title = nextEpisode.title.ifBlank { nextRequest.title },
  )
}

internal fun List<VideoSummary>.firstCompletionRelatedVideo(currentBvid: String): VideoSummary? {
  return firstOrNull { video -> !video.bvid.equals(currentBvid, ignoreCase = true) }
}
