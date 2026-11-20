package com.kirin.bilitv.core.update

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException

interface AppUpdateSource : java.io.Closeable {
  val sourceReport: String
  fun latest(): AppUpdate
  fun download(update: AppUpdate, file: File, progress: (Int) -> Unit)
  fun cancel()
}

/**
 * 更新链路固定为 NAS 局域网主源 → 国内加速 → GitHub 原站。
 * 每次只给单个源较短超时，失败原因按源记录，界面直接展示，不会静默吞掉。
 */
class AppUpdateRepository internal constructor(
  private val http: OkHttpClient,
  private val endpoints: List<UpdateEndpoint> = UpdateEndpoints.all,
) : AppUpdateSource {
  constructor() : this(defaultClient())

  @Volatile
  override var sourceReport: String = ""
    private set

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

  private fun <T> fromSources(
    sources: List<UpdateEndpoint>,
    seconds: Long,
    urlOf: (UpdateEndpoint) -> String,
    action: (okhttp3.Response) -> T,
  ): T {
    val ticket = generation.get()
    var failure: IOException? = null
    val attempts = mutableListOf<String>()
    for (source in sources) {
      if (Thread.currentThread().isInterrupted || generation.get() != ticket) {
        throw UpdateException(UpdateError.Network, "更新已取消")
      }
      val call = http.newCall(request(urlOf(source)))
      call.timeout().timeout(seconds, TimeUnit.SECONDS)
      activeCalls.add(call)
      try {
        val result = call.execute().use { response ->
          if (generation.get() != ticket || Thread.currentThread().isInterrupted) {
            throw UpdateException(UpdateError.Network, "更新已取消")
          }
          if (!response.isSuccessful) {
            throw UpdateException(UpdateError.Http, "HTTP ${response.code}")
          }
          action(response)
        }
        attempts += "${source.label}：成功"
        sourceReport = attempts.joinToString(" · ")
        return result
      } catch (error: IOException) {
        if (generation.get() != ticket || Thread.currentThread().isInterrupted) throw error
        failure = error
        attempts += "${source.label}：${sourceFailure(error)}"
        sourceReport = attempts.joinToString(" · ")
      } finally {
        activeCalls.remove(call)
      }
    }
    throw failure ?: UpdateException(UpdateError.Network, "更新源不可用")
  }

  override fun latest(): AppUpdate = fromSources(
    sources = endpoints,
    seconds = MANIFEST_TIMEOUT_SECONDS,
    urlOf = UpdateEndpoint::manifestUrl,
  ) { response ->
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
      sourceReport = "本地缓存：SHA-256 已通过"
      return
    }
    file.delete()
    fromSources(
      sources = endpoints,
      seconds = DOWNLOAD_TIMEOUT_SECONDS,
      urlOf = { update.downloadUrl(it) },
    ) { response ->
      val body = response.body ?: throw UpdateException(UpdateError.Http, "安装包为空")
      val length = body.contentLength()
      if (length >= 0 && length != update.size) {
        throw UpdateException(UpdateError.Checksum, "安装包长度异常")
      }
      progress(0)
      body.byteStream().use { input -> UpdateFiles.receive(input, file, update, progress) }
    }
    sourceReport = "$sourceReport（SHA-256 已通过）"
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

  private companion object {
    private const val MANIFEST_TIMEOUT_SECONDS = 5L
    // 每个源独立限时 5 分钟，失败立即换下一个源；不再沿用单源 20 分钟的等待。
    private const val DOWNLOAD_TIMEOUT_SECONDS = 300L
    private const val MAX_MANIFEST_BYTES = 64 * 1024

    fun sourceFailure(error: IOException): String {
      if (error is UpdateException) {
        return when (error.kind) {
          UpdateError.Http -> error.message ?: "HTTP 错误"
          UpdateError.Metadata -> "更新信息格式错误"
          UpdateError.Checksum -> "SHA-256 不通过"
          UpdateError.Package -> "安装包不合格"
          UpdateError.Installer -> "安装器失败"
          UpdateError.Network -> "网络不可用"
        }
      }
      if (error is SocketTimeoutException) return "超时"
      if (error is UnknownHostException) return "域名解析失败"
      if (error is ConnectException) return "连接失败"
      if (error is SSLException) return "TLS 失败"
      val cause = generateSequence<Throwable>(error) { it.cause }.toList()
      if (cause.any { it is SocketTimeoutException }) return "超时"
      return "网络中断"
    }

    fun defaultClient(): OkHttpClient =
      OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .addNetworkInterceptor { chain ->
          val url = chain.request().url
          // 重定向目标同样要过白名单，避免发布页被换到任意主机。
          if (!UpdateEndpoints.isAllowed(url)) {
            throw UpdateException(UpdateError.Http, "更新下载地址不受支持")
          }
          chain.proceed(chain.request())
        }
        .build()
  }
}
