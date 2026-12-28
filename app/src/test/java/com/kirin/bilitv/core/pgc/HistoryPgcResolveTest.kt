package com.kirin.bilitv.core.pgc

import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.network.VideoSummaryMappers
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryPgcResolveTest {
  @Test
  fun parsesEpIdFromPgcRedirectUrl() {
    assertEquals(
      809027L,
      parsePgcEpIdFromRedirectUrl("https://www.bilibili.com/bangumi/play/ep809027?theme=movie"),
    )
    assertEquals(null, parsePgcEpIdFromRedirectUrl("https://www.bilibili.com/video/BV1NG411z7L8"))
  }

  @Test
  fun historyMovieFromOfficialAccountResolvesPgcEvenWhenOidIsZero() {
    val json = kotlinx.serialization.json.Json.parseToJsonElement(
      """
      {
        "title": "【头脑特工队】脑洞大开！引爆情绪大冒险",
        "cover": "https://i0.hdslb.com/cover.jpg",
        "author_name": "哔哩哔哩电影",
        "author_mid": 15773384,
        "badge": "电影",
        "progress": 120,
        "view_at": 1798000000,
        "history": {
          "business": "archive",
          "oid": 0,
          "bvid": "BV1NG411z7L8",
          "cid": 1388863060,
          "page": 1
        }
      }
      """.trimIndent(),
    ).jsonObject

    val video = VideoSummaryMappers.fromHistory(json)

    assertFalse(video.needsPgcResolve)
    assertTrue(video.shouldResolvePgcByBvid)
    assertEquals("BV1NG411z7L8", video.bvid)
    assertEquals(1388863060L, video.cid)
  }

  @Test
  fun historyMovieWithPgcIdDoesNotNeedBvidFallback() {
    val json = kotlinx.serialization.json.Json.parseToJsonElement(
      """
      {
        "title": "【头脑特工队】脑洞大开！引爆情绪大冒险",
        "author_name": "哔哩哔哩电影",
        "history": {
          "business": "pgc",
          "oid": 46265,
          "bvid": "BV1NG411z7L8",
          "cid": 1388863060,
          "page": 1
        }
      }
      """.trimIndent(),
    ).jsonObject

    val video = VideoSummaryMappers.fromHistory(json)

    assertTrue(video.needsPgcResolve)
    assertFalse(video.shouldResolvePgcByBvid)
    assertEquals(46265L, video.pgcSeasonId)
    assertEquals(46265L, video.pgcEpId)
  }

  @Test
  fun normalUgcHistoryIsNotTreatedAsPgc() {
    val json = kotlinx.serialization.json.Json.parseToJsonElement(
      """
      {
        "title": "普通视频",
        "author_name": "普通UP主",
        "badge": "投稿视频",
        "history": {
          "business": "archive",
          "oid": 123456789,
          "bvid": "BV1xx411c7mD",
          "cid": 987654321,
          "page": 1
        }
      }
      """.trimIndent(),
    ).jsonObject

    val video = VideoSummaryMappers.fromHistory(json)

    assertFalse(video.needsPgcResolve)
    assertFalse(video.shouldResolvePgcByBvid)
  }
}