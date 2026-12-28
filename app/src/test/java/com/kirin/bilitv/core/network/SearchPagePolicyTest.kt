package com.kirin.bilitv.core.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPagePolicyTest {
  @Test
  fun aiSearchFirstPageWith18FilteredVideosStillHasMoreByNumPages() {
    // 1.3.33 回归：搜 AI 第一页原始 20 条里混入 2 条课程卡片，过滤后 18 条；
    // numPages=50 时不能误判「已显示全部 18 条」。
    assertTrue(
      SearchPagePolicy.resolveHasMore(
        page = 1,
        numPages = 50,
        nextPage = 2,
        rawResultCount = 20,
      ),
    )
  }

  @Test
  fun nextPageMetadataIsUsedWhenNumPagesIsMissing() {
    assertTrue(
      SearchPagePolicy.resolveHasMore(
        page = 1,
        numPages = 0,
        nextPage = 2,
        rawResultCount = 10,
      ),
    )
    assertFalse(
      SearchPagePolicy.resolveHasMore(
        page = 2,
        numPages = 0,
        nextPage = 2,
        rawResultCount = 20,
      ),
    )
  }

  @Test
  fun fallbackUsesRawResultCountWhenMetadataMissing() {
    assertTrue(
      SearchPagePolicy.resolveHasMore(
        page = 1,
        numPages = 0,
        nextPage = 0,
        rawResultCount = 20,
      ),
    )
    assertFalse(
      SearchPagePolicy.resolveHasMore(
        page = 1,
        numPages = 0,
        nextPage = 0,
        rawResultCount = 19,
      ),
    )
  }

  @Test
  fun emptyRawResultsAlwaysEndPagination() {
    assertFalse(
      SearchPagePolicy.resolveHasMore(
        page = 1,
        numPages = 9,
        nextPage = 2,
        rawResultCount = 0,
      ),
    )
  }

  @Test
  fun reachingLastNumPagesEndsPagination() {
    assertFalse(
      SearchPagePolicy.resolveHasMore(
        page = 50,
        numPages = 50,
        nextPage = 0,
        rawResultCount = 20,
      ),
    )
  }
}