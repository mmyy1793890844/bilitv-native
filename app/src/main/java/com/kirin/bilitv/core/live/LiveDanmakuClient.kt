package com.kirin.bilitv.core.live

import android.util.Log
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.zip.Inflater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

private const val LogTag = LiveRepository.LogTag

/**
 * B 站直播弹幕长连接（v1 协议）。
 *
 * 包格式：4B 总长 / 2B 头长(16) / 2B 协议版本 / 4B 操作码 / 4B 序号，随后是包体。
 * 协议版本：1 明文，2 zlib，3 brotli。服务器会按 auth 里声明的版本下发，
 * 这里三种都兜住（[inflateZlib] / [inflateBrotli]），避免 vc143 之前的“直播包体
 * Brotli 未显式处理”这条老问题复发。
 *
 * 只解析 DANMU_MSG，不保留原始 JSON：一条弹幕只留 text/userName，UI 侧滚动窗口固定 8 条。
 */
class LiveDanmakuClient(
  private val scope: CoroutineScope,
  private val onDanmaku: (LiveDanmakuMessage) -> Unit,
) {
  private val client = OkHttpClient.Builder()
    .connectTimeout(ConnectTimeoutSeconds, TimeUnit.SECONDS)
    .readTimeout(0, TimeUnit.MILLISECONDS)
    .retryOnConnectionFailure(true)
    .build()

  private var socket: WebSocket? = null
  private var heartbeatJob: Job? = null
  private var closedByCaller = false
  private var retries = 0

  fun connect(host: String, token: String, roomId: Long, uid: Long = 0L) {
    closedByCaller = false
    retries = 0
    open(host = host, token = token, roomId = roomId, uid = uid)
  }

  fun disconnect() {
    closedByCaller = true
    heartbeatJob?.cancel()
    heartbeatJob = null
    socket?.close(NormalCloseCode, "leave")
    socket = null
  }

  private fun open(host: String, token: String, roomId: Long, uid: Long) {
    if (host.isBlank()) return
    val url = "wss://$host/sub"
    Log.i(LogTag, "danmaku_connect url=$url room=$roomId")
    val request = Request.Builder().url(url).build()
    socket = client.newWebSocket(
      request,
      object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
          retries = 0
          webSocket.send(pack(op = OpAuth, body = authBody(roomId, uid, token)).toByteString())
          webSocket.send(pack(op = OpHeartbeat, body = "{}").toByteString())
          heartbeatJob?.cancel()
          heartbeatJob = scope.launch {
            while (isActive) {
              delay(HeartbeatIntervalMs)
              webSocket.send(pack(op = OpHeartbeat, body = "{}").toByteString())
            }
          }
          Log.i(LogTag, "danmaku_open room=$roomId")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
          Log.i(LogTag, "danmaku_text_frame ignored")
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
          handleFrame(bytes.toByteArray())
        }

        override fun onFailure(webSocket: WebSocket, throwable: Throwable, response: Response?) {
          heartbeatJob?.cancel()
          heartbeatJob = null
          Log.e(LogTag, "danmaku_failed msg=${throwable.message} code=${response?.code}")
          if (!closedByCaller && retries < MaxRetries) {
            retries += 1
            scope.launch {
              delay(RetryDelayMs)
              if (!closedByCaller) open(host = host, token = token, roomId = roomId, uid = uid)
            }
          }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
          heartbeatJob?.cancel()
          heartbeatJob = null
          Log.i(LogTag, "danmaku_closed code=$code reason=$reason")
        }
      },
    )
  }

  private fun authBody(roomId: Long, uid: Long, token: String): String {
    return buildString {
      append("{\"uid\":").append(uid)
      append(",\"roomid\":").append(roomId)
      append(",\"protover\":2,\"platform\":\"web\",\"type\":2")
      append(",\"key\":\"").append(token).append("\"}")
    }
  }

  /** 一帧里可能套多层包（zlib/brotli 解出来的仍是带头部的包），这里递归拆。 */
  private fun handleFrame(bytes: ByteArray) {
    var offset = 0
    while (offset + HeaderLength <= bytes.size) {
      val total = readInt(bytes, offset)
      val headerLength = readShort(bytes, offset + 4)
      val protocol = readShort(bytes, offset + 6)
      val operation = readInt(bytes, offset + 8)
      if (total <= 0 || offset + total > bytes.size || headerLength < HeaderLength) return
      val body = bytes.copyOfRange(offset + headerLength, offset + total)
      offset += total
      when (protocol) {
        ProtoPlain -> if (operation == OpNotification) parseMessages(body)
        ProtoZlib -> inflateZlib(body)?.let { handleFrame(it) }
        ProtoBrotli -> inflateBrotli(body)?.let { handleFrame(it) }
        else -> Unit
      }
      if (operation == OpAuthReply) {
        Log.i(LogTag, "danmaku_auth_reply body=${body.decodeToString().take(AuthReplyLogLimit)}")
      }
    }
  }

  private fun parseMessages(body: ByteArray) {
    val text = body.decodeToString()
    if (!text.contains("DANMU_MSG")) return
    val array = runCatching { json.parseToJsonElement(text) as? JsonArray }.getOrNull() ?: return
    array.forEach { element ->
      val message = element as? JsonObject ?: return@forEach
      val command = message["cmd"]?.jsonPrimitive?.content.orEmpty()
      if (!command.startsWith("DANMU_MSG")) return@forEach
      val info = message["info"] as? JsonArray ?: return@forEach
      val content = ((info.getOrNull(1) as? JsonArray)?.getOrNull(0))
        ?.let { element -> runCatching { element.jsonPrimitive.content }.getOrNull() }
        .orEmpty()
      if (content.isBlank()) return@forEach
      val userName = ((info.getOrNull(2) as? JsonArray)?.getOrNull(1))
        ?.let { element -> runCatching { element.jsonPrimitive.content }.getOrNull() }
        .orEmpty()
      onDanmaku(
        LiveDanmakuMessage(
          text = content,
          userName = userName,
          receivedAtMs = System.currentTimeMillis(),
        ),
      )
    }
  }

  private fun pack(op: Int, body: String, protocol: Int = ProtoPlain): ByteArray {
    val payload = body.toByteArray(StandardCharsets.UTF_8)
    val header = ByteArray(HeaderLength)
    writeInt(header, 0, HeaderLength + payload.size)
    writeShort(header, 4, HeaderLength)
    writeShort(header, 6, protocol)
    writeInt(header, 8, op)
    writeInt(header, 12, Sequence)
    return header + payload
  }

  private fun inflateZlib(body: ByteArray): ByteArray? {
    return runCatching {
      val inflater = Inflater()
      inflater.setInput(body)
      val output = ByteArrayOutputStream(body.size * 4)
      val chunk = ByteArray(InflateChunkSize)
      while (!inflater.finished()) {
        val count = inflater.inflate(chunk)
        if (count <= 0) break
        output.write(chunk, 0, count)
      }
      inflater.end()
      output.toByteArray()
    }.onFailure { error -> Log.e(LogTag, "danmaku_zlib_failed msg=${error.message}") }.getOrNull()
  }

  /** protover=3 的包体是 brotli（org.brotli:dec 由 okhttp-brotli 传递进来）。 */
  private fun inflateBrotli(body: ByteArray): ByteArray? {
    return runCatching {
      org.brotli.dec.BrotliInputStream(body.inputStream()).use { stream -> stream.readBytes() }
    }.onFailure { error -> Log.e(LogTag, "danmaku_brotli_failed msg=${error.message}") }.getOrNull()
  }

  private fun readInt(bytes: ByteArray, offset: Int): Int {
    return ((bytes[offset].toInt() and 0xFF) shl 24) or
      ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
      ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
      (bytes[offset + 3].toInt() and 0xFF)
  }

  private fun readShort(bytes: ByteArray, offset: Int): Int {
    return ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
  }

  private fun writeInt(bytes: ByteArray, offset: Int, value: Int) {
    bytes[offset] = ((value shr 24) and 0xFF).toByte()
    bytes[offset + 1] = ((value shr 16) and 0xFF).toByte()
    bytes[offset + 2] = ((value shr 8) and 0xFF).toByte()
    bytes[offset + 3] = (value and 0xFF).toByte()
  }

  private fun writeShort(bytes: ByteArray, offset: Int, value: Int) {
    bytes[offset] = ((value shr 8) and 0xFF).toByte()
    bytes[offset + 1] = (value and 0xFF).toByte()
  }

  private companion object {
    const val HeaderLength = 16
    const val OpHeartbeat = 2
    const val OpNotification = 5
    const val OpAuth = 7
    const val OpAuthReply = 8
    const val ProtoPlain = 1
    const val ProtoZlib = 2
    const val ProtoBrotli = 3
    const val Sequence = 1
    const val HeartbeatIntervalMs = 30_000L
    const val RetryDelayMs = 3_000L
    const val MaxRetries = 2
    const val NormalCloseCode = 1000
    const val ConnectTimeoutSeconds = 15L
    const val InflateChunkSize = 16 * 1024
    const val AuthReplyLogLimit = 160
    val json = Json { ignoreUnknownKeys = true; isLenient = true }
  }
}
