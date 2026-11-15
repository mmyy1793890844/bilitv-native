package com.kirin.bilitv.core.live

import android.util.Log
import com.kirin.bilitv.core.network.BiliApiClient
import com.kirin.bilitv.core.network.BiliApiEndpoints
import com.kirin.bilitv.core.network.int
import com.kirin.bilitv.core.network.long
import com.kirin.bilitv.core.network.obj
import com.kirin.bilitv.core.network.rootObject
import com.kirin.bilitv.core.network.string
import com.kirin.bilitv.core.player.BiliPlaybackHeaders
import com.kirin.bilitv.core.storage.SessionStore
import kotlinx.coroutines.flow.first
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
    Log.i(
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
    val root = apiClient.getJson(
      url = BiliApiEndpoints.LiveRoomPlayInfo,
      params = mapOf(
        "room_id" to roomId.toString(),
        "protocol" to "0,1",
        "format" to "0,1,2",
        "codec" to "0,1",
        "qn" to requestedQn.toString(),
        "platform" to "web",
        "ptype" to "8",
      ),
      sessData = sessData,
      biliJct = biliJct,
    ).rootObject()
    val code = root.int("code")
    Log.i(LogTag, "playinfo room=$roomId qn_req=$requestedQn code=$code cookie=${sessData != null}")
    val data = root.obj("data")
    val liveStatus = data?.int("live_status") ?: 0
    val stream = data?.obj("playurl_info")?.obj("playurl")?.get("stream") as? JsonArray
      ?: throw IllegalLiveStateException("playurl_info missing (code=$code live_status=$liveStatus)")

    val candidate = pickHlsAvcTs(stream, roomId = roomId, requestedQn = requestedQn)
      ?: throw IllegalLiveStateException("no http_hls/ts/avc track (live_status=$liveStatus)")

    Log.i(
      LogTag,
      "stream_chosen protocol=${candidate.protocol} format=${candidate.format} codec=${candidate.codec} " +
        "cur_qn=${candidate.servedQn} host=${candidate.host}",
    )
    return candidate
  }

  private suspend fun fetchAnchorName(roomId: Long): String {
    val root = apiClient.getJson(
      url = BiliApiEndpoints.LiveAnchorInfo,
      params = mapOf("roomid" to roomId.toString()),
    ).rootObject()
    return root.obj("data")?.obj("info")?.string("uname").orEmpty()
  }

  private fun pickHlsAvcTs(stream: JsonArray, roomId: Long, requestedQn: Int): LiveStreamInfo? {
    var best: LiveStreamInfo? = null
    stream.forEach { element ->
      val track = element as? JsonObject ?: return@forEach
      val protocol = track.string("protocol_name")
      val formats = track["format"] as? JsonArray ?: return@forEach
      formats.forEach { formatElement ->
        val format = formatElement as? JsonObject ?: return@forEach
        val formatName = format.string("format_name")
        val codecs = format["codec"] as? JsonArray ?: return@forEach
        codecs.forEach { codecElement ->
          val codec = codecElement as? JsonObject ?: return@forEach
          val codecName = codec.string("codec_name")
          if (protocol != "http_hls" || formatName != "ts" || codecName != "avc") return@forEach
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
          best = LiveStreamInfo(
            roomId = roomId,
            requestedQn = requestedQn,
            servedQn = servedQn,
            protocol = protocol,
            format = formatName,
            codec = codecName,
            m3u8Url = host + baseUrl + extra,
            host = host,
          )
        }
      }
    }
    return best
  }

  companion object {
    const val LogTag = "LivePlayer"
  }
}

class IllegalLiveStateException(message: String) : Exception(message)
