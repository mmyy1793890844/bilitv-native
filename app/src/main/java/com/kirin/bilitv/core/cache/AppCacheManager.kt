package com.kirin.bilitv.core.cache

import android.content.Context
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppCacheManager(context: Context) {
  private val appContext = context.applicationContext

  // T-28 Z1：cacheDir 里有 48MB 封面缓存，递归遍历在大目录上要几十毫秒；结果 60s 内复用。
  @Volatile private var cachedSizeBytes: Long? = null
  @Volatile private var cachedSizeAtMs: Long = 0L

  suspend fun cacheSizeBytes(): Long {
    val now = android.os.SystemClock.elapsedRealtime()
    cachedSizeBytes?.let { if (now - cachedSizeAtMs < CacheSizeTtlMs) return it }
    return withContext(Dispatchers.IO) {
      appContext.cacheDir.sizeBytes()
    }.also {
      cachedSizeBytes = it
      cachedSizeAtMs = android.os.SystemClock.elapsedRealtime()
    }
  }

  @OptIn(ExperimentalCoilApi::class)
  suspend fun clearCache(): CacheClearResult {
    return withContext(Dispatchers.IO) {
      val cacheDir = appContext.cacheDir
      val beforeBytes = cacheDir.sizeBytes()

      appContext.imageLoader.memoryCache?.clear()
      appContext.imageLoader.diskCache?.clear()
      cacheDir.listFiles()?.forEach { child -> child.deleteRecursively() }

      CacheClearResult(clearedBytes = beforeBytes)
    }.also {
      cachedSizeBytes = null // 清完就失效，下次重新算
      cachedSizeAtMs = 0L
    }
  }

  private companion object {
    const val CacheSizeTtlMs = 60_000L
  }
}

data class CacheClearResult(
  val clearedBytes: Long,
)

private fun File.sizeBytes(): Long {
  if (!exists()) return 0L
  if (isFile) return length()
  return listFiles()?.sumOf { child -> child.sizeBytes() } ?: 0L
}
