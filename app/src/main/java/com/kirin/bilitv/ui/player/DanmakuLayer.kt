package com.kirin.bilitv.ui.player

import com.kirin.bilitv.core.logging.BiliLog

import android.util.Log
import android.graphics.Color
import android.view.View
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.bytedance.danmaku.render.engine.DanmakuView
import com.bytedance.danmaku.render.engine.render.draw.text.TextData
import com.bytedance.danmaku.render.engine.utils.LAYER_TYPE_BOTTOM_CENTER
import com.bytedance.danmaku.render.engine.utils.LAYER_TYPE_SCROLL
import com.bytedance.danmaku.render.engine.utils.LAYER_TYPE_TOP_CENTER
import com.kirin.bilitv.core.i18n.ChineseTextConverter
import com.kirin.bilitv.core.player.DanmakuEntry
import com.kirin.bilitv.core.player.DanmakuSettings
import com.kirin.bilitv.core.player.DanmakuMode
import com.kirin.bilitv.ui.i18n.LocalChineseTextConverter
import kotlin.math.roundToInt

@Composable
internal fun PlayerDanmakuLayer(
  entries: List<DanmakuEntry>,
  settings: DanmakuSettings,
  positionState: State<Long>,
  syncToken: Long,
  isPlaying: Boolean,
  playbackSpeed: Float,
  lowSpecMode: Boolean,
  modifier: Modifier = Modifier,
) {
  if (!settings.enabled || entries.isEmpty()) {
    return
  }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val textConverter = LocalChineseTextConverter.current
    val fontSizePx = with(density) { settings.fontSize.sp.toPx() }
    val viewportHeightPx = with(density) { maxHeight.toPx() }
    // 开关过滤只做一次：之后所有窗口切片都直接复用这个列表。
    val visibleEntries = remember(entries, settings) {
      entries.filter { entry ->
        when (entry.mode) {
          DanmakuMode.Scroll -> true
          DanmakuMode.Top -> settings.allowTop
          DanmakuMode.Bottom -> settings.allowBottom
        }
      }
    }
    val windowMaxEntries = if (lowSpecMode) LowSpecMaxDanmakuEntries else StandardMaxDanmakuEntries
    var danmakuView by remember { mutableStateOf<DanmakuView?>(null) }
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val currentDanmakuView by rememberUpdatedState(danmakuView)
    // 已投喂的「覆盖区间」（-1 = 尚未投喂）。
    // FIX-DANMAKU-FLICKER：续喂时只能把终点往后推，起点必须留在原位。旧实现把起点也推到新分段起点，
    // append 之后「当前进度 < 起点」立刻成立，被当成往回拖而整段 clear() 重投——表现就是
    // 「播着播着弹幕全部消失，再从右边重新滚」，每 80 秒左右来一次（窗口 120s − 提前量 40s）。
    var coveredFromMs by remember { mutableLongStateOf(-1L) }
    var coveredUntilMs by remember { mutableLongStateOf(-1L) }
    val configKey = remember(settings, fontSizePx, viewportHeightPx, playbackSpeed, lowSpecMode) {
      DanmakuConfigKey(
        settings = settings,
        fontSizePx = fontSizePx,
        viewportHeightPx = viewportHeightPx,
        playbackSpeed = playbackSpeed,
        lowSpecMode = lowSpecMode,
      )
    }
    val lastAppliedConfigKey = remember { arrayOfNulls<DanmakuConfigKey>(1) }

    AndroidView(
      factory = { context ->
        lastAppliedConfigKey[0] = null
        DanmakuView(context).apply {
          isFocusable = false
          isFocusableInTouchMode = false
          importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
          setBackgroundColor(Color.TRANSPARENT)
          controller.config.debug.logLevel = Log.WARN
          danmakuView = this
        }
      },
      update = { view ->
        danmakuView = view
        if (lastAppliedConfigKey[0] != configKey) {
          view.applyDanmakuConfig(configKey)
          lastAppliedConfigKey[0] = configKey
        }
      },
      modifier = Modifier.fillMaxSize(),
    )

    // 弹幕投喂：按「当前进度 ± 窗口」分段喂给渲染引擎。
    // 旧实现是一次性 setData 全量并按条数截断（前 5000 条 ≈ 只有开头有弹幕），
    // 长视频/热门稿播到中后段整片空白。现在窗口随播放推进用 appendData 续喂，
    // 内存恒定，也能覆盖到片尾。
    LaunchedEffect(danmakuView, visibleEntries, syncToken, windowMaxEntries) {
      val view = danmakuView ?: return@LaunchedEffect
      view.controller.stop()
      view.controller.clear()
      coveredFromMs = -1L
      coveredUntilMs = -1L
      windowLogBudget.set(0)
      if (visibleEntries.isEmpty()) {
        return@LaunchedEffect
      }

      fun sliceOf(fromMs: Long, untilMs: Long): List<TextData> {
        return visibleEntries
          .filter { entry -> entry.showAtMs >= fromMs && entry.showAtMs < untilMs }
          .take(windowMaxEntries)
          .toTextData(fontSizePx, textConverter)
      }

      /** 整窗重设：只在换片/真 seek/覆盖区间超长时用，会清掉屏幕上正在滚的那批。 */
      fun resetWindow(positionMs: Long, reason: String) {
        val fromMs = (positionMs - DanmakuWindowBehindMs).coerceAtLeast(0L)
        val untilMs = fromMs + DanmakuWindowAheadMs
        view.controller.stop()
        view.controller.clear()
        view.controller.setData(sliceOf(fromMs, untilMs))
        coveredFromMs = fromMs
        coveredUntilMs = untilMs
        logWindow("reset", reason, fromMs, untilMs, positionMs)
        if (latestIsPlaying) {
          view.controller.start(positionMs)
        }
      }

      /** 续喂：起点不动，终点往后推。 */
      fun appendNext(positionMs: Long) {
        val fromMs = coveredUntilMs
        val untilMs = fromMs + DanmakuWindowAheadMs
        val slice = sliceOf(fromMs, untilMs)
        if (slice.isNotEmpty()) {
          view.controller.appendData(slice)
        }
        coveredUntilMs = untilMs
        logWindow("append", "lead", fromMs, untilMs, positionMs)
      }

      resetWindow(positionState.value.coerceAtLeast(0L), "start")

      snapshotFlow { positionState.value }.collect { rawPosition ->
        if (coveredFromMs < 0L || coveredUntilMs < 0L) return@collect
        val positionMs = rawPosition.coerceAtLeast(0L)
        when {
          // 真回拖 / 真前跳：只有越过覆盖区间（含容差）才重设。
          // 容差是必须的：进度是 500ms 轮询采样，边界处会有 ±1s 抖动。
          positionMs < coveredFromMs - DanmakuSeekResetToleranceMs ||
            positionMs > coveredUntilMs + DanmakuSeekResetToleranceMs ->
            resetWindow(positionMs, "seek")

          // FIX-DANMAKU-RECYCLE-CLEAR（2026-11-24）：不再在播放中整窗回收。
          // 旧逻辑每约 10 分钟 clear()+setData() 一次，屏幕上正在滚的弹幕瞬间全清、再从
          // 当前位置重投——主人看到的「滚着滚着突然清空又继续」就是这个，不是预存量不够。
          // 弹幕条目在 DanmakuRepository 已有 6 万条硬上限，窗口 append 不重叠，
          // 内存可控，没必要为了「区间太长」把用户画面清掉。真正需要整窗重设只剩换片/真 seek。

          // 播到窗口尾部前续喂下一段。
          positionMs + DanmakuWindowAppendLeadMs >= coveredUntilMs -> appendNext(positionMs)
        }
      }
    }

    LaunchedEffect(danmakuView, isPlaying) {
      val view = danmakuView ?: return@LaunchedEffect
      if (isPlaying) {
        if (coveredFromMs >= 0L) {
          view.controller.start(positionState.value.coerceAtLeast(0L))
        }
      } else {
        view.controller.pause()
      }
    }

    DisposableEffect(Unit) {
      onDispose {
        currentDanmakuView?.controller?.stop()
        currentDanmakuView?.controller?.clear()
      }
    }
  }
}

private data class DanmakuConfigKey(
  val settings: DanmakuSettings,
  val fontSizePx: Float,
  val viewportHeightPx: Float,
  val playbackSpeed: Float,
  val lowSpecMode: Boolean,
)

/**
 * 把一段窗口切片转成渲染引擎的 TextData。
 * 过滤（滚动/顶部/底部开关）与条数上限已在窗口切片阶段处理，这里只做转换。
 */
private fun List<DanmakuEntry>.toTextData(
  fontSizePx: Float,
  textConverter: ChineseTextConverter,
): List<TextData> {
  return asSequence()
    .map { entry ->
      TextData().apply {
        text = textConverter.convert(entry.text)
        showAtTime = entry.showAtMs
        layerType = entry.mode.layerType
        textSize = fontSizePx
        textColor = entry.color
        textStrokeWidth = (fontSizePx * 0.08f).coerceAtLeast(1.5f)
        textStrokeColor = Color.argb(190, 0, 0, 0)
        includeFontPadding = false
      }
    }
    .toList()
}

internal data class DanmakuLaneMetrics(
  val lineHeightPx: Float,
  val lineMarginPx: Float,
  val availableHeightPx: Float,
  val lineCount: Int,
  val fixedLineCount: Int,
)

internal fun calculateDanmakuLaneMetrics(
  viewportHeightPx: Float,
  fontSizePx: Float,
  area: Float,
): DanmakuLaneMetrics {
  val lineHeightPx = (fontSizePx * 1.35f).coerceAtLeast(32f)
  val lineMarginPx = (fontSizePx * 0.32f).coerceAtLeast(6f)
  val lanePitchPx = lineHeightPx + lineMarginPx
  val availableHeightPx = (viewportHeightPx * area.coerceIn(1f / 6f, 1f)).coerceAtLeast(lineHeightPx)
  // Do not cap larger areas at 5/10 lanes: that made 1/4 through full screen render in the same top band.
  val fullScreenLineCount = (viewportHeightPx / lanePitchPx).roundToInt().coerceAtLeast(1)
  val lineCount = (availableHeightPx / lanePitchPx).roundToInt().coerceIn(1, fullScreenLineCount)
  val fixedLineCount = (lineCount / 3).coerceAtLeast(1)
  return DanmakuLaneMetrics(lineHeightPx, lineMarginPx, availableHeightPx, lineCount, fixedLineCount)
}

private fun DanmakuView.applyDanmakuConfig(config: DanmakuConfigKey) {
  val settings = config.settings
  val fontSizePx = config.fontSizePx
  val viewportHeightPx = config.viewportHeightPx
  val playbackSpeed = config.playbackSpeed
  val lowSpecMode = config.lowSpecMode
  val metrics = calculateDanmakuLaneMetrics(viewportHeightPx, fontSizePx, settings.area)
  val lineHeightPx = metrics.lineHeightPx
  val lineMarginPx = metrics.lineMarginPx
  val lineCount = metrics.lineCount
  val fixedLineCount = metrics.fixedLineCount
  val baseMoveTimeMs = ((13 - settings.speed.coerceIn(3, 7)) * 1000L).coerceIn(6000L, 10000L)
  val effectivePlaybackSpeed = playbackSpeed.coerceIn(0.5f, 2.0f)

  controller.config.common.alpha = (settings.opacity.coerceIn(0.1f, 1f) * 255f).roundToInt()
  controller.config.common.playSpeed = (effectivePlaybackSpeed * 100f).roundToInt().coerceAtLeast(50)
  controller.config.common.topVisible = settings.allowTop
  controller.config.common.bottomVisible = settings.allowBottom
  controller.config.common.pauseInvalidateWhenBlank = true

  controller.config.text.size = fontSizePx
  controller.config.text.color = Color.WHITE
  controller.config.text.strokeWidth = (fontSizePx * 0.08f).coerceAtLeast(1.5f)
  controller.config.text.strokeColor = Color.argb(190, 0, 0, 0)
  controller.config.text.includeFontPadding = false

  controller.config.scroll.moveTime = (baseMoveTimeMs / effectivePlaybackSpeed).toLong().coerceAtLeast(3500L)
  controller.config.scroll.lineHeight = lineHeightPx
  controller.config.scroll.lineMargin = lineMarginPx
  controller.config.scroll.lineCount = lineCount
  controller.config.scroll.marginTop = 0f
  controller.config.scroll.itemMargin = fontSizePx
  controller.config.scroll.bufferSize = if (lowSpecMode) 3 else 8

  controller.config.top.lineHeight = lineHeightPx
  controller.config.top.lineMargin = lineMarginPx
  controller.config.top.lineCount = fixedLineCount
  controller.config.top.marginTop = 0f
  controller.config.top.bufferSize = if (lowSpecMode) 2 else 4

  controller.config.bottom.lineHeight = lineHeightPx
  controller.config.bottom.lineMargin = lineMarginPx
  controller.config.bottom.lineCount = fixedLineCount
  controller.config.bottom.marginBottom = lineMarginPx
  controller.config.bottom.bufferSize = if (lowSpecMode) 2 else 4
}

private val DanmakuMode.layerType: Int
  get() = when (this) {
    DanmakuMode.Scroll -> LAYER_TYPE_SCROLL
    DanmakuMode.Top -> LAYER_TYPE_TOP_CENTER
    DanmakuMode.Bottom -> LAYER_TYPE_BOTTOM_CENTER
  }

private const val StandardMaxDanmakuEntries = 3000
private const val LowSpecMaxDanmakuEntries = 800

/** 每个投喂窗口覆盖的时长（从当前进度往后）。 */
private const val DanmakuWindowAheadMs = 120_000L

/** 窗口起点向前回看的余量：刚进窗口时屏幕上正在滚的那批也要有。 */
private const val DanmakuWindowBehindMs = 1_500L

/** 播到「距窗口末尾不足这个值」就续喂下一段，避免边界处断流。 */
private const val DanmakuWindowAppendLeadMs = 40_000L

/** 进度跳出覆盖区间的容差：进度是轮询采样的，边界处有 ±1s 抖动，不能一抖就整窗重投。 */
private const val DanmakuSeekResetToleranceMs = 3_000L

/** 已废弃（2026-11-24）：播放中不再整窗回收，见上方 FIX-DANMAKU-RECYCLE-CLEAR。保留仅为兼容旧日志。 */
@Deprecated("no longer used")
private const val DanmakuMaxCoveredSpanMs = 600_000L

private const val DanmakuWindowLogTag = "BiliTVNative:Danmaku"

/** 单次投喂会话内的日志预算，够定位「弹幕为什么中断」又不刷爆 logcat。 */
private val windowLogBudget = java.util.concurrent.atomic.AtomicInteger(0)

private fun logWindow(action: String, reason: String, fromMs: Long, untilMs: Long, positionMs: Long) {
  if (windowLogBudget.getAndIncrement() >= 60) return
  BiliLog.i(
    DanmakuWindowLogTag,
    "danmaku_window action=$action reason=$reason from=$fromMs until=$untilMs pos=$positionMs",
  )
}
