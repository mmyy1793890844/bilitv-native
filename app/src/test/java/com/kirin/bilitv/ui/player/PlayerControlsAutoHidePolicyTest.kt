package com.kirin.bilitv.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerControlsAutoHidePolicyTest {
  @Test
  fun remainingTimeCountsDownFromLastInteraction() {
    assertEquals(
      4000L,
      PlayerControlsAutoHidePolicy.remainingMs(
        nowElapsedMs = 10_000L,
        shownAtElapsedMs = 10_000L,
        autoHideMs = 4000L,
      ),
    )
    assertEquals(
      1500L,
      PlayerControlsAutoHidePolicy.remainingMs(
        nowElapsedMs = 12_500L,
        shownAtElapsedMs = 10_000L,
        autoHideMs = 4000L,
      ),
    )
  }

  @Test
  fun refreshingShownAtOnKeyMoveExtendsDeadlineInsteadOfHidingDuringOperation() {
    val beforeMove = PlayerControlsAutoHidePolicy.remainingMs(
      nowElapsedMs = 13_800L,
      shownAtElapsedMs = 10_000L,
      autoHideMs = 4000L,
    )
    val afterFocusMove = PlayerControlsAutoHidePolicy.remainingMs(
      nowElapsedMs = 13_800L,
      shownAtElapsedMs = 13_800L,
      autoHideMs = 4000L,
    )

    assertEquals(200L, beforeMove)
    assertEquals(4000L, afterFocusMove)
  }

  @Test
  fun remainingTimeNeverNegativeOrBeyondWindow() {
    assertEquals(
      0L,
      PlayerControlsAutoHidePolicy.remainingMs(
        nowElapsedMs = 20_000L,
        shownAtElapsedMs = 10_000L,
        autoHideMs = 4000L,
      ),
    )
    assertEquals(
      4000L,
      PlayerControlsAutoHidePolicy.remainingMs(
        nowElapsedMs = 1_000L,
        shownAtElapsedMs = 10_000L,
        autoHideMs = 4000L,
      ),
    )
  }

  @Test
  fun autoHideOnlyAllowedWhenNotOperatingAnyControl() {
    assertTrue(
      PlayerControlsAutoHidePolicy.canAutoHide(
        activePanel = PlayerPanel.None,
        previewPositionMs = null,
        playbackPaused = false,
        touchSeekActive = false,
      ),
    )
    assertFalse(
      PlayerControlsAutoHidePolicy.canAutoHide(
        activePanel = PlayerPanel.Quality,
        previewPositionMs = null,
        playbackPaused = false,
        touchSeekActive = false,
      ),
    )
    assertFalse(
      PlayerControlsAutoHidePolicy.canAutoHide(
        activePanel = PlayerPanel.None,
        previewPositionMs = 30_000L,
        playbackPaused = false,
        touchSeekActive = false,
      ),
    )
    assertFalse(
      PlayerControlsAutoHidePolicy.canAutoHide(
        activePanel = PlayerPanel.None,
        previewPositionMs = null,
        playbackPaused = true,
        touchSeekActive = false,
      ),
    )
    assertFalse(
      PlayerControlsAutoHidePolicy.canAutoHide(
        activePanel = PlayerPanel.None,
        previewPositionMs = null,
        playbackPaused = false,
        touchSeekActive = true,
      ),
    )
  }
}