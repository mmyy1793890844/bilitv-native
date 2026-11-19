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

internal data class LiveDanmakuTarget(
  val host: String,
  val hostIndex: Int,
  val usePlain: Boolean,
)

/** Deterministic WSS -> WS -> next-host fallback. A null next target is the terminal state. */
internal class LiveDanmakuRetryPolicy(hosts: List<String>) {
  private val hosts = hosts.filter { it.isNotBlank() }.distinct()

  fun initialTarget(): LiveDanmakuTarget? = if (hosts.isEmpty()) null else target(hostIndex = 0, usePlain = false)

  fun nextAfterFailure(failed: LiveDanmakuTarget): LiveDanmakuTarget? {
    if (!failed.usePlain) return target(failed.hostIndex, usePlain = true)
    val nextHostIndex = failed.hostIndex + 1
    return if (nextHostIndex <= hosts.lastIndex) target(nextHostIndex, usePlain = false) else null
  }

  private fun target(hostIndex: Int, usePlain: Boolean) =
    LiveDanmakuTarget(host = hosts[hostIndex], hostIndex = hostIndex, usePlain = usePlain)
}

/** Monotonic identity shared by sockets and delayed retries; advancing it invalidates every older callback. */
internal class LiveDanmakuGeneration {
  private val value = java.util.concurrent.atomic.AtomicLong(0L)

  fun next(): Long = value.incrementAndGet()

  fun token(): Long = value.get()

  fun isCurrent(ticket: Long): Boolean = value.get() == ticket
}

/**
 * B 站直播弹幕长连接（v1 协议）。
 *
 * 包格式：4B 总长 / 2B 头长(16) / 2B 协议版本 / 4B 操作码 / 4B 序号，随后是包体。
 * 协议版本：0/1 明文，2 zlib，3 brotli。服务器在同一个连接里会混着下发
 * （实测 auth 回应是 proto=1，人气值是 proto=1，弹幕通知多数是 proto=2，也有 proto=0 的明文），
 * 所以这里四种都要解，否则会「连上了但一条弹幕都不显示」。
 *
 * M05：每个节点明确按 WSS → WS → 下一节点回退，全部失败后进入最终 Unavailable。
 * 鉴权成功不重置失败预算，反复 EOF 不会形成无限重连；每次 socket 和延迟退避均绑定
 * generation，旧回调不能取消新心跳或改写新状态。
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
  private var retryJob: Job? = null
  private val stateLock = Any()
  @Volatile private var closedByCaller = false
  private val generation = LiveDanmakuGeneration()
  private var retryPolicy = LiveDanmakuRetryPolicy(emptyList())
  private var attempts = 0

  fun connect(
    hosts: List<String>,
    port: Int,
    plainPort: Int,
    token: String,
    roomId: Long,
    uid: Long = 0L,
  ): Unit = synchronized(stateLock) {
    disconnect()
    closedByCaller = false
    attempts = 0
    retryPolicy = LiveDanmakuRetryPolicy(hosts)
    val initial = retryPolicy.initialTarget()
    if (initial == null) {
      giveUp(generation.token(), reason = "blank_host")
      return
    }
    emitState(generation.token(), LiveDanmakuState.Connecting)
    open(initial, port, plainPort, token, roomId, uid)
  }

  fun disconnect(): Unit = synchronized(stateLock) {
    closedByCaller = true
    generation.next() // Invalidate socket callbacks and delayed retries before closing the old socket.
    retryJob?.cancel()
    retryJob = null
    heartbeatJob?.cancel()
    heartbeatJob = null
    socket?.close(NormalCloseCode, "leave")
    socket = null
  }

  private fun isCurrent(ticket: Long) = !closedByCaller && generation.isCurrent(ticket)

  private fun emitState(ticket: Long, state: LiveDanmakuState) {
    if (!isCurrent(ticket)) return
    Log.i(LogTag, "danmaku_state state=$state generation=$ticket")
    onStateChanged(state)
  }

  private fun open(target: LiveDanmakuTarget, port: Int, plainPort: Int, token: String, roomId: Long, uid: Long): Unit = synchronized(stateLock) {
    if (closedByCaller) return
    val ticket = generation.next() // Every socket, not only every room, gets its own generation.
    var openedAtMs = 0L
    val url = if (target.usePlain) {
      "ws://${target.host}:$plainPort/sub"
    } else if (port == DefaultWssPort) {
      "wss://${target.host}/sub"
    } else {
      "wss://${target.host}:$port/sub"
    }
    if (DiagDanmakuLogs) {
      Log.i(DiagDanmakuLogTag, "connect url=$url room=$roomId tokenLen=${token.length} attempt=$attempts")
    }
    val request = Request.Builder()
      .url(url)
      .header("Origin", "https://live.bilibili.com")
      .header("Referer", "https://live.bilibili.com/")
      .header("User-Agent", BrowserUserAgent)
      .build()
    socket = client.newWebSocket(
      request,
      object : WebSocketListener() {
        private val failureHandled = java.util.concurrent.atomic.AtomicBoolean(false)
        private var localHeartbeat: Job? = null

        override fun onOpen(webSocket: WebSocket, response: Response) {
          if (!isCurrent(ticket)) {
            webSocket.close(NormalCloseCode, "stale")
            return
          }
          openedAtMs = System.currentTimeMillis()
          val authFrame = pack(op = OpAuth, body = authBody(roomId, uid, token))
          webSocket.send(authFrame.toByteString())
          webSocket.send(pack(op = OpHeartbeat, body = "{}").toByteString())
          val newHeartbeat = scope.launch {
            while (isActive && isCurrent(ticket)) {
              delay(HeartbeatIntervalMs)
              if (isCurrent(ticket)) webSocket.send(pack(op = OpHeartbeat, body = "{}").toByteString())
            }
          }
          localHeartbeat = newHeartbeat
          synchronized(stateLock) {
            if (isCurrent(ticket)) {
              heartbeatJob?.cancel()
              heartbeatJob = newHeartbeat
            } else {
              newHeartbeat.cancel()
            }
          }
          Log.i(
            LogTag,
            "danmaku_open room=$roomId generation=$ticket hostIndex=${target.hostIndex} " +
              "protocol=${if (target.usePlain) "ws" else "wss"}",
          )
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
          if (isCurrent(ticket)) handleFrame(bytes.toByteArray(), ticket)
        }

        override fun onFailure(webSocket: WebSocket, throwable: Throwable, response: Response?) {
          if (!isCurrent(ticket) || !failureHandled.compareAndSet(false, true)) return
          localHeartbeat?.cancel()
          synchronized(stateLock) {
            if (heartbeatJob === localHeartbeat) heartbeatJob = null
          }
          if (DiagDanmakuLogs) {
            Log.e(
              DiagDanmakuLogTag,
              "failed cls=${throwable.javaClass.name} msg=${throwable.message} code=${response?.code} " +
                "sinceOpenMs=${if (openedAtMs > 0L) System.currentTimeMillis() - openedAtMs else -1} " +
                "attempt=$attempts",
            )
          }
          Log.e(LogTag, "danmaku_failed msg=${throwable.message} code=${response?.code} generation=$ticket")
          retryOrGiveUp(ticket, target, port, plainPort, token, roomId, uid, throwable.javaClass.simpleName)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
          if (!isCurrent(ticket) || !failureHandled.compareAndSet(false, true)) return
          localHeartbeat?.cancel()
          synchronized(stateLock) {
            if (heartbeatJob === localHeartbeat) heartbeatJob = null
          }
          Log.i(LogTag, "danmaku_closed code=$code reason=$reason generation=$ticket")
          // A server-side close, including 1000, is terminal for this socket and must not leave UI Connected.
          retryOrGiveUp(ticket, target, port, plainPort, token, roomId, uid, "close_$code")
        }
      },
    )
  }

  private fun retryOrGiveUp(
    ticket: Long,
    failedTarget: LiveDanmakuTarget,
    port: Int,
    plainPort: Int,
    token: String,
    roomId: Long,
    uid: Long,
    reason: String,
  ): Unit = synchronized(stateLock) {
    if (!isCurrent(ticket)) return
    attempts += 1
    val next = retryPolicy.nextAfterFailure(failedTarget)
    if (next == null) {
      giveUp(ticket, reason)
      return
    }
    val sameHost = next.hostIndex == failedTarget.hostIndex
    val delayMs = if (sameHost) ProtocolRetryBackoffMs else NodeRetryBackoffMs
    Log.i(
      LogTag,
      "danmaku_retry generation=$ticket hostIndex=${next.hostIndex} " +
        "protocol=${if (next.usePlain) "ws" else "wss"} delayMs=$delayMs attempt=$attempts",
    )
    emitState(ticket, LiveDanmakuState.Connecting)
    retryJob = scope.launch {
      delay(delayMs)
      if (isCurrent(ticket)) open(next, port, plainPort, token, roomId, uid)
    }
  }

  private fun giveUp(ticket: Long, reason: String): Unit = synchronized(stateLock) {
    if (!isCurrent(ticket)) return
    generation.next() // cancel/giveUp callbacks from this socket must no longer mutate UI state.
    retryJob?.cancel()
    retryJob = null
    heartbeatJob?.cancel()
    heartbeatJob = null
    socket?.cancel()
    socket = null
    Log.e(LogTag, "danmaku_unavailable reason=$reason attempts=$attempts generation=$ticket")
    Log.i(LogTag, "danmaku_state state=${LiveDanmakuState.Unavailable} generation=$ticket")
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
  private fun handleFrame(bytes: ByteArray, ticket: Long) {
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
        ProtoPlain, ProtoRaw -> if (operation == OpNotification) parseMessages(body, ticket)
        ProtoZlib -> inflateZlib(body)?.let { handleFrame(it, ticket) }
        ProtoBrotli -> inflateBrotli(body)?.let { handleFrame(it, ticket) }
        else -> Unit
      }
      if (operation == OpAuthReply) {
        val ok = body.decodeToString().contains("\"code\":0")
        if (DiagDanmakuLogs) {
          Log.i(DiagDanmakuLogTag, "auth_reply ok=$ok body=${body.decodeToString().take(AuthReplyLogLimit)}")
        }
        Log.i(LogTag, "danmaku_auth_reply ok=$ok body=${body.decodeToString().take(AuthReplyLogLimit)}")
        if (ok) {
          emitState(ticket, LiveDanmakuState.Connected)
        }
      }
    }
  }

  private fun parseMessages(body: ByteArray, ticket: Long) {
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
      if (content.isBlank() || !isCurrent(ticket)) return@forEach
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
    const val NormalCloseCode = 1000
    const val ConnectTimeoutSeconds = 15L
    const val InflateChunkSize = 16 * 1024
    const val AuthReplyLogLimit = 160
    const val BrowserUserAgent =
      "Mozilla/5.0 (Linux; Android 14; Smart TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
    const val ProtocolRetryBackoffMs = 1_000L
    const val NodeRetryBackoffMs = 1_000L
    val json = Json { ignoreUnknownKeys = true; isLenient = true }
  }
}
