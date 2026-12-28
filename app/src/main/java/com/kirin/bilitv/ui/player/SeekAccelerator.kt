package com.kirin.bilitv.ui.player

/**
 * 方向键快进/快退的长按加速器（FIX-SEEK-HOLD-ACCEL）。
 *
 * 问题：电视上拖进度只能靠连续按左右键，每次固定 10 秒。一集两小时的片子要按七百多下，
 * 按住也只是一直以同一个步长走，长片根本拖不动。
 *
 * 机制（和多数电视播放器一致）：
 * 1. 单按一下 = 基础步长；连续按/按住时，按「已连续拖了多久」逐级放大 ×2 → ×4 → ×8 → ×16；
 * 2. 基础步长随片长自适应：整片约 [PressesToCrossVideo] 下走完，限制在 10s ~ 120s，
 *    10 分钟的短片仍是 10 秒一下，8 小时的长片一下就是 2 分钟；
 * 3. 停顿超过 [StreakGapMs] 视为松手，倍数回落到 ×1。
 */
internal class SeekAccelerator {

  private var streakStartMs = 0L
  private var lastPressAtMs = 0L

  fun reset() {
    streakStartMs = 0L
    lastPressAtMs = 0L
  }

  fun nextStep(durationMs: Long, nowMs: Long): SeekStep {
    if (streakStartMs == 0L || nowMs - lastPressAtMs > StreakGapMs) {
      streakStartMs = nowMs
    }
    lastPressAtMs = nowMs
    val heldMs = (nowMs - streakStartMs).coerceAtLeast(0L)
    val level = when {
      heldMs >= Level16AfterMs -> 4
      heldMs >= Level8AfterMs -> 3
      heldMs >= Level4AfterMs -> 2
      heldMs >= Level2AfterMs -> 1
      else -> 0
    }
    val multiplier = 1 shl level
    return SeekStep(
      deltaMs = baseStepMs(durationMs) * multiplier,
      multiplier = multiplier,
    )
  }

  private fun baseStepMs(durationMs: Long): Long {
    if (durationMs <= 0L) return MinBaseStepMs
    return (durationMs / PressesToCrossVideo).coerceIn(MinBaseStepMs, MaxBaseStepMs)
  }

  private companion object {
    /** 松开多久算结束这一次连续拖动。 */
    const val StreakGapMs = 800L

    const val Level2AfterMs = 1_200L
    const val Level4AfterMs = 2_500L
    const val Level8AfterMs = 4_000L
    const val Level16AfterMs = 6_000L

    /**
     * 整片大约按多少下走完：决定了基础步长。
     *
     * FIX-SEEK-FINER：原来是 240 下、最小 10 秒。实测观感是「一按就跳过一小段剧情」，
     * 主人要求单按更短。现改为 480 下、最小 3 秒：
     * - 短片（≤ 24 分钟）：单按 3 秒，可以一下一下地对台词；
     * - 20 分钟的片子：1200s / 480 = 2.5s → 仍夹到 3 秒（原来 5 秒）；
     * - 2 小时：7200s / 480 = 15 秒（原来 30 秒）；
     * - 8 小时：28800s / 480 = 60 秒（原来 120 秒）。
     * 长片单按变细没关系，要快就按住——1.2s 起 ×2、2.5s ×4、4s ×8、6s ×16，最快一下 16 分钟。
     */
    const val PressesToCrossVideo = 480L
    const val MinBaseStepMs = 3_000L
    const val MaxBaseStepMs = 90_000L
  }
}

internal data class SeekStep(
  val deltaMs: Long,
  val multiplier: Int,
)
