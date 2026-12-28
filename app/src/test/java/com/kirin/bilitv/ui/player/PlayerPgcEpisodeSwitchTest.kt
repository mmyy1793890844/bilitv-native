package com.kirin.bilitv.ui.player

import com.kirin.bilitv.core.player.PlaybackEpisode
import com.kirin.bilitv.core.player.PlaybackRequest
import com.kirin.bilitv.core.player.PlaybackVideoMetadata
import com.kirin.bilitv.core.player.withPlaybackEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerPgcEpisodeSwitchTest {
  @Test
  fun nextEpisodeUpdatesPgcEpIdCidAndBvidTogether() {
    val metadata = metadata(
      multiVersion = false,
      episodes = listOf(
        page(cid = 31996448664L, epId = 2098389L, title = "1 大师出手"),
        page(cid = 31996510947L, epId = 2098390L, title = "2 第二集"),
      ),
    )
    val current = PlaybackRequest(
      bvid = "BV1cLeXzXExn",
      cid = 31996448664L,
      title = "大头图图 第一季",
      pgcEpId = 2098389L,
      pgcSeasonId = 109849L,
    )

    val next = current.nextEpisodeCompletion(metadata, selectedQualityId = 80)
    val request = next!!.request

    assertEquals(31996510947L, request.cid)
    assertEquals(2098390L, request.pgcEpId)
    assertEquals("BV1cLeXzXExn", request.bvid)
    assertEquals(46265L, request.pgcSeasonId)
    assertEquals(80, request.preferredQualityId)
    assertEquals("2 第二集", next.title)
  }

  @Test
  fun multiVersionMovieDoesNotAutoPlayAnotherLanguage() {
    val metadata = metadata(
      multiVersion = true,
      episodes = listOf(
        page(cid = 1388863060L, epId = 809027L, title = "原版"),
        page(cid = 1388541374L, epId = 809028L, title = "中文"),
      ),
    )
    val original = PlaybackRequest(
      bvid = "BV1NG411z7L8",
      cid = 1388863060L,
      title = "头脑特工队",
      pgcEpId = 809027L,
      pgcSeasonId = 46265L,
    )

    assertNull(original.nextEpisodeCompletion(metadata, selectedQualityId = 80))
  }

  @Test
  fun episodeSelectionSyncsVersionTitleAndIds() {
    val metadata = metadata(
      multiVersion = true,
      episodes = listOf(
        page(cid = 1388863060L, epId = 809027L, title = "原版"),
        page(cid = 1388541374L, epId = 809028L, title = "中文"),
      ),
    )
    val original = PlaybackRequest(
      bvid = "BV1NG411z7L8",
      cid = 1388863060L,
      title = "头脑特工队",
      pgcEpId = 809027L,
      pgcSeasonId = 46265L,
    )

    // 同一部电影切换配音版本时，ep_id/cid/title 必须一起换。
    assertNull(original.nextEpisodeCompletion(metadata, null))
    val picked = original.withPlaybackEpisode(
      episode = metadata.pages[1],
      metadata = metadata,
      selectedQualityId = 80,
    )
    assertEquals(1388541374L, picked.cid)
    assertEquals(809028L, picked.pgcEpId)
    assertEquals("测试影片 · 中文", picked.title)
    assertEquals(80, picked.preferredQualityId)
  }

  private fun metadata(
    multiVersion: Boolean,
    episodes: List<PlaybackEpisode>,
  ): PlaybackVideoMetadata {
    return PlaybackVideoMetadata(
      aid = 0L,
      bvid = "BV1NG411z7L8",
      cid = episodes.first().cid,
      title = "测试影片",
      ownerName = "",
      ownerFace = "",
      ownerMid = 0L,
      viewCount = 0,
      danmakuCount = 0,
      pubdate = 0L,
      pages = episodes,
      pgcMultiVersion = multiVersion,
      pgcSeasonId = 46265L,
      pgcSeasonType = 2,
    )
  }

  private fun page(cid: Long, epId: Long, title: String): PlaybackEpisode {
    return PlaybackEpisode(
      cid = cid,
      page = 1,
      title = title,
      durationSeconds = 0,
      pgcEpId = epId,
      bvid = "BV1cLeXzXExn",
    )
  }
}