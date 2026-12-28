package com.kirin.bilitv.core.live

import com.kirin.bilitv.core.logging.BiliLog

import com.kirin.bilitv.core.auth.WbiKeyRepository
import com.kirin.bilitv.core.auth.WbiSigner
import com.kirin.bilitv.core.network.BiliApiClient
import com.kirin.bilitv.core.network.BiliApiEndpoints
import com.kirin.bilitv.core.network.boolean
import com.kirin.bilitv.core.network.int
import com.kirin.bilitv.core.network.long
import com.kirin.bilitv.core.network.obj
import com.kirin.bilitv.core.network.rootObject
import com.kirin.bilitv.core.network.string
import com.kirin.bilitv.core.player.BiliPlaybackHeaders
import com.kirin.bilitv.core.storage.SessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * 直播取流仓库（S1 现场验证过的端点，见 44 号报告 §1）：
 * - room/v1/Room/get_info           房间信息（标题/在线/分区，免签名）
 * - live_user/v1/UserInfo/get_anchor_in_room  主播昵称（免签名）
 * - xlive/web-room/v2/index/getRoomPlayInfo   取流（免 wbi；带 app cookie 才给到原画档）
 *
 * URL 拼法固定为 host + base_url + extra：base_url 在 codec 层且自带 "?"，
 * url_info 只给 host 与 extra。
 */
class LiveRepository(
  private val apiClient: BiliApiClient,
  private val wbiKeyRepository: WbiKeyRepository,
  private val wbiSigner: WbiSigner,
  private val sessionStore: SessionStore,
) {
  suspend fun playbackHeaders(): BiliPlaybackHeaders {
    return BiliPlaybackHeaders(
      sessData = sessionStore.sessData.first(),
      biliJct = sessionStore.biliJct.first(),
    )
  }

  suspend fun getRoomInfo(roomId: Long): LiveRoomInfo {
    val root = apiClient.getJson(
      url = BiliApiEndpoints.LiveRoomInfo,
      params = mapOf("room_id" to roomId.toString()),
    ).rootObject()
    val data = root.obj("data")
    val title = data?.string("title").orEmpty()
    val online = data?.long("online") ?: 0L
    val liveStatus = data?.int("live_status") ?: 0
    val areaName = data?.string("area_name").orEmpty()
    val anchorName = runCatching { fetchAnchorName(roomId) }.getOrDefault("")
    BiliLog.i(
      LogTag,
      "room_info room=$roomId live_status=$liveStatus online=$online area=$areaName title=$title anchor=$anchorName",
    )
    return LiveRoomInfo(
      roomId = roomId,
      title = title,
      anchorName = anchorName,
      online = online,
      liveStatus = liveStatus,
      areaName = areaName,
    )
  }

  suspend fun getStream(roomId: Long, requestedQn: Int): LiveStreamInfo {
    val sessData = sessionStore.sessData.first()
    val biliJct = sessionStore.biliJct.first()
    // FIX-REGRESSION-20261119：部分房间在 250（原画）只给 FLV、不给 HLS，
    // 直接报「no http_hls/ts/avc track」会被误判成直播挂了。按原画→高清→流畅
    // 依次回退，只取 HLS，避免把直播链路改成 FLV。
    val qnCandidates =
      buildList {
        add(requestedQn)
        if (requestedQn == 250) {
          add(150)
          add(80)
        }
      }.distinct()
    var chosen: StreamPick? = null
    var chosenDesc: JsonArray? = null
    var flvPick: StreamPick? = null
    var flvDesc: JsonArray? = null
    var lastCode = 0
    var lastLiveStatus = 0
    for (qn in qnCandidates) {
      val root = apiClient.getJson(
        url = BiliApiEndpoints.LiveRoomPlayInfo,
        params = mapOf(
          "room_id" to roomId.toString(),
          "protocol" to "0,1",
          "format" to "0,1,2",
          "codec" to "0,1",
          "qn" to qn.toString(),
          "platform" to "web",
          "ptype" to "8",
        ),
        sessData = sessData,
        biliJct = biliJct,
      ).rootObject()
      lastCode = root.int("code")
      BiliLog.i(LogTag, "playinfo room=$roomId qn_req=$qn code=$lastCode cookie=${sessData != null}")
      val data = root.obj("data")
      lastLiveStatus = data?.int("live_status") ?: 0
      val playurl = data?.obj("playurl_info")?.obj("playurl")
      val stream = playurl?.get("stream") as? JsonArray ?: continue
      val candidate = pickHlsAvcTs(stream, roomId = roomId, requestedQn = qn)
      if (candidate != null) {
        chosen = candidate
        chosenDesc = playurl["g_qn_desc"] as? JsonArray
        break
      }
      // 部分房间只给 FLV（http_stream）；HLS 全部档位都缺时保留 FLV 兜底。
      if (flvPick == null) {
        pickFlvAvc(stream, roomId = roomId, requestedQn = qn)?.let { pick ->
          flvPick = pick
          flvDesc = playurl["g_qn_desc"] as? JsonArray
        }
      }
    }
    val candidate =
      chosen
        ?: flvPick
        ?: throw IllegalLiveStateException(
          "no http_hls/ts/avc or http_stream/flv/avc track " +
            "(live_status=$lastLiveStatus, code=$lastCode, tried=$qnCandidates)",
        )

    val qualities = parseQualities(qnDesc = chosenDesc ?: flvDesc, acceptQn = candidate.acceptQn)

    BiliLog.i(
      LogTag,
      "stream_chosen protocol=${candidate.stream.protocol} format=${candidate.stream.format} " +
        "codec=${candidate.stream.codec} cur_qn=${candidate.stream.servedQn} host=${candidate.stream.host} " +
        "qualities=${qualities.joinToString { quality -> "${quality.qn}:${quality.desc}" }}",
    )
    return candidate.stream.copy(qualities = qualities)
  }

  /**
   * 档位表取 accept_qn（本房间真的能给的档）∩ g_qn_desc（档位码→中文名），
   * 顺序沿用接口返回的原画→流畅顺序；accept_qn 缺失时退回全部 g_qn_desc。
   */
  private fun parseQualities(qnDesc: JsonArray?, acceptQn: List<Int>): List<LiveQuality> {
    if (qnDesc == null) return emptyList()
    val accept = acceptQn.toSet()
    return qnDesc.mapNotNull { element ->
      val item = element as? JsonObject ?: return@mapNotNull null
      val qn = item["qn"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
      val desc = item.string("desc")
      if (desc.isBlank()) return@mapNotNull null
      if (accept.isNotEmpty() && qn !in accept) return@mapNotNull null
      LiveQuality(qn = qn, desc = desc)
    }
  }

  private suspend fun fetchAnchorName(roomId: Long): String {
    val root = apiClient.getJson(
      url = BiliApiEndpoints.LiveAnchorInfo,
      params = mapOf("roomid" to roomId.toString()),
    ).rootObject()
    return root.obj("data")?.obj("info")?.string("uname").orEmpty()
  }

  private fun pickHlsAvcTs(stream: JsonArray, roomId: Long, requestedQn: Int): StreamPick? {
    var best: StreamPick? = null
    var bestScore = Int.MAX_VALUE
    // FIX-REGRESSION-20261119：同一房间通常下发多条 CDN url_info；主线路 Source error
    // 时播放页按顺序切到备用线路，不要直接判死。
    val allHlsUrls = buildList {
      stream.forEach { element ->
        val track = element as? JsonObject ?: return@forEach
        if (track.string("protocol_name") != "http_hls") return@forEach
        val formats = track["format"] as? JsonArray ?: return@forEach
        formats.forEach { formatElement ->
          val format = formatElement as? JsonObject ?: return@forEach
          if (format.string("format_name") !in setOf("ts", "fmp4")) return@forEach
          val codecs = format["codec"] as? JsonArray ?: return@forEach
          codecs.forEach { codecElement ->
            val codec = codecElement as? JsonObject ?: return@forEach
            val baseUrl = codec.string("base_url")
            if (baseUrl.isBlank()) return@forEach
            (codec["url_info"] as? JsonArray)?.forEach { infoElement ->
              val info = infoElement as? JsonObject ?: return@forEach
              val host = info.string("host")
              val extra = info.string("extra")
              if (host.isNotBlank()) add(host + baseUrl + extra)
            }
          }
        }
      }
    }.distinct()
    stream.forEach { element ->
      val track = element as? JsonObject ?: return@forEach
      val protocol = track.string("protocol_name")
      val formats = track["format"] as? JsonArray ?: return@forEach
      formats.forEach { formatElement ->
        val format = formatElement as? JsonObject ?: return@forEach
        val formatName = format.string("format_name")
        // FIX-REGRESSION-20261119：部分房间只提供 HLS-fmp4，不再只认 ts。
        if (protocol != "http_hls" || formatName !in setOf("ts", "fmp4")) return@forEach
        val codecs = format["codec"] as? JsonArray ?: return@forEach
        codecs.forEach { codecElement ->
          val codec = codecElement as? JsonObject ?: return@forEach
          val codecName = codec.string("codec_name")
          // 优先 AVC（电视硬解最稳），HEVC 作为兜底；AV1 不主动选择。
          val codecRank = when (codecName) { "avc" -> 0; "hevc" -> 1; else -> return@forEach }
          val servedQn = codec["current_qn"]?.jsonPrimitive?.intOrNull ?: 0
          val urls = (codec["url_info"] as? JsonArray)
            ?.mapNotNull { infoElement ->
              val info = infoElement as? JsonObject ?: return@mapNotNull null
              val host = info.string("host")
              val extra = info.string("extra")
              if (host.isBlank()) null else host + codec.string("base_url") + extra
            }
            .orEmpty()
            .distinct()
          val baseUrl = codec.string("base_url")
          if (urls.isEmpty() || baseUrl.isBlank()) return@forEach
          val acceptQn = (codec["accept_qn"] as? JsonArray)
            ?.mapNotNull { qn -> qn.jsonPrimitive.intOrNull }
            .orEmpty()
          val score = codecRank * 10_000 + kotlin.math.abs(servedQn - requestedQn)
          if (score < bestScore) {
            bestScore = score
            val primaryUrl = urls.first()
            best = StreamPick(
              stream = LiveStreamInfo(
                roomId = roomId,
                requestedQn = requestedQn,
                servedQn = servedQn,
                protocol = protocol,
                format = formatName,
                codec = codecName,
                m3u8Url = primaryUrl,
                host = (codec["url_info"] as? JsonArray)
                  ?.firstOrNull()
                  ?.let { (it as? JsonObject)?.string("host") }
                  .orEmpty(),
                alternateUrls = allHlsUrls.filter { it != primaryUrl },
              ),
              acceptQn = acceptQn,
            )
          }
        }
      }
    }
    return best
  }

  private data class StreamPick(
    val stream: LiveStreamInfo,
    val acceptQn: List<Int>,
  )

  /** FIX-REGRESSION-20261119：HLS 缺失时的 FLV 兜底。 */
  private fun pickFlvAvc(stream: JsonArray, roomId: Long, requestedQn: Int): StreamPick? {
    var best: StreamPick? = null
    stream.forEach { element ->
      val track = element as? JsonObject ?: return@forEach
      val protocol = track.string("protocol_name")
      if (protocol != "http_stream") return@forEach
      val formats = track["format"] as? JsonArray ?: return@forEach
      formats.forEach { formatElement ->
        val format = formatElement as? JsonObject ?: return@forEach
        if (format.string("format_name") != "flv") return@forEach
        val codecs = format["codec"] as? JsonArray ?: return@forEach
        codecs.forEach { codecElement ->
          val codec = codecElement as? JsonObject ?: return@forEach
          if (codec.string("codec_name") != "avc") return@forEach
          val servedQn = codec["current_qn"]?.jsonPrimitive?.intOrNull ?: 0
          val host = (codec["url_info"] as? JsonArray)
            ?.firstOrNull()
            ?.let { (it as? JsonObject)?.string("host") }
            .orEmpty()
          val extra = (codec["url_info"] as? JsonArray)
            ?.firstOrNull()
            ?.let { (it as? JsonObject)?.string("extra") }
            .orEmpty()
          val baseUrl = codec.string("base_url")
          if (host.isBlank() || baseUrl.isBlank()) return@forEach
          val acceptQn = (codec["accept_qn"] as? JsonArray)
            ?.mapNotNull { qn -> qn.jsonPrimitive.intOrNull }
            .orEmpty()
          best = StreamPick(
            stream = LiveStreamInfo(
              roomId = roomId,
              requestedQn = requestedQn,
              servedQn = servedQn,
              protocol = "http_stream",
              format = "flv",
              codec = "avc",
              m3u8Url = host + baseUrl + extra,
              host = host,
            ),
            acceptQn = acceptQn,
          )
        }
      }
    }
    return best
  }

  // ---- vc143：分区格子 / 分区在线主播 / 直播弹幕 token ----

  /** 父分区列表（游戏/娱乐/知识/体育/虚拟…），接口匿名 code=0。 */
  suspend fun loadLiveAreas(): List<LiveArea> {
    val root = apiClient.getJson(
      url = BiliApiEndpoints.LiveAreaList,
      params = mapOf("parent_area_id" to "0", "area_id" to "0"),
    ).rootObject()
    requireCodeOk(root, "live-areas")
    val list = root["data"] as? JsonArray ?: return emptyList()
    return list.mapNotNull { element ->
      val item = element as? JsonObject ?: return@mapNotNull null
      val id = item["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
      val name = item.string("name")
      if (id <= 0 || name.isBlank()) null else LiveArea(id = id, name = name)
    }
  }

  /** 分区内在播房间（Area/getRoomList，按人气排序，匿名可用）。 */
  suspend fun loadAreaRooms(parentAreaId: Int): List<LiveRoomSummary> {
    val root = apiClient.getJson(
      url = BiliApiEndpoints.LiveAreaRoomList,
      params = mapOf(
        "platform" to "web",
        "parent_area_id" to parentAreaId.toString(),
        "area_id" to "0",
        "sort_type" to "online",
        "page" to "1",
        "page_size" to "20",
      ),
    ).rootObject()
    requireCodeOk(root, "live-area-rooms")
    val list = root["data"] as? JsonArray ?: return emptyList()
    return list.mapNotNull { element ->
      val item = element as? JsonObject ?: return@mapNotNull null
      val roomId = item.long("roomid")
      if (roomId <= 0L) return@mapNotNull null
      LiveRoomSummary(
        roomId = roomId,
        title = item.string("title"),
        anchorName = item.string("uname"),
        cover = item.string("cover")
          .ifBlank { item.string("user_cover") }
          .ifBlank { item.string("system_cover") }
          .ifBlank { item.string("face") },
        online = item.long("online"),
        areaName = item.string("parent_name"),
        face = item.string("face"),
      )
    }
  }

  /** 弹幕长连接参数：getDanmuInfo 不签名会 -352，这里统一走 WBI 签名。 */
  suspend fun getDanmuInfo(roomId: Long, anonymous: Boolean = false): LiveDanmuInfo {
    // anonymous=true 用于「拿不到登录 mid 时整条走游客链路」：token 必须与取 token 时的身份一致。
    val sessData = if (anonymous) null else sessionStore.sessData.first()
    val keys = wbiKeyRepository.ensureKeys(sessData)
    val params = mutableMapOf(
      "id" to roomId.toString(),
      "type" to "0",
      "web_location" to "444.8",
    )
    val signed = if (keys != null) {
      wbiSigner.sign(params, keys.imgKey, keys.subKey)
    } else {
      params
    }
    val root = apiClient.getJson(
      url = BiliApiEndpoints.LiveDanmuInfo,
      params = signed,
      sessData = sessData,
    ).rootObject()
    requireCodeOk(root, "live-danmu-info")
    val data = root.obj("data") ?: throw IllegalLiveStateException("danmu_info missing")
    val token = data.string("token")
    val hostEntries = (data["host_list"] as? JsonArray)
      ?.mapNotNull { element -> (element as? JsonObject)?.takeIf { it.string("host").isNotBlank() } }
      .orEmpty()
    val hosts = hostEntries.map { entry -> entry.string("host") }
    // vc144：端口必须跟着 host_list 走（下发 2245），之前固定 443，服务端 101 后立刻 EOF。
    val wssPort = hostEntries.firstOrNull()?.int("wss_port")?.takeIf { port -> port > 0 } ?: DefaultWssPort
    val wsPort = hostEntries.firstOrNull()?.int("ws_port")?.takeIf { port -> port > 0 } ?: DefaultWsPort
    BiliLog.i(LogTag, "danmu_info room=$roomId hosts=${hosts.size} port=$wssPort plain=$wsPort signed=${keys != null}")
    return LiveDanmuInfo(token = token, hosts = hosts, wssPort = wssPort, wsPort = wsPort)
  }

  // ---- F7 S3 直播列表三级降级链 ----

  /** 登录态判定：nav data.isLogin。请求异常时按未登录保守处理（跳过整条关注链路）。 */
  suspend fun fetchNavLogin(): Boolean {
    return runCatching {
      val sessData = sessionStore.sessData.first()
      val biliJct = sessionStore.biliJct.first()
      val root = apiClient.getJson(
        url = BiliApiEndpoints.LiveNav,
        sessData = sessData,
        biliJct = biliJct,
      ).rootObject()
      root.obj("data")?.boolean("isLogin") == true
    }.getOrDefault(false)
  }

  /** L1 关注开播：主端点 following（过滤 live_status==1），空/失败时交叉校验 w_live_users。 */
  suspend fun loadFollowingLive(): List<LiveRoomSummary> {
    val sessData = sessionStore.sessData.first()
    val biliJct = sessionStore.biliJct.first()
    val primary = runCatching {
      withLiveListRetryTimeout { fetchFollowing(sessData, biliJct) }
    }.getOrDefault(emptyList())
    if (primary.isNotEmpty()) {
      return primary
    }
    return withLiveListRetryTimeout { fetchWLiveUsers() }
  }

  /** L3 推荐兜底：主 getMoreRecList（10s 超时 + 1 次重试），空/失败回退 get_user_recommend。 */
  suspend fun loadRecommendLive(): List<LiveRoomSummary> {
    val primary = runCatching {
      withLiveListRetryTimeout { fetchMoreRecList() }
    }.getOrDefault(emptyList())
    if (primary.isNotEmpty()) {
      return primary
    }
    return withLiveListRetryTimeout { fetchUserRecommend() }
  }

  private suspend fun fetchFollowing(
    sessData: String?,
    biliJct: String?,
  ): List<LiveRoomSummary> {
    val root = apiClient.getJson(
      url = BiliApiEndpoints.LiveFollowing,
      params = mapOf("page" to "1", "page_size" to "20"),
      sessData = sessData,
      biliJct = biliJct,
    ).rootObject()
    requireCodeOk(root, "live-following")
    val list = root.obj("data")?.get("list") as? JsonArray ?: return emptyList()
    return list.mapNotNull { element ->
      val item = element as? JsonObject ?: return@mapNotNull null
      if (item.int("live_status") != 1) return@mapNotNull null
      val roomId = item.long("roomid")
      if (roomId <= 0L) return@mapNotNull null
      val face = item.string("face")
      val cover = item.string("room_cover").ifBlank { face }
      val area = item.string("area_name_v2").ifBlank { item.string("area_name") }
      LiveRoomSummary(
        roomId = roomId,
        title = item.string("title"),
        anchorName = item.string("uname"),
        cover = cover,
        online = OnlineUnknown,
        areaName = area,
        face = face,
      )
    }
  }

  private suspend fun fetchWLiveUsers(): List<LiveRoomSummary> {
    val root = apiClient.getJson(
      url = BiliApiEndpoints.LiveWLiveUsers,
      params = mapOf("size" to "20"),
    ).rootObject()
    requireCodeOk(root, "live-w-live-users")
    val items = root.obj("data")?.get("items") as? JsonArray ?: return emptyList()
    return items.mapNotNull { element ->
      val item = element as? JsonObject ?: return@mapNotNull null
      val roomId = extractRoomId(item.string("link")) ?: return@mapNotNull null
      val face = item.string("face")
      val anchorName = item.string("uname")
      LiveRoomSummary(
        roomId = roomId,
        title = item.string("title").ifBlank { anchorName },
        anchorName = anchorName,
        cover = face,
        online = OnlineUnknown,
        areaName = "",
        face = face,
      )
    }
  }

  private suspend fun fetchMoreRecList(): List<LiveRoomSummary> {
    val root = apiClient.getJson(
      url = BiliApiEndpoints.LiveMoreRecList,
      params = mapOf("platform" to "web"),
    ).rootObject()
    requireCodeOk(root, "live-more-rec")
    val list = root.obj("data")?.get("recommend_room_list") as? JsonArray ?: return emptyList()
    return list.mapNotNull { element ->
      val item = element as? JsonObject ?: return@mapNotNull null
      val roomId = item.long("roomid")
      if (roomId <= 0L) return@mapNotNull null
      val cover = item.string("cover")
        .ifBlank { item.string("keyframe") }
        .ifBlank { item.string("face") }
      val area = listOf(item.string("area_v2_name"), item.string("area_v2_parent_name"))
        .filter { it.isNotBlank() }
        .joinToString(" · ")
      LiveRoomSummary(
        roomId = roomId,
        title = item.string("title"),
        anchorName = item.string("uname"),
        cover = cover,
        online = item.long("online"),
        areaName = area,
        face = item.string("face"),
      )
    }
  }

  private suspend fun fetchUserRecommend(): List<LiveRoomSummary> {
    val root = apiClient.getJson(
      url = BiliApiEndpoints.LiveUserRecommend,
      params = mapOf("platform" to "web", "page" to "1", "page_size" to "20"),
    ).rootObject()
    requireCodeOk(root, "live-user-recommend")
    val list = root["data"] as? JsonArray ?: return emptyList()
    return list.mapNotNull { element ->
      val item = element as? JsonObject ?: return@mapNotNull null
      val roomId = item.long("roomid")
      if (roomId <= 0L) return@mapNotNull null
      val cover = item.string("system_cover").ifBlank { item.string("user_cover") }
      LiveRoomSummary(
        roomId = roomId,
        title = item.string("title"),
        anchorName = item.string("uname"),
        cover = cover,
        online = item.long("online"),
        areaName = item.string("areaName"),
        face = item.string("face"),
      )
    }
  }

  private fun requireCodeOk(root: JsonObject, context: String) {
    val code = root.int("code")
    if (code != 0) {
      throw com.kirin.bilitv.core.network.BiliApiCodeException(
        context = context,
        code = code,
        biliMessage = root.string("message"),
      )
    }
  }

  /** 直播列表请求统一封装：10s 超时 + 1 次重试（L1 主/交叉端点与 L3 兜底口径一致，复用同一封装）。 */
  private suspend fun <T> withLiveListRetryTimeout(block: suspend () -> T): T {
    return retryOnce { withTimeout(LiveListRequestTimeoutMs) { block() } }
  }

  private suspend fun <T> retryOnce(block: suspend () -> T): T {
    return try {
      block()
    } catch (error: CancellationException) {
      throw error
    } catch (error: Exception) {
      block()
    }
  }

  private fun extractRoomId(link: String): Long? {
    if (link.isBlank()) return null
    val explicit = Regex("""live\.bilibili\.com/(\d+)""").find(link)?.groupValues?.getOrNull(1)
    val relative = explicit ?: Regex("""/(\d+)""").find(link)?.groupValues?.getOrNull(1)
    return relative?.toLongOrNull()?.takeIf { it > 0L }
  }

  companion object {
    const val LogTag = "LivePlayer"
    const val OnlineUnknown = -1L
    const val LiveListRequestTimeoutMs = 10_000L
  }
}

class IllegalLiveStateException(message: String) : Exception(message)
