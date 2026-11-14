package com.kirin.bilitv.core.player

import androidx.media3.exoplayer.DefaultLoadControl

/**
 * 2GB 机上原来的 30s/90s/1.5s/4s 太贪：4K 高码率时缓冲峰值把内存和起播时间一起拖坏。
 * 现在统一收成 12s/40s/0.8s/2s：
 * - 下限 12s 让 1080P 及以下不至于频繁 rebuffer；
 * - 上限 40s 仍能覆盖 4K 高码率的分片突发；
 * - 起播门限 0.8s、重缓冲 2s，按键起播更快。
 * 注：media3 的 ExoPlayer 接口不暴露 setLoadControl，无法在解出真实高度后热切换，
 * 所以这里用一档“1080P 下限 + 4K 上限”的折中值，而不是在 1080P/4K 之间二选一。
 */
fun createTvPlaybackLoadControl(): DefaultLoadControl {
  return DefaultLoadControl.Builder()
    .setBufferDurationsMs(
      MinBufferMs,
      MaxBufferMs,
      BufferForPlaybackMs,
      BufferForPlaybackAfterRebufferMs,
    )
    .setPrioritizeTimeOverSizeThresholds(true)
    .build()
}

private const val MinBufferMs = 12_000
private const val MaxBufferMs = 40_000
private const val BufferForPlaybackMs = 800
private const val BufferForPlaybackAfterRebufferMs = 2_000
