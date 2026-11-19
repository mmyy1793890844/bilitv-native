package com.kirin.bilitv.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiteGridFocusVisualPolicyTest {
  @Test
  fun selectedCardDoesNotDrawWhileHeaderOwnsFocus() {
    assertFalse(shouldDrawLiteSelection(gridFocused = false, itemIndex = 0, selectedIndex = 0))
  }

  @Test
  fun onlyTheSelectedCardDrawsAfterFocusReturnsToGrid() {
    assertTrue(shouldDrawLiteSelection(gridFocused = true, itemIndex = 0, selectedIndex = 0))
    assertFalse(shouldDrawLiteSelection(gridFocused = true, itemIndex = 1, selectedIndex = 0))
  }
}
