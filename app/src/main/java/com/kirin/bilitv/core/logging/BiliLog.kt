package com.kirin.bilitv.core.logging

import android.util.Log
import com.kirin.bilitv.BuildConfig

/**
 * 统一日志入口。
 *
 * 播放/直播/网络请求等高频路径只允许通过本对象打日志：Debug 包照常输出到 logcat，
 * Release 包默认全部静默，避免电视端 release 版本持续刷 logcat 与字符串拼接开销。
 * 需要临时排查线上问题时，可仅对单个 tag 打开，不用改业务代码。
 */
object BiliLog {
  private val releaseAllowedTags = emptySet<String>()

  private fun enabled(tag: String): Boolean =
    BuildConfig.DEBUG || tag in releaseAllowedTags

  fun d(tag: String, message: String) {
    if (enabled(tag)) Log.d(tag, message)
  }

  fun d(tag: String, message: String, throwable: Throwable) {
    if (enabled(tag)) Log.d(tag, message, throwable)
  }

  fun i(tag: String, message: String) {
    if (enabled(tag)) Log.i(tag, message)
  }

  fun i(tag: String, message: String, throwable: Throwable) {
    if (enabled(tag)) Log.i(tag, message, throwable)
  }

  fun w(tag: String, message: String) {
    if (enabled(tag)) Log.w(tag, message)
  }

  fun w(tag: String, message: String, throwable: Throwable) {
    if (enabled(tag)) Log.w(tag, message, throwable)
  }

  fun e(tag: String, message: String) {
    if (enabled(tag)) Log.e(tag, message)
  }

  fun e(tag: String, message: String, throwable: Throwable) {
    if (enabled(tag)) Log.e(tag, message, throwable)
  }
}