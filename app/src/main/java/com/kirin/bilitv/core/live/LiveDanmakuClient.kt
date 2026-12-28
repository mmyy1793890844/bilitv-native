package com.kirin.bilitv.core.live

import com.kirin.bilitv.core.logging.BiliLog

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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

private const val LogTag = LiveRepository.LogTag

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

/** 自动重连要复用同一组 token/host，换房间时必须整组替换。 */
private data class LiveDanmakuConnectArgs(
  val hosts: List<String>,
  val port: Int,
  val plainPort: Int,
  val token: String,
  val roomId: Long,
  val uid: Long,
  /** danmu_info 下发的 token 与请求时的登录会话绑定，握手必须带上同一份 Cookie。 */
  val cookie: String?,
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
    // FIX-LIVE-DANMAKU2：B 站 comet 节点在 ALPN 里声明支持 h2，OkHttp 默认会协商到 h2，
    // 而 WebSocket 握手（Connection: Upgrade）在 h2 里是非法的——对端收到请求就直接断，
    // 真机表现为「101 都看不到、立刻 EOFException」且无 HTTP 状态码。锁死 HTTP/1.1 才走得到 101。
    .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
    .connectTimeout(ConnectTimeoutSeconds, TimeUnit.SECONDS)
    .readTimeout(0, TimeUnit.MILLISECONDS)
    .retryOnConnectionFailure(true)
    // vc144：comet 的 AAAA 记录在这台电视上会「升级 101 成功后立刻被断」，优先走 IPv4。
    // FIX-LIVE-DANMAKU：真机日志出现过 Unable to resolve host "*.chat.bilibili.com"，
    // 系统 DNS 拿不到 IPv4 时改走 DoH，不能让整场直播直接没弹幕。
    .dns(object : okhttp3.Dns {
      override fun lookup(hostname: String): List<java.net.InetAddress> {
        val all = runCatching { okhttp3.Dns.SYSTEM.lookup(hostname) }.getOrDefault(emptyList())
        val v4 = all.filterIsInstance<java.net.Inet4Address>()
        if (v4.isNotEmpty()) return v4
        val fallback = resolveViaDoh(hostname)
        return if (fallback.isNotEmpty()) fallback else all
      }
    })
    .build()

  // DoH 本身固定打阿里公共 DNS 的 IP，避免兜底解析又依赖同一套坏掉的系统 DNS。
  private val dohClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(DohTimeoutSeconds, TimeUnit.SECONDS)
      .readTimeout(DohTimeoutSeconds, TimeUnit.SECONDS)
      .dns(object : okhttp3.Dns {
        override fun lookup(hostname: String): List<java.net.InetAddress> {
          return if (hostname == DohHost) {
            listOf(java.net.InetAddress.getByName(DohBootstrapIp))
          } else {
            okhttp3.Dns.SYSTEM.lookup(hostname)
          }
        }
      })
      .build()
  }

  private fun resolveViaDoh(hostname: String): List<java.net.InetAddress> {
    return runCatching {
      val url = "https://$DohHost/dns-query?name=$hostname&type=A"
      val request = Request.Builder().url(url).header("accept", "application/dns-json").build()
      dohClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          emptyList()
        } else {
          val root = Json.parseToJsonElement(response.body?.string().orEmpty()) as? JsonObject
          val answers = root?.get("Answer") as? JsonArray
          answers?.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val address = obj["data"]?.jsonPrimitive?.content.orEmpty()
            runCatching { java.net.InetAddress.getByName(address) }.getOrNull()
              ?.takeIf { it is java.net.Inet4Address }
          }.orEmpty()
        }
      }
    }.onFailure { error ->
      BiliLog.w(LogTag, "danmaku_doh_failed host=$hostname msg=${error.message}")
    }.getOrDefault(emptyList())
  }

  private var socket: WebSocket? = null
  private var heartbeatJob: Job? = null
  private var retryJob: Job? = null
  private var autoReconnectJob: Job? = null
  private var reconnectAttempts = 0
  private var lastConnectArgs: LiveDanmakuConnectArgs? = null
  private val stateLock = Any()
  @Volatile private var closedByCaller = false
  private val generation = LiveDanmakuGeneration()
  /** 诊断日志预算：每次连接重置，只打前若干帧/包体，用完即静音。 */
  private val frameLogBudget = java.util.concurrent.atomic.AtomicInteger(0)
  private val bodyLogBudget = java.util.concurrent.atomic.AtomicInteger(0)
  private val skipLogBudget = java.util.concurrent.atomic.AtomicInteger(0)
  private var retryPolicy = LiveDanmakuRetryPolicy(emptyList())
  private var attempts = 0

  fun connect(
    hosts: List<String>,
    port: Int,
    plainPort: Int,
    token: String,
    roomId: Long,
    uid: Long = 0L,
    cookie: String? = null,
    automatic: Boolean = false,
  ): Unit = synchronized(stateLock) {
    disconnect()
    closedByCaller = false
    attempts = 0
    // 自动重连保留退避档位；用户重新进房/开关弹幕才从头算。
    if (!automatic) reconnectAttempts = 0
    lastConnectArgs = LiveDanmakuConnectArgs(hosts, port, plainPort, token, roomId, uid, cookie)
    retryPolicy = LiveDanmakuRetryPolicy(hosts)
    val initial = retryPolicy.initialTarget()
    if (initial == null) {
      giveUp(generation.token(), reason = "blank_host")
      return
    }
    emitState(generation.token(), LiveDanmakuState.Connecting)
    open(initial, port, plainPort, token, roomId, uid, cookie)
  }

  fun disconnect(): Unit = synchronized(stateLock) {
    closedByCaller = true
    generation.next() // Invalidate socket callbacks and delayed retries before closing the old socket.
    autoReconnectJob?.cancel()
    autoReconnectJob = null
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
    BiliLog.i(LogTag, "danmaku_state state=$state generation=$ticket")
    onStateChanged(state)
  }

  private fun open(
    target: LiveDanmakuTarget,
    port: Int,
    plainPort: Int,
    token: String,
    roomId: Long,
    uid: Long,
    cookie: String?,
  ): Unit = synchronized(stateLock) {
    if (closedByCaller) return
    frameLogBudget.set(0)
    bodyLogBudget.set(0)
    skipLogBudget.set(0)
    val ticket = generation.next() // Every socket, not only every room, gets its own generation.
    val url = if (target.usePlain) {
      "ws://${target.host}:$plainPort/sub"
    } else if (port == DefaultWssPort) {
      "wss://${target.host}/sub"
    } else {
      "wss://${target.host}:$port/sub"
    }
    val requestBuilder = Request.Builder()
      .url(url)
      .header("Origin", "https://live.bilibili.com")
      .header("Referer", "https://live.bilibili.com/")
      .header("User-Agent", BrowserUserAgent)
    // FIX-LIVE-DANMAKU：登录态下 token 与会话绑定，裸握手会被服务端 101 后立刻 EOF（真机实测）。
    cookie?.takeIf { it.isNotBlank() }?.let { requestBuilder.header("Cookie", it) }
    val request = requestBuilder.build()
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
          BiliLog.i(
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
          BiliLog.e(LogTag, "danmaku_failed msg=${throwable.message} code=${response?.code} generation=$ticket")
          retryOrGiveUp(ticket, target, port, plainPort, token, roomId, uid, cookie, throwable.javaClass.simpleName)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
          if (!isCurrent(ticket) || !failureHandled.compareAndSet(false, true)) return
          localHeartbeat?.cancel()
          synchronized(stateLock) {
            if (heartbeatJob === localHeartbeat) heartbeatJob = null
          }
          BiliLog.i(LogTag, "danmaku_closed code=$code reason=$reason generation=$ticket")
          // A server-side close, including 1000, is terminal for this socket and must not leave UI Connected.
          retryOrGiveUp(ticket, target, port, plainPort, token, roomId, uid, cookie, "close_$code")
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
    cookie: String?,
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
    BiliLog.i(
      LogTag,
      "danmaku_retry generation=$ticket hostIndex=${next.hostIndex} " +
        "protocol=${if (next.usePlain) "ws" else "wss"} delayMs=$delayMs attempt=$attempts",
    )
    emitState(ticket, LiveDanmakuState.Connecting)
    retryJob = scope.launch {
      delay(delayMs)
      if (isCurrent(ticket)) open(next, port, plainPort, token, roomId, uid, cookie)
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
    BiliLog.e(LogTag, "danmaku_unavailable reason=$reason attempts=$attempts generation=$ticket")
    BiliLog.i(LogTag, "danmaku_state state=${LiveDanmakuState.Unavailable} generation=$ticket")
    onStateChanged(LiveDanmakuState.Unavailable)
    // FIX-LIVE-DANMAKU：上游偶发 EOF 后原来永久置灰，用户只能手动关开；改成自动退避重连。
    scheduleAutoReconnect()
  }

  /** 单次 EOF / DNS 抖动不该让整场直播一直没弹幕；10s→20s→40s→80s 封顶后持续重试。 */
  private fun scheduleAutoReconnect(): Unit = synchronized(stateLock) {
    if (closedByCaller) return
    val args = lastConnectArgs ?: return
    autoReconnectJob?.cancel()
    val attempt = reconnectAttempts
    reconnectAttempts += 1
    val delayMs = minOf(AutoReconnectMaxMs, AutoReconnectBaseMs * (1L shl minOf(attempt, 3)))
    BiliLog.i(LogTag, "danmaku_auto_reconnect delayMs=$delayMs attempt=${attempt + 1}")
    autoReconnectJob = scope.launch {
      delay(delayMs)
      if (!closedByCaller) {
        connect(
          hosts = args.hosts,
          port = args.port,
          plainPort = args.plainPort,
          token = args.token,
          roomId = args.roomId,
          uid = args.uid,
          cookie = args.cookie,
          automatic = true,
        )
      }
    }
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
      // 诊断用：只打前若干帧，避免刷屏。定位「已连接但收不到消息」时看这行就知道有没有帧回来。
      if (frameLogBudget.getAndIncrement() < FrameLogLimit) {
        BiliLog.i(
          LogTag,
          "danmaku_frame total=$total header=$headerLength proto=$protocol op=$operation len=${body.size}",
        )
      }
      when (protocol) {
        // 0 与 1 都是明文 JSON（实测两种都会出现）。
        ProtoPlain, ProtoRaw -> if (operation == OpNotification) parseMessages(body, ticket)
        ProtoZlib -> inflateZlib(body)?.let { handleFrame(it, ticket) }
        ProtoBrotli -> inflateBrotli(body)?.let { handleFrame(it, ticket) }
        else -> Unit
      }
      if (operation == OpAuthReply) {
        val ok = body.decodeToString().contains("\"code\":0")
        BiliLog.i(LogTag, "danmaku_auth_reply ok=$ok body=${body.decodeToString().take(AuthReplyLogLimit)}")
        if (ok) {
          emitState(ticket, LiveDanmakuState.Connected)
        }
      }
    }
  }

  private fun parseMessages(body: ByteArray, ticket: Long) {
    val text = body.decodeToString()
    if (!text.contains("DANMU_MSG")) {
      if (bodyLogBudget.getAndIncrement() < BodyLogLimit) {
        BiliLog.i(LogTag, "danmaku_body_no_danmu len=${body.size} head=${text.take(BodyLogHead)}")
      }
      return
    }
    // FIX-LIVE-DANMAKU4：解压后的 body 通常是「多个 JSON 对象首尾相接」，不是 JSON 数组。
    // 旧实现直接 parseToJsonElement(text) as? JsonArray，遇到串联对象必然解析失败，
    // 结果就是 auth code=0 已连接、界面却永远「等待消息」。
    val raw = text.trim()
    val elements: List<JsonElement> = if (raw.startsWith("[")) {
      runCatching { json.parseToJsonElement(raw) as? JsonArray }.getOrNull()?.toList().orEmpty()
    } else {
      splitJsonObjects(raw).mapNotNull { chunk ->
        runCatching { json.parseToJsonElement(chunk) as? JsonObject }.getOrNull()
      }
    }
    var matched = 0
    val cmds = ArrayList<String>()
    fun logSkip(reason: String, command: String, detail: String) {
      if (skipLogBudget.getAndIncrement() < SkipLogLimit) {
        BiliLog.i(LogTag, "danmaku_skip reason=$reason cmd=$command detail=${detail.take(SkipDetailLimit)}")
      }
    }
    elements.forEach { element ->
      val message = element as? JsonObject ?: return@forEach
      val command = message["cmd"]?.jsonPrimitive?.content.orEmpty()
      if (cmds.size < CmdSummaryLimit) cmds.add(command)
      // 普通弹幕的 cmd 常带长尾（DANMU_MSG:4:0:2:2:2:0），startsWith 会漏；contains 更稳。
      if (!command.contains("DANMU_MSG")) return@forEach
      val info = message["info"] as? JsonArray
      if (info == null) {
        logSkip("no_info", command, "keys=" + message.keys.joinToString(","))
        return@forEach
      }
      val textNode = info.getOrNull(1)
      // FIX-LIVE-DANMAKU5：B 站现行 DANMU_MSG 的 info[1] 直接就是弹幕文本（JsonPrimitive），
      // 旧格式才是 [文本, ...] 数组。只认数组会把所有弹幕当空文本丢掉——1.0.94 真机日志实锤：
      // danmaku_skip reason=blank_text cmd=DANMU_MSG detail=info1="不得不品的一环"。
      val content = when (textNode) {
        is JsonArray -> (textNode.getOrNull(0))
          ?.let { node -> runCatching { node.jsonPrimitive.content }.getOrNull() }
          .orEmpty()
        null, is JsonNull -> ""
        else -> runCatching { textNode.jsonPrimitive.content }.getOrNull().orEmpty()
      }
      if (content.isBlank()) {
        logSkip("blank_text", command, "info1=$textNode")
        return@forEach
      }
      if (!isCurrent(ticket)) return@forEach
      matched += 1
      val userName = when (val user = info.getOrNull(2)) {
        // 旧格式 info[2] = [uid, 用户名, ...]；新格式可能是对象 {"uname":...}。
        is JsonArray -> (user.getOrNull(1))
          ?.let { node -> runCatching { node.jsonPrimitive.content }.getOrNull() }
          .orEmpty()
        is JsonObject -> (user["uname"] as? JsonPrimitive)?.content.orEmpty()
        else -> ""
      }
      onDanmaku(
        LiveDanmakuMessage(
          text = content,
          userName = userName,
          receivedAtMs = System.currentTimeMillis(),
        ),
      )
    }
    if (bodyLogBudget.getAndIncrement() < BodyLogLimit) {
      BiliLog.i(
        LogTag,
        "danmaku_body len=${body.size} objects=${elements.size} matched=$matched cmds=${cmds.joinToString("|")}",
      )
    }
  }

  /** 把「{...}{...}{...}」按括号深度切成独立对象；字符串里的括号与转义不影响切分。 */
  private fun splitJsonObjects(text: String): List<String> {
    val out = ArrayList<String>()
    var depth = 0
    var inString = false
    var escaped = false
    var start = -1
    for (index in text.indices) {
      val ch = text[index]
      if (inString) {
        when {
          escaped -> escaped = false
          ch == '\\' -> escaped = true
          ch == '"' -> inString = false
        }
        continue
      }
      when (ch) {
        '"' -> inString = true
        '{' -> {
          if (depth == 0) start = index
          depth += 1
        }
        '}' -> {
          depth -= 1
          if (depth == 0 && start >= 0) {
            out.add(text.substring(start, index + 1))
            start = -1
          }
        }
      }
    }
    return out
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
    }.onFailure { error -> BiliLog.e(LogTag, "danmaku_zlib_failed msg=${error.message}") }.getOrNull()
  }

  /** protover=3 的包体是 brotli（org.brotli:dec 由 okhttp-brotli 传递进来）。 */
  private fun inflateBrotli(body: ByteArray): ByteArray? {
    return runCatching {
      org.brotli.dec.BrotliInputStream(body.inputStream()).use { stream -> stream.readBytes() }
    }.onFailure { error -> BiliLog.e(LogTag, "danmaku_brotli_failed msg=${error.message}") }.getOrNull()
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
    const val FrameLogLimit = 300
    const val BodyLogLimit = 80
    const val SkipLogLimit = 40
    const val SkipDetailLimit = 220
    const val CmdSummaryLimit = 8
    const val BodyLogHead = 160
    const val BrowserUserAgent =
      "Mozilla/5.0 (Linux; Android 14; Smart TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
    const val ProtocolRetryBackoffMs = 1_000L
    const val NodeRetryBackoffMs = 1_000L
    const val DohHost = "dns.alidns.com"
    const val DohBootstrapIp = "223.5.5.5"
    const val DohTimeoutSeconds = 5L
    const val AutoReconnectBaseMs = 10_000L
    const val AutoReconnectMaxMs = 80_000L
    val json = Json { ignoreUnknownKeys = true; isLenient = true }
  }
}
