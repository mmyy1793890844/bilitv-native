package com.kirin.bilitv.ui.search

import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.network.SearchVideoPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPaginationPolicyTest {
  @Test
  fun mergeNextPageAppendsNewVideosAndAdvancesPage() {
    val first = listOf(video("BV001"), video("BV002"))
    val state = successState(first, nextPage = 2)
    val next = SearchVideoPage(
      videos = listOf(video("BV003"), video("BV004")),
      hasMore = true,
    )

    val merged = SearchPaginationPolicy.mergeNextPage(state, pageToLoad = 2, incoming = next)

    assertEquals(listOf("BV001", "BV002", "BV003", "BV004"), merged.videos.map { it.bvid })
    assertEquals(3, merged.nextPage)
    assertFalse(merged.loadingMore)
    assertFalse(merged.endReached)
  }

  @Test
  fun duplicateOnlyNextPageEndsPaginationToAvoidEndlessLoading() {
    val state = successState(listOf(video("BV001")), nextPage = 2)
    val next = SearchVideoPage(
      videos = listOf(video("BV001")),
      hasMore = true,
    )

    val merged = SearchPaginationPolicy.mergeNextPage(state, pageToLoad = 2, incoming = next)

    assertEquals(1, merged.videos.size)
    assertTrue(merged.endReached)
  }

  @Test
  fun incomingHasMoreFalseEndsPaginationEvenWithNewVideos() {
    val state = successState(listOf(video("BV001")), nextPage = 2)
    val next = SearchVideoPage(
      videos = listOf(video("BV002")),
      hasMore = false,
    )

    val merged = SearchPaginationPolicy.mergeNextPage(state, pageToLoad = 2, incoming = next)

    assertEquals(2, merged.videos.size)
    assertTrue(merged.endReached)
  }

  private fun successState(
    videos: List<VideoSummary>,
    nextPage: Int,
  ) = SearchResultState.Success(
    videos = videos,
    nextPage = nextPage,
    loadingMore = true,
    endReached = false,
    loadMoreError = "",
  )

  private fun video(bvid: String) = VideoSummary(
    bvid = bvid,
    title = "title-$bvid",
    pic = "",
    ownerName = "up",
    ownerFace = "",
    ownerMid = 0L,
    view = 0,
    danmaku = 0,
    duration = 60,
    pubdate = 0L,
    badge = "",
  )
}