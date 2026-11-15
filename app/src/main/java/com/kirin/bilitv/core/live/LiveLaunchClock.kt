package com.kirin.bilitv.core.live

import android.os.SystemClock

/**
 * 直播页启动计时锚点：Activity.onCreate 时刻写一次，供首帧日志算端到端耗时。
 * 只做一次性诊断用途，不参与任何渲染逻辑。
 */
object LiveLaunchClock {
  @Volatile
  var startedAtMs: Long = 0L
    private set

  fun markStart() {
    startedAtMs = SystemClock.elapsedRealtime()
  }

  fun sinceStartMs(nowMs: Long = SystemClock.elapsedRealtime()): Long {
    return if (startedAtMs > 0L) nowMs - startedAtMs else 0L
  }
}
