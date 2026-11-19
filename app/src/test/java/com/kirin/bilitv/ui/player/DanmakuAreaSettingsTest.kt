package com.kirin.bilitv.ui.player

import com.kirin.bilitv.R
import com.kirin.bilitv.core.player.DanmakuSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DanmakuAreaSettingsTest {
  @Test
  fun labelsMatchEveryCanonicalAreaStep() {
    val expected = listOf(
      R.string.player_area_sixth,
      R.string.player_area_quarter,
      R.string.player_area_half,
      R.string.player_area_three_quarters,
      R.string.player_area_full,
    )

    DanmakuAreaOptions.forEachIndexed { index, area ->
      assertEquals("area=$area", expected[index], area.areaTextRes())
    }
  }

  @Test
  fun driftedSixthStepsToQuarterInsteadOfHalf() {
    val driftedSixth = 1f / 6f + 0.0001f

    assertEquals(R.string.player_area_sixth, driftedSixth.areaTextRes())
    val next = adjustDanmakuSettings(DanmakuSettings(area = driftedSixth), rowIndex = 3, delta = 1)!!.area
    assertEquals(0.25f, next, 0f)
    assertEquals(R.string.player_area_quarter, next.areaTextRes())
  }

  @Test
  fun allFiveStepsAreReachableInBothDirections() {
    var settings = DanmakuSettings(area = 1f / 6f)
    val expectedForward = listOf(0.25f, 0.5f, 0.75f, 1f)
    expectedForward.forEach { expected ->
      settings = adjustDanmakuSettings(settings, rowIndex = 3, delta = 1)!!
      assertEquals(expected, settings.area, 0f)
    }
    // Full screen is a hard stop, not an overflow into a different setting row.
    assertEquals(1f, adjustDanmakuSettings(settings, rowIndex = 3, delta = 1)!!.area, 0f)

    val expectedBackward = listOf(0.75f, 0.5f, 0.25f, 1f / 6f)
    expectedBackward.forEach { expected ->
      settings = adjustDanmakuSettings(settings, rowIndex = 3, delta = -1)!!
      assertEquals(expected, settings.area, 0f)
    }
    assertEquals(1f / 6f, adjustDanmakuSettings(settings, rowIndex = 3, delta = -1)!!.area, 0f)
  }

  @Test
  fun actualLaneRegionGrowsAcrossAllFiveStepsWithoutOldCaps() {
    val metrics = DanmakuAreaOptions.map { area ->
      calculateDanmakuLaneMetrics(viewportHeightPx = 1080f, fontSizePx = 28f, area = area)
    }

    val expectedHeights = listOf(180, 270, 540, 810, 1080)
    metrics.forEachIndexed { index, metric ->
      assertEquals(expectedHeights[index].toFloat(), metric.availableHeightPx, 0.5f)
    }
    assertTrue(metrics.map { it.lineCount }.zipWithNext().all { (left, right) -> left < right })
    assertTrue("full screen must exceed the old 10-lane cap", metrics.last().lineCount > 10)
  }
}
