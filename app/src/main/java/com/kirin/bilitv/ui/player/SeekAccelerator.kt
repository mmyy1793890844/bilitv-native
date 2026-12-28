package com.kirin.bilitv.ui.player

/**
 * 方向键快进/快退的步进与长按加速器（Phase 2 交互统一）。
 *
 * 语义与验收：
 * 1. 单按 = 10 秒，并直接提交 seek，不再进入“只预览、需再按 OK”的状态；
 * 2. 按住/连续按：累计不足 1.2 秒时 10 秒/次，1.2 秒起 30 秒/次，2.5 秒起 60 秒/次；
 * 3. 松开后没有按键事件即停止，停顿超过 [StreakGapMs] 自动回到 10 秒档；
 * 4. 雪碧图缩略图只是视觉反馈，不参与是否提交 seek 的判定。
 */
internal class SeekAccelerator {

  private var streakStartMs = 0L
  private var lastPressAtMs = 0L

  fun reset() {
    streakStartMs = 0L
    lastPressAtMs = 0L
  }

  @Suppress("UNUSED_PARAMETER")
  fun nextStep(durationMs: Long, nowMs: Long): SeekStep {
    if (streakStartMs == 0L || nowMs - lastPressAtMs > StreakGapMs) {
      streakStartMs = nowMs
    }
    lastPressAtMs = nowMs
    val heldMs = (nowMs - streakStartMs).coerceAtLeast(0L)
    val deltaMs = when {
      heldMs >= Level60AfterMs -> Step60Ms
      heldMs >= Level30AfterMs -> Step30Ms
      else -> Step10Ms
    }
    return SeekStep(
      deltaMs = deltaMs,
      multiplier = (deltaMs / Step10Ms).toInt().coerceAtLeast(1),
    )
  }

  private companion object {
    /** 松开多久算结束这一次连续拖动。 */
    const val StreakGapMs = 800L

    const val Level30AfterMs = 1_200L
    const val Level60AfterMs = 2_500L

    const val Step10Ms = 10_000L
    const val Step30Ms = 30_000L
    const val Step60Ms = 60_000L
  }
}

internal data class SeekStep(
  val deltaMs: Long,
  val multiplier: Int,
)