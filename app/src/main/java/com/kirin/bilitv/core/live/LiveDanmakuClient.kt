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
private const val DiagDanmakuLogs = false
private const val DiagDanmakuLogTag = "LiveDanmakuDiag"

/** 弹幕连接的三态：连上、正在连、已放弃（UI 据此把「弹幕」置灰）。 */
enum class LiveDanmakuState {
  Connecting,
  Connected,
  Unavailable,
}

/**
 * B 站直播弹幕长连接（v1 协议）。
 *
 * 包格式：4B 总长 / 2B 头长(16) / 2B 协议版本 / 4B 操作码 / 4B 序号，随后是包体。
 * 协议版本：0/1 明文，2 zlib，3 brotli。服务器在同一个连接里会混着下发
 * （实测 auth 回应是 proto=1，人气值是 proto=1，弹幕通知多数是 proto=2，也有 proto=0 的明文），
 * 所以这里四种都要解，否则会「连上了但一条弹幕都不显示」。
 *
 * vc144 修的两个坑：
 * 1. 重连计数器曾经在 onOpen 里清零 —— 服务端一开就关，等于永远「第 0 次失败」，
 *    于是每 3 秒重连一次无限循环（日志里 10 轮以上 danmaku_open/danmaku_failed）。
 *    现在只在「收到鉴权成功回应」时清零，失败按 3s/6s/12s 退避，最多 3 次后放弃。
 * 2. 请求没带 Origin / Referer / User-Agent，部分节点会握手完立刻断；现在补齐。
 */
class LiveDanmakuClient(
  private val scope: CoroutineScope,
  private val onDanmaku: (LiveDanmakuMessage) -> Unit,
  private val onStateChanged: (LiveDanmakuState) -> Unit = {},
) {
  private val client = OkHttpClient.Builder()
    .connectTimeout(ConnectTimeoutSeconds, TimeUnit.SECONDS)
    .readTimeout(0, TimeUnit.MILLISECONDS)
    .retryOnConnectionFailure(true)
    // vc144：comet 的 AAAA 记录在这台电视上会「升级 101 成功后立刻被断」，优先走 IPv4。
    .dns(object : okhttp3.Dns {
      override fun lookup(hostname: String): List<java.net.InetAddress> {
        val all = okhttp3.Dns.SYSTEM.lookup(hostname)
        if (DiagDanmakuLogs) {
          Log.i(DiagDanmakuLogTag, "dns host=$hostname addrs=${all.joinToString(",") { it.hostAddress.orEmpty() }}")
        }
        val v4 = all.filter { address -> address is java.net.Inet4Address }
        return if (v4.isNotEmpty()) v4 else all
      }
    })
    .build()

  private var socket: WebSocket? = null
  private var heartbeatJob: Job? = null
  private var closedByCaller = false
  private var attempts = 0
  private var lastOpenAtMs = 0L
  private var hosts: List<String> = emptyList()
  private var hostIndex = 0
  private var currentHost = ""

  fun connect(
    hosts: List<String>,
    port: Int,
    plainPort: Int,
    token: String,
    roomId: Long,
    uid: Long = 0L,
  ) {
    closedByCaller = false
    attempts = 0
    hostIndex = 0
    this.hosts = hosts.filter { it.isNotBlank() }.distinct()
    if (this.hosts.isEmpty()) {
      giveUp(reason = "blank_host")
      return
    }
    onStateChanged(LiveDanmakuState.Connecting)
    open(
      host = this.hosts[0],
      port = port,
      plainPort = plainPort,
      token = token,
      roomId = roomId,
      uid = uid,
      usePlain = false,
    )
  }

  fun disconnect() {
    closedByCaller = true
    heartbeatJob?.cancel()
    heartbeatJob = null
    socket?.close(NormalCloseCode, "leave")
    socket = null
  }

  private fun open(host: String, port: Int, plainPort: Int, token: String, roomId: Long, uid: Long, usePlain: Boolean) {
    if (host.isBlank()) {
      giveUp(reason = "blank_host")
      return
    }
    currentHost = host
    val url = if (usePlain) "ws://$host:$plainPort/sub" else if (port == DefaultWssPort) "wss://$host/sub" else "wss://$host:$port/sub"
    if (DiagDanmakuLogs) {
      Log.i(DiagDanmakuLogTag, "connect url=$url room=$roomId tokenLen=${token.length} attempt=$attempts")
    }
    lastOpenAtMs = 0L
    val request = Request.Builder()
      .url(url)
      .header("Origin", "https://live.bilibili.com")
      .header("Referer", "https://live.bilibili.com/")
      .header("User-Agent", BrowserUserAgent)
      .build()
    socket = client.newWebSocket(
      request,
      object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
          // 注意：这里不清零 attempts。url 能 open 不代表鉴权通过，服务端可能立刻断开。
          lastOpenAtMs = System.currentTimeMillis()
          if (DiagDanmakuLogs) {
            Log.i(DiagDanmakuLogTag, "open room=$roomId http=${response.code}")
          }
          val authFrame = pack(op = OpAuth, body = authBody(roomId, uid, token))
          if (DiagDanmakuLogs) {
            Log.i(
              DiagDanmakuLogTag,
              "auth_frame len=${authFrame.size} head=${authFrame.take(16).joinToString(",")} " +
                "body=${authBody(roomId, uid, token).take(220)}",
            )
          }
          webSocket.send(authFrame.toByteString())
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

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
          handleFrame(bytes.toByteArray())
        }

        override fun onFailure(webSocket: WebSocket, throwable: Throwable, response: Response?) {
          heartbeatJob?.cancel()
          heartbeatJob = null
          if (DiagDanmakuLogs) {
            Log.e(
              DiagDanmakuLogTag,
              "failed cls=${throwable.javaClass.name} msg=${throwable.message} code=${response?.code} " +
                "sinceOpenMs=${if (lastOpenAtMs > 0L) System.currentTimeMillis() - lastOpenAtMs else -1} " +
                "attempt=$attempts",
            )
          }
          Log.e(LogTag, "danmaku_failed msg=${throwable.message} code=${response?.code}")
          retryOrGiveUp(host = host, port = port, plainPort = plainPort, token = token, roomId = roomId, uid = uid, reason = throwable.javaClass.simpleName)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
          heartbeatJob?.cancel()
          heartbeatJob = null
          if (DiagDanmakuLogs) {
            Log.i(DiagDanmakuLogTag, "closed code=$code reason=$reason")
          }
          Log.i(LogTag, "danmaku_closed code=$code reason=$reason")
          if (!closedByCaller && code != NormalCloseCode) {
            retryOrGiveUp(host = host, port = port, plainPort = plainPort, token = token, roomId = roomId, uid = uid, reason = "close_$code")
          }
        }
      },
    )
  }

  private fun retryOrGiveUp(host: String, port: Int, plainPort: Int, token: String, roomId: Long, uid: Long, reason: String) {
    if (closedByCaller) {
      return
    }
    if (attempts >= MaxAttempts) {
      // B4：getDanmuInfo 会下发一组弹幕节点，旧实现只用第一台；某台节点
      // 101 后立即断开时整场就再也没有弹幕。这里先换节点，全部试完才放弃。
      if (hostIndex < hosts.lastIndex) {
        hostIndex += 1
        attempts = 0
        val nextHost = hosts[hostIndex]
        onStateChanged(LiveDanmakuState.Connecting)
        scope.launch {
          delay(RetryBackoffMs.first())
          if (!closedByCaller) {
            open(
              host = nextHost,
              port = port,
              plainPort = plainPort,
              token = token,
              roomId = roomId,
              uid = uid,
              usePlain = false,
            )
          }
        }
        return
      }
      giveUp(reason = reason)
      return
    }
    val delayMs = RetryBackoffMs.getOrElse(attempts) { RetryBackoffMs.last() }
    attempts += 1
    scope.launch {
      delay(delayMs)
      if (!closedByCaller) {
        // vc144：TLS 通道被服务端 101 后秒断时，退避重试改用明文 ws 端口再试一次。
        open(host = currentHost, port = port, plainPort = plainPort, token = token, roomId = roomId, uid = uid, usePlain = true)
      }
    }
  }

  private fun giveUp(reason: String) {
    heartbeatJob?.cancel()
    heartbeatJob = null
    socket?.cancel()
    socket = null
    Log.e(LogTag, "danmaku_unavailable reason=$reason attempts=$attempts")
    onStateChanged(LiveDanmakuState.Unavailable)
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
        // 0 与 1 都是明文 JSON（实测两种都会出现）。
        ProtoPlain, ProtoRaw -> if (operation == OpNotification) parseMessages(body)
        ProtoZlib -> inflateZlib(body)?.let { handleFrame(it) }
        ProtoBrotli -> inflateBrotli(body)?.let { handleFrame(it) }
        else -> Unit
      }
      if (operation == OpAuthReply) {
        val ok = body.decodeToString().contains("\"code\":0")
        if (DiagDanmakuLogs) {
          Log.i(DiagDanmakuLogTag, "auth_reply ok=$ok body=${body.decodeToString().take(AuthReplyLogLimit)}")
        }
        Log.i(LogTag, "danmaku_auth_reply ok=$ok body=${body.decodeToString().take(AuthReplyLogLimit)}")
        if (ok) {
          attempts = 0
          onStateChanged(LiveDanmakuState.Connected)
        }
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
    const val ProtoRaw = 0
    const val ProtoPlain = 1
    const val ProtoZlib = 2
    const val ProtoBrotli = 3
    const val Sequence = 1
    const val HeartbeatIntervalMs = 30_000L
    const val MaxAttempts = 2
    const val NormalCloseCode = 1000
    const val ConnectTimeoutSeconds = 15L
    const val InflateChunkSize = 16 * 1024
    const val AuthReplyLogLimit = 160
    const val BrowserUserAgent =
      "Mozilla/5.0 (Linux; Android 14; Smart TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
    val RetryBackoffMs = longArrayOf(3_000L, 6_000L, 12_000L)
    val json = Json { ignoreUnknownKeys = true; isLenient = true }
  }
}
