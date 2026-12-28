package com.kirin.bilitv.core.player

import com.kirin.bilitv.core.logging.BiliLog

import com.kirin.bilitv.core.auth.WbiKeyRepository
import com.kirin.bilitv.core.auth.WbiSigner
import com.kirin.bilitv.core.network.BiliApiClient
import com.kirin.bilitv.core.network.BiliApiEndpoints
import com.kirin.bilitv.core.network.BiliNumberParser
import com.kirin.bilitv.core.network.asObjectOrNull
import com.kirin.bilitv.core.network.int
import com.kirin.bilitv.core.network.long
import com.kirin.bilitv.core.network.obj
import com.kirin.bilitv.core.network.requireBiliCodeOk
import com.kirin.bilitv.core.network.rootObject
import com.kirin.bilitv.core.network.string
import com.kirin.bilitv.core.pgc.PgcRepository
import com.kirin.bilitv.core.storage.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

class PlaybackRepository(
  private val apiClient: BiliApiClient,
  private val wbiKeyRepository: WbiKeyRepository,
  private val wbiSigner: WbiSigner,
  private val sessionStore: SessionStore,
  private val codecCapabilityProbe: CodecCapabilityProbe,
  private val progressStore: PlaybackProgressStore,
) {
  private val keyWarmUpScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  // 观看记录上报必须脱离播放器 Composable 的生命周期：原来退出后挂在 UI scope 上，
  // 页面一离开组合协程就被取消，网络请求发不出去，于是云端历史「有时同步有时不同步」。
  private val reportScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  /** 心跳成功日志只在开头几条打，心跳本身是 15s 一次的，打全了会刷满 logcat。 */
  private val heartbeatOkLogBudget = java.util.concurrent.atomic.AtomicInteger(0)
  private val videoshotRepository = VideoshotRepository(
    apiClient = apiClient,
    sessionStore = sessionStore,
  )
  private val danmakuRepository = DanmakuRepository(
    apiClient = apiClient,
    sessionStore = sessionStore,
  )
  private val commentRepository = CommentRepository(
    apiClient = apiClient,
    sessionStore = sessionStore,
  )
  private val airJumpRepository = AirJumpRepository(apiClient)
  private val pgcRepository = PgcRepository(
    apiClient = apiClient,
    wbiKeyRepository = wbiKeyRepository,
    wbiSigner = wbiSigner,
    sessionStore = sessionStore,
  )

  suspend fun getPlaybackInfo(
    request: PlaybackRequest,
    codecPreference: PlaybackCodecPreference,
    qualityPreference: PlaybackQualityPreference,
  ): PlaybackInfo {
    val sessData = sessionStore.sessData.first()
    val biliJct = sessionStore.biliJct.first()
    val codecCapability = codecCapabilityProbe.probe()
    val effectiveCodecPreference = when {
      codecPreference == PlaybackCodecPreference.H264 -> PlaybackCodecPreference.H264
      codecCapability.supports(codecPreference) -> codecPreference
      else -> PlaybackCodecPreference.Auto
    }
    val fnval = buildFnval(
      codecPreference = effectiveCodecPreference,
      codecCapability = codecCapability,
    )
    val requestedQualityId = request.preferredQualityId ?: qualityPreference.requestedQualityId
    BiliLog.i(
      PlaybackLogTag,
      "playurl codec requested=${codecPreference.key} effective=${effectiveCodecPreference.key} fnval=$fnval qn=$requestedQualityId",
    )
    // 2026-12-25：PGC 剧集（影视/番剧）和 UGC 稿件的取流接口不是同一个：
    // PGC 走 /pgc/player/web/playurl（ep_id + cid），响应包在 result 里；
    // 拿 PGC 的 bvid/cid 去调 UGC playurl 会 -404「啥都木有」，就是「动画电影播放失败」的根因。
    val isPgcPlayback = request.pgcEpId > 0L
    val params = mutableMapOf(
      "cid" to request.cid.toString(),
      "qn" to requestedQualityId.toString(),
      "fnval" to fnval.toString(),
      "fourk" to "1",
    )
    if (isPgcPlayback) {
      params["ep_id"] = request.pgcEpId.toString()
      params["fnver"] = "0"
    } else {
      params["bvid"] = request.bvid
    }
    // T-25 起 playurl 也不再为 nav 付串行 RTT：有新鲜缓存就签名，没有就发无签名请求，补 key 丢后台。
    val keys = wbiKeyRepository.cachedFreshKeys()
    if (keys == null) {
      keyWarmUpScope.launch { runCatching { wbiKeyRepository.ensureKeys(sessData) } }
    }
    val signedParams = if (keys != null) {
      wbiSigner.sign(params, keys.imgKey, keys.subKey)
    } else {
      params
    }

    val headers = BiliPlaybackHeaders(sessData = sessData, biliJct = biliJct)
    val root = apiClient.getJsonWithHeaders(
      url = if (isPgcPlayback) BiliApiEndpoints.PgcPlayUrl else BiliApiEndpoints.PlayUrl,
      params = signedParams,
      headers = headers.asMap(),
    ).rootObject()
    root.requireBiliCodeOk(if (isPgcPlayback) "pgc playurl" else "playurl")
    val payload = (if (isPgcPlayback) root.obj("result") else root.obj("data")) ?: JsonObject(emptyMap())
    if (isPgcPlayback) {
      BiliLog.i(
        PlaybackLogTag,
        "pgc playurl ep_id=${request.pgcEpId} cid=${request.cid} is_preview=${payload.int("is_preview")} " +
          "has_dash=${payload.obj("dash") != null} durl_count=${(payload["durl"] as? JsonArray)?.size ?: 0}",
      )
    }
    return parsePlaybackInfo(
      request = request,
      headers = headers,
      data = payload,
      requestedQualityId = requestedQualityId,
      codecPreference = effectiveCodecPreference,
      codecCapability = codecCapability,
    )
  }

  suspend fun resolveCid(bvid: String): Long {
    if (bvid.isBlank()) {
      return 0L
    }
    val root = apiClient.getJson(
      url = BiliApiEndpoints.View,
      params = mapOf("bvid" to bvid),
    ).rootObject()
    root.requireBiliCodeOk("view")
    val data = root.obj("data") ?: return 0L
    return data.long("cid").takeIf { it > 0L }
      ?: ((data["pages"] as? JsonArray)
        ?.firstOrNull()
        ?.asObjectOrNull()
        ?.long("cid") ?: 0L)
  }

  suspend fun getVideoMetadata(request: PlaybackRequest): PlaybackVideoMetadata {
    // 2026-12-27：PGC 不能拿单集 bvid 去调 UGC view 接口当分集列表——
    // 那样要么只有 1 条，要么分集和 ep_id 对不上。改成按季详情构造完整分集/版本列表。
    if (request.pgcEpId > 0L) {
      getPgcVideoMetadata(request)?.let { metadata -> return metadata }
    }
    val root = apiClient.getJson(
      url = BiliApiEndpoints.View,
      params = mapOf("bvid" to request.bvid),
    ).rootObject()
    root.requireBiliCodeOk("view metadata")

    val data = root.obj("data") ?: JsonObject(emptyMap())
    val owner = data.obj("owner")
    val stat = data.obj("stat")
    val pages = (data["pages"] as? JsonArray)
      ?.mapNotNull { element ->
        val page = element.asObjectOrNull() ?: return@mapNotNull null
        PlaybackEpisode(
          cid = page.long("cid"),
          page = page.int("page"),
          title = page.string("part").ifBlank { page.string("page_part") },
          durationSeconds = BiliNumberParser.parseDuration(page["duration"]),
        )
      }
      ?.filter { episode -> episode.cid > 0L }
      .orEmpty()

    return PlaybackVideoMetadata(
      aid = data.long("aid"),
      bvid = data.string("bvid").ifBlank { request.bvid },
      cid = request.cid.takeIf { it > 0L }
        ?: data.long("cid").takeIf { it > 0L }
        ?: pages.firstOrNull()?.cid
        ?: 0L,
      title = data.string("title").ifBlank { request.title },
      ownerName = owner?.string("name").orEmpty(),
      ownerFace = owner?.string("face").orEmpty(),
      ownerMid = owner?.long("mid") ?: 0L,
      viewCount = BiliNumberParser.toInt(stat?.get("view")),
      danmakuCount = BiliNumberParser.toInt(stat?.get("danmaku")),
      pubdate = data.long("pubdate"),
      pages = pages,
    )
  }

  private suspend fun getPgcVideoMetadata(request: PlaybackRequest): PlaybackVideoMetadata? {
    val detail = runCatching {
      pgcRepository.getSeasonDetail(seasonId = request.pgcSeasonId, epId = request.pgcEpId)
    }.onFailure { error ->
      BiliLog.w(PlaybackLogTag, "pgc metadata failed ep_id=${request.pgcEpId} season_id=${request.pgcSeasonId}", error)
    }.getOrNull() ?: return null
    val episodes = detail.episodes
    if (episodes.isEmpty()) return null
    // 历史记录的 pgcEpId 可能其实是 season_id；此时按历史 cid 找对应集/版本，找不到再退第一集。
    val current = episodes.firstOrNull { it.epId == request.pgcEpId }
      ?: episodes.firstOrNull { it.cid == request.cid }
      ?: episodes.first()
    val pages = episodes.mapIndexed { index, episode ->
      PlaybackEpisode(
        cid = episode.cid,
        page = index + 1,
        title = episode.displayTitle.ifBlank { "第 ${index + 1} 集" },
        durationSeconds = episode.durationSeconds,
        pgcEpId = episode.epId,
        bvid = episode.bvid,
      )
    }
    BiliLog.i(
      PlaybackLogTag,
      "pgc metadata season=${detail.seasonId} type=${detail.seasonType} title=${detail.title} " +
        "episodes=${episodes.size} currentEp=${current.epId} currentCid=${current.cid} multiVersion=${detail.hasMultipleVersions}",
    )
    return PlaybackVideoMetadata(
      aid = 0L,
      bvid = current.bvid.ifBlank { request.bvid },
      cid = current.cid,
      title = detail.title.ifBlank { request.title },
      ownerName = "",
      ownerFace = "",
      ownerMid = 0L,
      viewCount = 0,
      danmakuCount = 0,
      pubdate = 0L,
      pages = pages,
      pgcMultiVersion = detail.hasMultipleVersions,
      pgcSeasonId = detail.seasonId,
      pgcSeasonType = detail.seasonType,
    )
  }

  suspend fun getOnlineCount(aid: Long, cid: Long): String? {
    if (aid <= 0L || cid <= 0L) {
      return null
    }
    val sessData = sessionStore.sessData.first()
    val root = apiClient.getJson(
      url = BiliApiEndpoints.PlayerOnlineTotal,
      params = mapOf(
        "aid" to aid.toString(),
        "cid" to cid.toString(),
      ),
      sessData = sessData,
    ).rootObject()
    root.requireBiliCodeOk("player online total")

    val data = root.obj("data") ?: return null
    return data.string("total")
      .ifBlank { data.string("count") }
      .takeIf { count -> count.isNotBlank() }
  }

  suspend fun getVideoshot(bvid: String, cid: Long): VideoshotData? {
    return videoshotRepository.getVideoshot(bvid = bvid, cid = cid)
  }

  suspend fun getVideoshotImageBytes(url: String): ByteArray? {
    return videoshotRepository.getVideoshotImageBytes(url)
  }

  suspend fun getDanmaku(cid: Long): List<DanmakuEntry> {
    return danmakuRepository.getDanmaku(cid)
  }

  suspend fun getComments(aid: Long): List<PlayerComment> {
    return commentRepository.getComments(aid)
  }

  suspend fun getAirJumpSegments(bvid: String): List<AirJumpSegment> {
    return airJumpRepository.getAirJumpSegments(bvid)
  }

  suspend fun getSavedProgress(bvid: String, cid: Long): PlaybackProgress? {
    return progressStore.getProgress(bvid = bvid, cid = cid)
  }

  suspend fun getLatestSavedProgress(bvid: String): PlaybackProgress? {
    return progressStore.getLatestProgress(bvid = bvid)
  }

  suspend fun saveProgress(
    bvid: String,
    cid: Long,
    positionMs: Long,
    durationMs: Long,
  ) {
    progressStore.saveProgress(
      bvid = bvid,
      cid = cid,
      positionMs = positionMs,
      durationMs = durationMs,
    )
  }

  suspend fun reportProgress(
    bvid: String,
    cid: Long,
    progressSeconds: Int,
    aid: Long = 0L,
  ): Boolean {
    if (bvid.isBlank() || cid <= 0L) return false
    val sessData = sessionStore.sessData.first()
    val biliJct = sessionStore.biliJct.first()
    if (sessData.isNullOrBlank() || biliJct.isNullOrBlank()) {
      // 未登录时会静默不上报，历史里自然一条都没有——记一行，便于区分「没上报」和「上报被风控」。
      BiliLog.w(PlaybackLogTag, "heartbeat skipped: not logged in bvid=$bvid cid=$cid")
      return false
    }

    // 用 postFormJson（表单 body + Origin），不能再用 postJson（query 参数 + 空 body + 无 Origin）：
    // 后者会被 B 站写接口风控间歇 -412，正是「有时同步有时不同步」的另一半原因。
    val params = buildMap {
      if (aid > 0L) {
        put("aid", aid.toString())
      }
      put("bvid", bvid)
      put("cid", cid.toString())
      put("played_time", progressSeconds.toString())
      put("real_played_time", progressSeconds.toString())
      put("start_ts", (System.currentTimeMillis() / 1000L).toString())
      put("type", "3")
      put("dt", "2")
      put("raw_type", "2")
      put("csrf", biliJct)
    }

    var lastError: Throwable? = null
    for (attempt in 0 until HeartbeatMaxAttempts) {
      if (attempt > 0) {
        delay(HeartbeatRetryBaseMs * (1L shl (attempt - 1)))
      }
      val result = runCatching {
        val root = apiClient.postFormJson(
          url = BiliApiEndpoints.PlayerHeartbeat,
          params = params,
          sessData = sessData,
          biliJct = biliJct,
        ).rootObject()
        root.requireBiliCodeOk("player heartbeat")
      }
      if (result.isSuccess) {
        if (heartbeatOkLogBudget.getAndIncrement() < 8) {
          BiliLog.i(PlaybackLogTag, "heartbeat report ok bvid=$bvid cid=$cid progress=$progressSeconds")
        }
        return true
      }
      lastError = result.exceptionOrNull()
    }
    BiliLog.w(
      PlaybackLogTag,
      "heartbeat report failed bvid=$bvid cid=$cid progress=$progressSeconds error=${lastError?.message.orEmpty()}",
    )
    return false
  }

  /** 退出播放器后补报：不受播放器页面销毁影响，失败不会被 UI 协程取消吞掉。 */
  fun reportProgressInBackground(
    bvid: String,
    cid: Long,
    progressSeconds: Int,
    aid: Long = 0L,
  ) {
    reportScope.launch {
      reportProgress(bvid = bvid, cid = cid, progressSeconds = progressSeconds, aid = aid)
    }
  }

  /** 同上：本地进度的落盘也必须在退出后完成，不能挂在 UI scope 上。 */
  fun saveProgressInBackground(
    bvid: String,
    cid: Long,
    positionMs: Long,
    durationMs: Long,
  ) {
    reportScope.launch {
      saveProgress(bvid = bvid, cid = cid, positionMs = positionMs, durationMs = durationMs)
    }
  }

  private fun parsePlaybackInfo(
    request: PlaybackRequest,
    headers: BiliPlaybackHeaders,
    data: JsonObject,
    requestedQualityId: Int,
    codecPreference: PlaybackCodecPreference,
    codecCapability: CodecCapability,
  ): PlaybackInfo {
    val dash = data.obj("dash")
    val videoTracks = (dash?.get("video") as? JsonArray)
      ?.mapNotNull { it.asObjectOrNull()?.toPlaybackTrack() }
      .orEmpty()
      .filter { track -> track.baseUrl.isNotBlank() }
    // 2026-12-27 最高档修复：B 站的杜比/无损音轨不在 dash.audio 里，而是单独的
    // dash.dolby.audio（数组，全景声 30250 / 杜比音效 30255）和 dash.flac.audio（对象，Hi-Res 30251）。
    // 旧代码只读 dash.audio，导致这两类最高音质从未进入候选，播放器永远只能选 AAC。
    val baseAudioTracks = (dash?.get("audio") as? JsonArray)
      ?.mapNotNull { it.asObjectOrNull()?.toPlaybackTrack() }
      .orEmpty()
    val dolbyAudioTracks = ((dash?.get("dolby") as? JsonObject)?.get("audio") as? JsonArray)
      ?.mapNotNull { it.asObjectOrNull()?.toPlaybackTrack() }
      .orEmpty()
    val flacAudioTracks = when (val flacAudio = (dash?.get("flac") as? JsonObject)?.get("audio")) {
      is JsonObject -> listOfNotNull(flacAudio.asObjectOrNull()?.toPlaybackTrack())
      is JsonArray -> flacAudio.mapNotNull { it.asObjectOrNull()?.toPlaybackTrack() }
      else -> emptyList()
    }
    val audioTracksById = LinkedHashMap<Int, PlaybackTrack>()
    baseAudioTracks.forEach { track -> audioTracksById[track.id] = track }
    dolbyAudioTracks.forEach { track -> audioTracksById[track.id] = track }
    flacAudioTracks.forEach { track -> audioTracksById[track.id] = track }
    val audioTracks = audioTracksById.values.filter { track -> track.baseUrl.isNotBlank() }
    val rankedAudioTracks = audioTracks.sortedWith(audioTrackComparator(codecCapability))
    // 2026-12-25：PGC 的试看片源（is_preview=1）以及少量非 DASH 片源只回 durl（mp4 直链）。
    // 旧代码只认 dash，遇到这种响应会空轨失败；这里把 durl 作为直链兜底带出去。
    val hasDashTracks = videoTracks.isNotEmpty() && audioTracks.isNotEmpty()
    val isPreview = data.int("is_preview") == 1
    val durlItems = (data["durl"] as? JsonArray)
      ?.mapNotNull { element -> element.asObjectOrNull() }
      .orEmpty()
    val durlUrls = durlItems
      .map { item ->
        item.string("url").ifBlank {
          ((item["backup_url"] as? JsonArray)?.firstOrNull()?.toString()?.trim('"').orEmpty())
        }
      }
      .filter { url -> url.isNotBlank() }
    val durlLengthMs = durlItems.sumOf { item -> item.long("length") }
    val progressiveUrl = if (hasDashTracks) "" else durlUrls.firstOrNull().orEmpty()
    val qualities = parseQualities(data)
    val selectedQuality = qualities.firstOrNull { quality -> quality.id == data.int("quality") }
      ?: qualities.firstOrNull()
      ?: PlaybackQuality(id = data.int("quality"), description = data.int("quality").toString())
    // 直链试看只有当前这一档可播，画质菜单不再列出接口里那些点不到的档位。
    val effectiveQualities = if (progressiveUrl.isNotBlank()) listOf(selectedQuality) else qualities
    val acceptedVideoTracks = videoTracks.filter { track ->
      track.isPlayable(codecPreference = codecPreference, capability = codecCapability)
    }.ifEmpty {
      videoTracks.filter { track -> track.isPlayable(codecPreference = PlaybackCodecPreference.Auto, capability = codecCapability) }
    }.ifEmpty {
      videoTracks
    }
    val selectedQualityTracks = acceptedVideoTracks.filter { track -> track.id == selectedQuality.id }
      .ifEmpty { acceptedVideoTracks }
      .sortedWith(videoTrackComparator(codecPreference))
    BiliLog.i(
      PlaybackLogTag,
      "playurl qn requested=$requestedQualityId returned=${selectedQuality.id} tracks=" +
        selectedQualityTracks.joinToString { track ->
          val fps = if (track.frameRate > 0.0) String.format(java.util.Locale.US, "@%.1ffps", track.frameRate) else ""
          "${track.id}:${track.width}x${track.height}:${track.codecLabel()}:${track.bandwidth}$fps"
        },
    )
    BiliLog.i(
      PlaybackLogTag,
      "playurl audio selected=" +
        (rankedAudioTracks.firstOrNull()?.let { track ->
          "${track.id}:${track.audioLabel}:${track.codecs}:ch${track.audioChannelCount}:${track.bandwidth}"
        } ?: "none") +
        " candidates=" +
        rankedAudioTracks.joinToString { track -> "${track.id}:${track.audioLabel}:${track.codecs}:${track.bandwidth}" } +
        " dolbyType=${(dash?.get("dolby") as? JsonObject)?.int("type") ?: 0}" +
        " flacDisplay=${(dash?.get("flac") as? JsonObject)?.let { flac -> flac["display"]?.toString() } ?: "none"}",
    )
    BiliLog.i(
      PlaybackLogTag,
      "playurl formats accept_quality=" +
        ((data["accept_quality"] as? JsonArray)?.joinToString(",") { element -> element.toString() } ?: "none") +
        " support_formats=" +
        ((data["support_formats"] as? JsonArray)?.joinToString(",") { element ->
          val format = element.asObjectOrNull()
          if (format == null) {
            "?"
          } else {
            "${format.int("quality")}:${format.string("new_description").ifBlank { format.string("display_desc") }}"
          }
        } ?: "none"),
    )
    if (progressiveUrl.isNotBlank()) {
      BiliLog.i(
        PlaybackLogTag,
        "playurl progressive fallback is_preview=$isPreview durl_urls=${durlUrls.size} duration_ms=$durlLengthMs",
      )
    }
    val durationMs = when {
      hasDashTracks -> (dash?.long("duration") ?: 0L) * 1000L
      durlLengthMs > 0L -> durlLengthMs
      else -> data.long("timelength")
    }

    return PlaybackInfo(
      bvid = request.bvid,
      cid = request.cid,
      title = request.title,
      durationMs = durationMs,
      qualities = effectiveQualities,
      selectedQuality = selectedQuality,
      videoTracks = selectedQualityTracks,
      // 最高音质优先（杜比全景声 > 杜比音效 > Hi-Res 无损 > AAC 高码率），first() 即 MPD 实际使用的音轨。
      audioTracks = rankedAudioTracks,
      headers = headers,
      isPreview = isPreview,
      progressiveUrl = progressiveUrl,
    )
  }

  private fun JsonObject.toPlaybackTrack(): PlaybackTrack {
    val rawBaseUrl = string("baseUrl").ifBlank { string("base_url") }
    val rawBackupUrls = ((this["backupUrl"] ?: this["backup_url"]) as? JsonArray)
      ?.mapNotNull { element -> element.toString().trim('"').takeIf(String::isNotBlank) }
      .orEmpty()
    val httpCdnBaseUrl = rawBackupUrls
      .firstOrNull { url -> !url.isMcdnP2pHost() }
      ?.takeIf { rawBaseUrl.isMcdnP2pHost() }
    val baseUrl = httpCdnBaseUrl ?: rawBaseUrl
    if (httpCdnBaseUrl != null) {
      BiliLog.i(PlaybackLogTag, "playurl track fallback id=${int("id")} from=mcdn to=httpCdn")
    }
    val trackId = int("id")
    val codecsValue = string("codecs")
    val mimeValue = string("mimeType").ifBlank { string("mime_type") }
    val (audioSampleRate, audioChannelCount) = audioSpec(trackId, codecsValue, mimeValue)
    return PlaybackTrack(
      id = trackId,
      baseUrl = baseUrl,
      backupUrls = rawBackupUrls.filter { url -> !url.isMcdnP2pHost() },
      bandwidth = int("bandwidth"),
      codecs = codecsValue,
      width = int("width"),
      height = int("height"),
      mimeType = mimeValue,
      segmentBase = PlaybackSegmentBase(
        initializationRange = obj("SegmentBase")?.rangeString("Initialization")
          ?: obj("segment_base")?.rangeString("initialization")
          ?: "0-0",
        indexRange = obj("SegmentBase")?.string("indexRange")
          ?: obj("segment_base")?.string("index_range")
          ?: "0-0",
      ),
      frameRate = string("frameRate").ifBlank { string("frame_rate") }.toDoubleOrNull() ?: 0.0,
      audioSampleRate = audioSampleRate,
      audioChannelCount = audioChannelCount,
    )
  }

  /** B 站音轨 id 的固定规格（API 不返回采样率/声道）；只对已知音频 id 填，未知返回 0 不写 MPD 属性。 */
  private fun audioSpec(id: Int, codecs: String, mimeType: String): Pair<Int, Int> {
    val isAudio = mimeType.startsWith("audio", ignoreCase = true) || id in 30200..30300
    if (!isAudio) return 0 to 0
    return when (id) {
      // 30250 杜比全景声 / 30255 杜比音效：E-AC-3 JOC 5.1ch 48kHz。
      30250, 30255 -> 48000 to 6
      // 30251 Hi-Res 无损：FLAC 24bit / 48kHz / 2ch。
      30251 -> 48000 to 2
      // 30280 / 30232 / 30216：AAC 48kHz 立体声。
      30280, 30232, 30216 -> 48000 to 2
      else -> when {
        codecs.contains("ec-3", ignoreCase = true) || codecs.equals("ac-3", ignoreCase = true) -> 48000 to 6
        codecs.contains("flac", ignoreCase = true) || codecs.contains("mp4a", ignoreCase = true) -> 48000 to 2
        else -> 0 to 0
      }
    }
  }

  private fun audioTrackComparator(capability: CodecCapability): Comparator<PlaybackTrack> {
    return compareByDescending<PlaybackTrack> { track -> audioPriority(track, capability) }
      .thenByDescending { track -> track.bandwidth }
  }

  private fun audioPriority(track: PlaybackTrack, capability: CodecCapability): Int {
    val playable = when {
      track.isDolbyAudio -> if (track.isEac3) capability.supportsEac3 else capability.supportsAc3
      track.isFlac -> capability.supportsFlac
      else -> true
    }
    if (!playable) {
      // 设备不支持杜比/FLAC 时把对应轨排到 AAC 之后，避免选中后解码失败。
      return when {
        track.isDolbyAtmos -> 20
        track.isDolbySurround -> 18
        track.isHiRes -> 16
        else -> 5
      }
    }
    return when {
      track.isDolbyAtmos -> 100
      track.isDolbySurround -> 90
      track.isHiRes -> 80
      track.isDolbyAudio -> 85
      track.isFlac -> 75
      track.id == 30280 -> 70
      track.id == 30232 -> 60
      track.id == 30216 -> 50
      track.isAac -> 40
      else -> 10
    }
  }

  private fun String.isMcdnP2pHost(): Boolean {
    val host = runCatching { java.net.URI(this).host.orEmpty() }.getOrDefault("")
    return host.contains("mcdn.bilivideo") || contains("mcdn.bilivideo")
  }

  private fun JsonObject.rangeString(name: String): String? {
    return string(name).ifBlank {
      obj(name)?.string("range").orEmpty()
    }.takeIf { value -> value.isNotBlank() }
  }

  private fun parseQualities(data: JsonObject): List<PlaybackQuality> {
    val ids = (data["accept_quality"] as? JsonArray)
      ?.mapNotNull { element -> element.toString().toIntOrNull() }
      .orEmpty()
    val descriptions = (data["accept_description"] as? JsonArray)
      ?.map { element -> element.asString() }
      .orEmpty()

    return ids.mapIndexed { index, id ->
      PlaybackQuality(
        id = id,
        description = descriptions.getOrNull(index).orEmpty().ifBlank { id.toString() },
      )
    }
  }

  private fun JsonElement.asString(): String {
    return (this as? JsonPrimitive)?.contentOrNull ?: toString().trim('"')
  }

  private fun PlaybackTrack.isPlayable(
    codecPreference: PlaybackCodecPreference,
    capability: CodecCapability,
  ): Boolean {
    when (codecPreference) {
      PlaybackCodecPreference.H264 -> return isH264
      PlaybackCodecPreference.H265 -> return isH265
      PlaybackCodecPreference.Av1 -> return isAv1
      PlaybackCodecPreference.Auto -> Unit
    }
    return when {
      isAv1 -> capability.supportsAv1
      isH265 -> capability.supportsH265
      isH264 -> capability.supportsH264
      else -> true
    }
  }

  private fun videoTrackComparator(codecPreference: PlaybackCodecPreference): Comparator<PlaybackTrack> {
    return compareByDescending<PlaybackTrack> { track ->
      track.codecPriority(codecPreference)
    }.thenByDescending { track ->
      track.height
    }.thenByDescending { track ->
      // 同一画质/编码有多条时优先高帧率（120fps / 60fps）。
      track.frameRate
    }.thenByDescending { track ->
      track.bandwidth
    }
  }

  private fun PlaybackTrack.codecPriority(codecPreference: PlaybackCodecPreference): Int {
    return when (codecPreference) {
      PlaybackCodecPreference.H264 -> if (isH264) 1 else 0
      PlaybackCodecPreference.H265 -> if (isH265) 1 else 0
      PlaybackCodecPreference.Av1 -> if (isAv1) 1 else 0
      // Auto：H.265 优先（本机 2GB/32 位/弱 GPU，AV1 常落软解），AV1 退居次选，H.264 兜底。
      PlaybackCodecPreference.Auto -> when {
        isH265 -> 3
        isAv1 -> 2
        isH264 -> 1
        else -> 0
      }
    }
  }

  private fun PlaybackTrack.codecLabel(): String {
    return when {
      isAv1 -> "AV1"
      isH265 -> "H.265"
      isH264 -> "H.264"
      else -> codecs
    }
  }

  private fun buildFnval(codecPreference: PlaybackCodecPreference, codecCapability: CodecCapability): Int {
    // 2026-12-27 修正：B 站 fnval 位定义（旧代码把 64 当 H.265、1024 当 AV1，全错）：
    // 16=DASH，64=HDR，128=4K，256=杜比音频，512=杜比视界，1024=8K，2048=AV1。
    // 电视是 4K 屏：固定请求 DASH+HDR+4K+杜比音频（+设备支持的杜比视界/AV1），排除 8K。
    // 配合 qn=127（Highest）时，接口会返回当前视频可用的最高档：126 杜比视界 > 125 HDR > 120 4K > 116 60帧。
    var fnval = FnvalDash or FnvalHdr or Fnval4K or FnvalDolbyAudio
    // 2026-12-27 二次修正：电视默认编码偏好是 H.265（不是 Auto），旧条件只在 Auto 时加 512，
    // 实机日志 fnval=464 导致杜比视界片源被卡在 120（4K），拿不到 126（杜比视界）。
    // 杜比视界 Profile 8 本身就是 HEVC，所以 Auto / H.265 都应带 512；仅手动选 H.264 时不带。
    val allowsDolbyVisionCodec =
      codecPreference == PlaybackCodecPreference.Auto || codecPreference == PlaybackCodecPreference.H265
    if (allowsDolbyVisionCodec && codecCapability.supportsDolbyVision) {
      fnval = fnval or FnvalDolbyVision
    }
    if ((codecPreference == PlaybackCodecPreference.Auto || codecPreference == PlaybackCodecPreference.Av1) &&
      codecCapability.supportsAv1
    ) {
      fnval = fnval or FnvalAv1
    }
    return fnval
  }

  private companion object {
    const val FnvalDash = 16
    const val FnvalHdr = 64
    const val Fnval4K = 128
    const val FnvalDolbyAudio = 256
    const val FnvalDolbyVision = 512
    const val FnvalAv1 = 2048
    const val HeartbeatMaxAttempts = 3
    const val HeartbeatRetryBaseMs = 300L
    const val PlaybackLogTag = "BiliTVNative:Playback"
  }
}
