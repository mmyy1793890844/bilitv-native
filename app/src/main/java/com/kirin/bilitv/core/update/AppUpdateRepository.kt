package com.kirin.bilitv.core.update

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

interface AppUpdateSource : java.io.Closeable {
  fun latest(): AppUpdate
  fun download(update: AppUpdate, file: File, progress: (Int) -> Unit)
  fun cancel()
}

/**
 * 只允许公开 HTTPS 发布域；国内直连 GitHub 常被限速，先按顺序走加速前缀，最后回源站。
 * 两个加速前缀都是实测可用的（2026-11-18 在家宽下各自 ~50KB/s，源站 ~24KB/s），
 * 任何一个挂掉都能自动落到下一个，最后才是 github.com 直连。
 */
internal object UpdateDownloadSources {
  val MIRRORS = listOf("https://ghfast.top/", "https://gh-proxy.com/")

  fun urls(origin: String): List<String> = MIRRORS.map { it + origin } + origin

  val hosts = setOf(
    "ghfast.top",
    "gh-proxy.com",
    "github.com",
    "release-assets.githubusercontent.com",
    "objects.githubusercontent.com",
  )
}

class AppUpdateRepository internal constructor(private val http: OkHttpClient) : AppUpdateSource {
  constructor() : this(defaultClient())

  private val cancellationExecutor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "bilitv-update-cancel").apply { isDaemon = true }
  }
  private val activeCalls = ConcurrentHashMap.newKeySet<okhttp3.Call>()
  private val generation = AtomicLong()

  private fun request(url: String): Request =
    Request.Builder()
      .url(url)
      .header("User-Agent", "BiliTVNative-Updater")
      .header("Cache-Control", "no-cache")
      .build()

  private fun <T> fromSources(origin: String, seconds: Long, action: (okhttp3.Response) -> T): T {
    val ticket = generation.get()
    var failure: IOException? = null
    for (url in UpdateDownloadSources.urls(origin)) {
      if (Thread.currentThread().isInterrupted || generation.get() != ticket) {
        throw UpdateException(UpdateError.Network, "更新已取消")
      }
      val call = http.newCall(request(url))
      call.timeout().timeout(seconds, TimeUnit.SECONDS)
      activeCalls.add(call)
      try {
        return call.execute().use { response ->
          if (generation.get() != ticket || Thread.currentThread().isInterrupted) {
            throw UpdateException(UpdateError.Network, "更新已取消")
          }
          if (!response.isSuccessful) {
            throw UpdateException(UpdateError.Http, "更新源返回 ${response.code}")
          }
          action(response)
        }
      } catch (error: IOException) {
        if (generation.get() != ticket || Thread.currentThread().isInterrupted) throw error
        // 校验类失败是终局结论：换源站再下一遍只会白等，且不能因此放宽校验。
        if (error is UpdateException && error.kind != UpdateError.Network && error.kind != UpdateError.Http) {
          throw error
        }
        // 镜像挂了就换源站；两个都挂时把最后一次失败抛给界面。
        failure = error
      } finally {
        activeCalls.remove(call)
      }
    }
    throw failure ?: UpdateException(UpdateError.Network, "更新源不可用")
  }

  override fun latest(): AppUpdate = fromSources(AppUpdate.MANIFEST_URL, MANIFEST_TIMEOUT_SECONDS) { response ->
    val body = response.body ?: throw UpdateException(UpdateError.Http, "更新信息为空")
    val bytes = body.byteStream().use { input ->
      val out = ByteArrayOutputStream()
      val buffer = ByteArray(4096)
      while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        if (out.size() + read > MAX_MANIFEST_BYTES) {
          throw UpdateException(UpdateError.Metadata, "更新信息过大")
        }
        out.write(buffer, 0, read)
      }
      out.toByteArray()
    }
    val text = bytes.toString(Charsets.UTF_8)
    try {
      AppUpdate.parse(text)
    } catch (error: Exception) {
      throw UpdateException(UpdateError.Metadata, "更新信息格式不正确")
    }
  }

  override fun download(update: AppUpdate, file: File, progress: (Int) -> Unit) {
    // 上次已完整下载且校验通过就直接复用，避免重复消耗流量。
    if (UpdateFiles.verify(file, update)) {
      progress(100)
      return
    }
    file.delete()
    fromSources(update.downloadUrl, DOWNLOAD_TIMEOUT_SECONDS) { response ->
      val body = response.body ?: throw UpdateException(UpdateError.Http, "安装包为空")
      val length = body.contentLength()
      if (length >= 0 && length != update.size) {
        throw UpdateException(UpdateError.Checksum, "安装包长度异常")
      }
      progress(0)
      body.byteStream().use { input -> UpdateFiles.receive(input, file, update, progress) }
    }
  }

  override fun cancel() {
    generation.incrementAndGet()
    // Socket/TLS 收尾可能阻塞，绝不能放在主线程；先快照再异步取消，避免误伤新请求。
    val calls = activeCalls.toList()
    if (calls.isEmpty()) return
    cancellationExecutor.execute { calls.forEach { runCatching { it.cancel() } } }
  }

  override fun close() {
    cancel()
    cancellationExecutor.shutdown()
    http.connectionPool.evictAll()
    http.dispatcher.executorService.shutdown()
  }

  companion object {
    private const val MANIFEST_TIMEOUT_SECONDS = 15L
    // 家宽直连 GitHub 实测只有 25KB/s 上下，6MB 的包要跑四五分钟；给足 20 分钟并且靠 readTimeout 兜底卡死。
    private const val DOWNLOAD_TIMEOUT_SECONDS = 1200L
    private const val MAX_MANIFEST_BYTES = 64 * 1024

    private fun defaultClient(): OkHttpClient =
      OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addNetworkInterceptor { chain ->
          val url = chain.request().url
          // 重定向目标同样要过白名单，避免发布页被换到任意主机。
          if (url.scheme != "https" || url.host !in UpdateDownloadSources.hosts) {
            throw UpdateException(UpdateError.Http, "更新下载地址不受支持")
          }
          chain.proceed(chain.request())
        }
        .build()
  }
}
