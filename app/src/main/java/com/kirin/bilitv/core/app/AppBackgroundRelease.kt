package com.kirin.bilitv.core.app

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.imageLoader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * T-30：退到后台（Activity onStop）时回收内存，解决「什么都没开还占 100MB+」。
 *
 * 策略：
 * - 只回收「确认空闲」的播放器（没有 mediaItem / 处于 IDLE），正在播的直播点播与精选沉浸播放一律不碰；
 * - 任何 owner 声明「有播放任务」时，整个回收直接跳过（连图片缓存都不清），避免打断播放；
 * - Coil 内存缓存里的封面位图就是本应用最大的位图来源，退后台时清掉，回前台按需重新解码；
 * - 真正回收了播放器时把 [generation] 自增，正在挂着的 Composable 用这个值做 remember key 重建播放器，
 *   避免恢复前台时拿着已 release 的实例（黑屏/闪退）。
 */
object AppBackgroundRelease {
  private class Entry(val player: ExoPlayer, val isIdle: () -> Boolean) {
    /**
     * FIX-BG-PAUSE：这条播放器是被「退到后台」暂停的（不是用户主动暂停）。
     * 只有这种情况回前台才自动恢复；用户自己按的暂停不清零，他回来还得自己按播放。
     */
    var pausedForBackground: Boolean = false
  }

  private val lock = Any()
  private val activeOwners = mutableSetOf<String>()
  private val entries = mutableListOf<Entry>()

  private val _generation = MutableStateFlow(0)
  /** 播放器被回收后自增，播放器持有方用它作为 remember key 重建。 */
  val generation: StateFlow<Int> = _generation

  /**
   * FIX-BG-PAUSE：应用是否在前台。精选页的「意外暂停自愈」每秒巡检一次，若不看这个标志，
   * 它会把退后台刚暂停的播放器又 play() 回来，后台播放就治不住。
   */
  @Volatile
  var appForeground: Boolean = true
    private set

  fun markForeground(foreground: Boolean) {
    appForeground = foreground
  }

  /** 声明某块界面当前是否有播放任务。同一 owner 多次调用按最后一次为准。 */
  fun setOwnerActive(owner: String, active: Boolean) {
    synchronized(lock) {
      if (active) activeOwners.add(owner) else activeOwners.remove(owner)
    }
  }

  fun hasActivePlayback(): Boolean = synchronized(lock) { activeOwners.isNotEmpty() }

  /**
   * FIX-BG-PAUSE：退到后台时暂停所有正在播的播放器。
   *
   * 旧行为是「有播放任务就整体跳过」，于是切到别的应用后视频继续在后台放（有声音、占带宽、
   * 还占解码器）。主人明确要求：切走就停。这里只暂停 playWhenReady=true 的，
   * 并记下来，回前台由 [resumeFromBackground] 恢复；用户自己按的暂停不记，不会被误解救回。
   */
  fun pauseForBackground(): Int {
    val targets = synchronized(lock) {
      entries.filter { entry -> runCatching { entry.player.playWhenReady }.getOrDefault(false) }
    }
    var paused = 0
    for (entry in targets) {
      runCatching {
        entry.player.pause()
        entry.pausedForBackground = true
        paused += 1
      }
    }
    return paused
  }

  /** 回前台时恢复上一步被 [pauseForBackground] 暂停的播放器。返回恢复数量。 */
  fun resumeFromBackground(): Int {
    val targets = synchronized(lock) { entries.filter { it.pausedForBackground } }
    var resumed = 0
    for (entry in targets) {
      runCatching {
        entry.pausedForBackground = false
        entry.player.play()
        resumed += 1
      }
    }
    return resumed
  }

  /** 注册一个可回收的播放器，返回注销句柄（Composable onDispose 里调）。 */
  fun registerPlayer(player: ExoPlayer, isIdle: () -> Boolean): () -> Unit {
    val entry = Entry(player, isIdle)
    synchronized(lock) { entries.add(entry) }
    return {
      synchronized(lock) {
        entries.remove(entry)
        Unit
      }
    }
  }

  /**
   * 退后台回收。返回本次实际做了什么，便于调用方决定是否需要额外动作。
   */
  fun releaseOnBackground(context: Context): ReleaseResult {
    if (hasActivePlayback()) {
      return ReleaseResult(releasedPlayers = 0, clearedImageCache = false, skippedForPlayback = true)
    }
    val idle = synchronized(lock) {
      val targets = entries.filter { entry ->
        // FIX-BGRELEASE-PLAYING：owner 集合是 500ms 轮询同步的，onStop 恰好卡在轮询间隙时
        // 会把「正在播」误判成空闲，release + generation 自增 = 播放器被重建 = 用户看到
        // 「什么都没做视频自己停住/重头再来」。这里再按 playWhenReady 兜一道，只回收真没任务的。
        val notPlaying = runCatching { !entry.player.playWhenReady }.getOrDefault(false)
        notPlaying && runCatching { entry.isIdle() }.getOrDefault(true)
      }
      entries.removeAll(targets)
      targets
    }
    var released = 0
    for (entry in idle) {
      runCatching {
        entry.player.stop()
        entry.player.clearMediaItems()
        entry.player.release()
        released += 1
      }
    }
    // 封面位图是这里最大的一块（Coil 内存缓存），清掉后回前台会按需重新解码。
    val cacheCleared = runCatching {
      context.applicationContext.imageLoader.memoryCache?.clear()
      true
    }.getOrDefault(false)

    // 只清引用不回收堆：这批位图的像素要等 GC 才真正还给系统，退后台这一下顺手 GC 一次（每个后台周期只做一次）。
    runCatching { System.gc() }

    if (released > 0) {
      _generation.value += 1
    }
    return ReleaseResult(
      releasedPlayers = released,
      clearedImageCache = cacheCleared,
      skippedForPlayback = false,
    )
  }
}

/** 播放器是否处于「没有任何媒体任务」的状态，可安全回收。 */
internal fun ExoPlayer.isIdleForBackgroundRelease(): Boolean {
  // playWhenReady=true 说明有播放意图，即便短暂 IDLE（换源/缓冲重启）也不能当空闲回收。
  if (playWhenReady) return false
  return mediaItemCount == 0 || playbackState == Player.STATE_IDLE
}

data class ReleaseResult(
  val releasedPlayers: Int,
  val clearedImageCache: Boolean,
  val skippedForPlayback: Boolean,
)

/** owner 标识：播放页（点播）、直播播放页、精选页内嵌播放器。 */
object PlaybackOwners {
  const val PlayerScreen = "player_screen"
  const val LivePlayerScreen = "live_player_screen"
  const val FeaturedInline = "featured_inline"
}
