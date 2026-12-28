package com.kirin.bilitv.ui.search

import com.kirin.bilitv.core.model.VideoSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFocusPolicyTest {
  @Test
  fun clearResetsToFirstResult() {
    val state = SearchFocusState().apply {
      focusFirstResult = false
      focusedResultIndex = 9
      focusedResultKey = "BV9"
    }

    state.clear()

    assertTrue(state.focusFirstResult)
    assertEquals(0, state.focusedResultIndex)
    assertEquals("", state.focusedResultKey)
  }

  @Test
  fun sortChangeDoesNotRequestFirstResultFocus() {
    val state = SearchFocusState().apply { clear() }

    state.resetForSortChange()

    assertFalse(state.focusFirstResult)
    assertEquals(0, state.focusedResultIndex)
    assertEquals("", state.focusedResultKey)
  }

  @Test
  fun resolveFocusIndexFindsMovedVideoAfterLoadingMore() {
    val videos = (1..30).map { index -> video("BV$index") }

    // 加载更多前焦点在第 20 个；追加下一页后同一 bvid 仍在索引 19，而不是掉回第 0 个。
    assertEquals(19, videos.resolveFocusIndex(focusKey = "BV20", fallbackIndex = 0))
  }

  @Test
  fun resolveFocusIndexFallsBackToClampedIndexWhenFocusedVideoDisappears() {
    val videos = listOf(video("BV1"), video("BV2"))

    assertEquals(1, videos.resolveFocusIndex(focusKey = "BV-GONE", fallbackIndex = 8))
    assertEquals(0, videos.resolveFocusIndex(focusKey = "", fallbackIndex = -3))
  }

  @Test
  fun focusKeyFallsBackToCidAndHistoryPageWhenBvidBlank() {
    val videos = listOf(
      video("", cid = 123L),
      video("", historyPage = 2),
      video("BV2"),
    )

    assertEquals(0, videos.resolveFocusIndex(focusKey = "cid-123", fallbackIndex = 2))
    assertEquals(1, videos.resolveFocusIndex(focusKey = "p-2", fallbackIndex = 0))
    assertEquals(2, videos.resolveFocusIndex(focusKey = "BV2", fallbackIndex = 0))
  }

  private fun video(
    bvid: String,
    cid: Long = 0L,
    historyPage: Int = 0,
  ) = VideoSummary(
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
    cid = cid,
    historyPage = historyPage,
  )
}