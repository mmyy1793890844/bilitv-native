package com.kirin.bilitv.core.pgc

import com.kirin.bilitv.core.model.VideoSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PgcVersionSelectionTest {
  @Test
  fun movieWithOriginalAndChineseIsMultiVersion() {
    val detail = PgcSeasonDetail(
      seasonId = 46265L,
      seasonType = 2,
      title = "头脑特工队",
      episodes = listOf(
        episode(809027L, "原版"),
        episode(809028L, "中文"),
      ),
    )

    assertTrue(detail.hasMultipleVersions)
  }

  @Test
  fun movieWithThreeDubsIsMultiVersion() {
    val detail = PgcSeasonDetail(
      seasonId = 47248L,
      seasonType = 2,
      title = "功夫熊猫4",
      episodes = listOf(
        episode(823366L, "原版"),
        episode(823367L, "中文版"),
        episode(823368L, "粤配版"),
      ),
    )

    assertTrue(detail.hasMultipleVersions)
  }

  @Test
  fun movieWithSingleFeatureIsNotMultiVersion() {
    val detail = PgcSeasonDetail(
      seasonId = 44757L,
      seasonType = 2,
      title = "功夫熊猫3",
      episodes = listOf(episode(738567L, "正片")),
    )

    assertFalse(detail.hasMultipleVersions)
  }

  @Test
  fun bangumiEpisodesAreNotTreatedAsVersions() {
    val detail = PgcSeasonDetail(
      seasonId = 109849L,
      seasonType = 1,
      title = "功夫熊猫：神龙骑士 第一季 中文配音",
      episodes = (1..23).map { index -> episode(2098380L + index, index.toString()) },
    )

    assertFalse(detail.hasMultipleVersions)
  }

  @Test
  fun nonMovieWithAllVersionTitlesIsMultiVersion() {
    val detail = PgcSeasonDetail(
      seasonId = 90001L,
      seasonType = 3,
      title = "测试纪录片",
      episodes = listOf(
        episode(1L, "原版"),
        episode(2L, "中文配音"),
      ),
    )

    assertTrue(detail.hasMultipleVersions)
  }

  @Test
  fun withPgcEpisodeCarriesSelectedEpisodeAndVersionTitle() {
    val detail = PgcSeasonDetail(
      seasonId = 46265L,
      seasonType = 2,
      title = "头脑特工队",
      episodes = listOf(
        episode(809027L, "原版", bvid = "BV1NG411z7L8", cid = 1388863060L),
        episode(809028L, "中文", bvid = "BV1Pw411V7N6", cid = 1388541374L),
      ),
    )
    val source = VideoSummary(
      bvid = "",
      title = "头脑特工队",
      pic = "",
      ownerName = "",
      ownerFace = "",
      ownerMid = 0L,
      view = 0,
      danmaku = 0,
      duration = 0,
      pubdate = 0L,
      badge = "",
      pgcSeasonId = 46265L,
      pgcEpId = 809027L,
    )

    val picked = source.withPgcEpisode(detail, detail.episodes[1])

    assertEquals("BV1Pw411V7N6", picked.bvid)
    assertEquals(1388541374L, picked.cid)
    assertEquals(809028L, picked.pgcEpId)
    assertEquals("头脑特工队 · 中文", picked.title)
    // 播放前仍会走一次季详情校验，避免历史 oid=season_id 时把季 id 当 ep_id 取流。
    assertTrue(picked.needsPgcResolve)
  }

  private fun episode(
    epId: Long,
    title: String,
    bvid: String = "BV1TEST$epId",
    cid: Long = 100000L + epId,
  ): PgcEpisode {
    return PgcEpisode(epId = epId, bvid = bvid, cid = cid, title = title)
  }
}