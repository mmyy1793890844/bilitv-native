package com.kirin.bilitv.ui.search

import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.network.SearchVideoPage

/**
 * 搜索结果合并的纯策略，抽出以便单测锁住「加载更多」的边界：
 * 下一页按 bvid 去重；若去重后没有任何新增视频，必须结束分页，避免无限转圈。
 */
internal object SearchPaginationPolicy {
  fun appendUniqueByBvid(
    currentVideos: List<VideoSummary>,
    incomingVideos: List<VideoSummary>,
  ): List<VideoSummary> {
    if (incomingVideos.isEmpty()) return currentVideos
    val knownBvids = currentVideos.mapTo(mutableSetOf()) { video -> video.bvid }
    return currentVideos + incomingVideos.filter { video -> knownBvids.add(video.bvid) }
  }

  fun mergeNextPage(
    current: SearchResultState.Success,
    pageToLoad: Int,
    incoming: SearchVideoPage,
  ): SearchResultState.Success {
    val mergedVideos = appendUniqueByBvid(current.videos, incoming.videos)
    return current.copy(
      videos = mergedVideos,
      nextPage = pageToLoad + 1,
      loadingMore = false,
      endReached = !incoming.hasMore || mergedVideos.size == current.videos.size,
      loadMoreError = "",
    )
  }
}