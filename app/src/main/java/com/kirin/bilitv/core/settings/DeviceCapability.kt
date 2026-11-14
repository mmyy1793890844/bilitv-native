package com.kirin.bilitv.core.settings

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

/**
 * 设备能力探测：集中决定“这台机器该落到哪档视觉性能策略”。
 *
 * 之所以集中一处：档位默认值、受限电视判定、图片缓存配额都要用同一套结论，
 * 分散在 Composable 里会互相打架。
 *
 * 阈值依据（实测数据）：
 * - TCL 85R69B / 966D5（2GB 内存电视）`MemTotal` 实测约 1.9GB，Android 给的 Java 堆只有约 200MB，
 *   跑「均衡档」（焦点阴影 + 平滑滚动 + 24 张封面预取 + 图片内存缓存）时 gfxinfo 实测 100% janky、
 *   p50 帧耗时 109ms / p90 250ms，所以低于 2.5GB 直接落「流畅档」。
 * - 纯 32 位 ABI（只有 armeabi-v7a）说明 SoC 较弱、无 64 位寻址余量，3.5GB 以下同样按低端处理。
 * - 3GB 以下的电视走「受限电视」策略（介于流畅与均衡之间），4GB 及以上的 64 位机型保持原来的均衡/精致。
 * - mt9655 / 小米特定机型为已知受限电视芯片，沿用既有判定。
 *
 * 用户手动选择的档位永远优先：本模块只提供“从未手动设置过”时的默认值。
 */
object DeviceCapabilityProfile {
  private const val LowMemoryThresholdBytes = 2500L * 1024L * 1024L
  private const val LegacyAbiMemoryThresholdBytes = 3500L * 1024L * 1024L
  private const val ConstrainedTvMemoryThresholdBytes = 3000L * 1024L * 1024L
  private const val LowSpecImageCachePercent = 0.08
  private const val DefaultImageCachePercent = 0.20

  private val constrainedBuildTokens = listOf("mt9655", "mitv-mffu1")

  data class Snapshot(
    val totalMemoryBytes: Long,
    val isLowRamDevice: Boolean,
    val is32BitOnly: Boolean,
    val isTv: Boolean,
  )

  // T-28 Z1：快照含 getMemoryInfo + SUPPORTED_ABIS 遍历，被多处调用；进程内缓存一份，避免重复采集。
  private val cachedSnapshot = AtomicReference<Snapshot?>(null)

  fun snapshot(context: Context): Snapshot {
    cachedSnapshot.get()?.let { return it }
    val activityManager = context.getSystemService(ActivityManager::class.java)
    val memoryInfo = ActivityManager.MemoryInfo()
    activityManager?.getMemoryInfo(memoryInfo)
    return Snapshot(
      totalMemoryBytes = memoryInfo.totalMem,
      isLowRamDevice = activityManager?.isLowRamDevice == true,
      is32BitOnly = Build.SUPPORTED_ABIS.none { abi ->
        abi.contains("64", ignoreCase = true)
      },
      // T-28 Z1：System.getProperty("ro.build.characteristics") 取的是 JVM 属性，Android 系统属性读不到，
      // 原来 isTv 恒 false、电视分支永不命中。改走 UiModeManager 权威判定，旧值只作兜底。
      isTv = isTelevisionMode(context) || tvCharacteristics().contains("tv"),
    ).also { cachedSnapshot.set(it) }
  }

  private fun isTelevisionMode(context: Context): Boolean =
    runCatching {
      context.getSystemService(UiModeManager::class.java)?.currentModeType ==
        Configuration.UI_MODE_TYPE_TELEVISION
    }.getOrDefault(false)

  /** 低端设备：默认落「流畅档」。 */
  fun isLowSpecDevice(context: Context): Boolean {
    val snapshot = snapshot(context)
    val memory = snapshot.totalMemoryBytes
    if (snapshot.isLowRamDevice) return true
    if (memory in 1..LowMemoryThresholdBytes) return true
    return snapshot.is32BitOnly && memory in 1..LegacyAbiMemoryThresholdBytes
  }

  /** 受限电视：默认走 ConstrainedTv 策略（介于流畅与均衡之间）。 */
  fun isConstrainedTvUi(context: Context): Boolean {
    if (isLowSpecDevice(context)) return false
    if (matchesConstrainedBuild()) return true
    val memory = snapshot(context).totalMemoryBytes
    return snapshot(context).isTv && memory in 1..ConstrainedTvMemoryThresholdBytes
  }

  fun defaultVisualPerformanceMode(context: Context): AppVisualPerformanceMode {
    return if (isLowSpecDevice(context)) {
      AppVisualPerformanceMode.Smooth
    } else {
      AppVisualPerformanceMode.Balanced
    }
  }

  /** 2GB 内存电视上按 20% 给图片内存缓存偏大，低端设备收到 8%。 */
  fun imageMemoryCachePercent(context: Context): Double {
    return if (isLowSpecDevice(context)) LowSpecImageCachePercent else DefaultImageCachePercent
  }

  /** `Build.CHARACTERISTICS` 是 @hide 字段，这里走系统属性读取。 */
  private fun tvCharacteristics(): String {
    return runCatching {
      System.getProperty("ro.build.characteristics").orEmpty()
    }.getOrDefault("")
  }

  private fun matchesConstrainedBuild(): Boolean {    val buildValues = listOf(
      Build.HARDWARE,
      Build.BOARD,
      Build.DEVICE,
      Build.PRODUCT,
      Build.MODEL,
      Build.MANUFACTURER,
      buildStringField("SOC_MODEL"),
      buildStringField("SOC_MANUFACTURER"),
    )
    val normalizedValues = buildValues.map { value -> value.orEmpty().lowercase(Locale.ROOT) }
    return constrainedBuildTokens.any { token ->
      normalizedValues.any { value -> value.contains(token) }
    }
  }

  private fun buildStringField(name: String): String {
    return runCatching {
      Build::class.java.getField(name).get(null) as? String
    }.getOrDefault("").orEmpty()
  }
}
