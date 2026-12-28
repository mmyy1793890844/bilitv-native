package com.kirin.bilitv.ui.player

/**
 * 播放控件自动隐藏的纯策略。
 * 亮起或任意操作都会刷新 controlsShownAtMs / controlsTick，4 秒按「最后一次操作」重新计时；
 * 拖动预览、暂停、触摸拖动进度条、打开任一侧栏时都不得自动隐藏。
 */
internal object PlayerControlsAutoHidePolicy {
  fun remainingMs(
    nowElapsedMs: Long,
    shownAtElapsedMs: Long,
    autoHideMs: Long,
  ): Long {
    if (autoHideMs <= 0L) return 0L
    return (shownAtElapsedMs + autoHideMs - nowElapsedMs).coerceIn(0L, autoHideMs)
  }

  fun canAutoHide(
    activePanel: PlayerPanel,
    previewPositionMs: Long?,
    playbackPaused: Boolean,
    touchSeekActive: Boolean,
  ): Boolean {
    return activePanel == PlayerPanel.None &&
      previewPositionMs == null &&
      !playbackPaused &&
      !touchSeekActive
  }
}