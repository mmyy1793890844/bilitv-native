package com.kirin.bilitv.core.pgc

import com.kirin.bilitv.core.logging.BiliLog

import com.kirin.bilitv.core.auth.WbiKeyRepository
import com.kirin.bilitv.core.auth.WbiSigner
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.network.BiliApiClient
import com.kirin.bilitv.core.network.BiliApiEndpoints
import com.kirin.bilitv.core.network.BiliNumberParser
import com.kirin.bilitv.core.network.VideoSummaryMappers
import com.kirin.bilitv.core.network.asObjectOrNull
import com.kirin.bilitv.core.network.int
import com.kirin.bilitv.core.network.long
import com.kirin.bilitv.core.network.obj
import com.kirin.bilitv.core.network.rootObject
import com.kirin.bilitv.core.network.string
import com.kirin.bilitv.core.storage.SessionStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * 动漫/影视模块的数据层。
 *
 * 索引：GET /pgc/season/index/result?season_type=X&page=1&pagesize=20&order=3&st=1&sort=0&type=1&area=-1&year=-1&language=-1&tab=0
 *   - 匿名 code=0；返回 data.list[]，含 title/cover/season_id/link/first_ep.ep_id/index_show/badge/score/order。
 * 详情：GET /pgc/view/web/season?season_id=XXX（也支持 ep_id=）
 *   - 返回 result.episodes[]，每项含 bvid/cid/ep_id/title。
 * 短剧（season_type=8）：索引里的 season_id 在 /pgc/view/web/season 上返回 code=-404（实测），
 *   link 指向普通稿件 av 号，改走 /x/web-interface/view 拿 bvid + cid。
 */
internal class PgcRepository(
  private val apiClient: BiliApiClient,
  private val wbiKeyRepository: WbiKeyRepository,
  private val wbiSigner: WbiSigner,
  private val sessionStore: SessionStore,
) {
  suspend fun getIndex(seasonType: Int, page: Int = 1): List<PgcSeasonCard> {
    if (seasonType <= 0) return emptyList()

    val root = apiClient.getJson(
      url = BiliApiEndpoints.PgcSeasonIndex,
      params = mapOf(
        "season_type" to seasonType.toString(),
        "page" to page.toString(),
        "pagesize" to PageSize.toString(),
        "order" to "3",
        "st" to "1",
        "sort" to "0",
        "type" to "1",
        "area" to "-1",
        "year" to "-1",
        "language" to "-1",
        "tab" to "0",
      ),
    ).rootObject()

    val code = root.int("code")
    if (code != 0) {
      throw PgcApiException("season index(type=$seasonType)", code, root.string("message"))
    }

    val list = root.obj("data")?.get("list") as? JsonArray ?: return emptyList()
    return list.mapNotNull { element -> element.asObjectOrNull()?.toSeasonCard(seasonType) }
  }

  /** 取季详情里的第 1 集（bvid + cid）。打不开或没有正片时返回 null。 */
  suspend fun getFirstEpisode(seasonId: Long): PgcEpisode? {
    return getSeasonDetail(seasonId = seasonId)?.episodes?.firstOrNull()
  }

  /**
   * 2026-12-27：取完整季详情（episodes[] + 季类型 + 季标题）。
   * 同一季下的 episodes 对电影是「原版 / 中文 / 粤配版」等版本，对番剧是各集。
   * 历史记录的 oid 可能是 season_id 也可能是 ep_id：先按 season_id 查，失败再按 ep_id 反查所属季。
   */
  suspend fun getSeasonDetail(seasonId: Long = 0L, epId: Long = 0L): PgcSeasonDetail? {
    if (seasonId > 0L) {
      runCatching {
        fetchSeasonDetail(mapOf("season_id" to seasonId.toString()))
      }.onFailure { error ->
        BiliLog.w(LogTag, "season detail by season_id=$seasonId failed", error)
      }.getOrNull()?.let { return it }
    }
    if (epId > 0L) {
      runCatching {
        fetchSeasonDetail(mapOf("ep_id" to epId.toString()))
      }.onFailure { error ->
        BiliLog.w(LogTag, "season detail by ep_id=$epId failed", error)
      }.getOrNull()?.let { return it }
    }
    return null
  }

  private suspend fun fetchSeasonDetail(params: Map<String, String>): PgcSeasonDetail? {
    val root = apiClient.getJson(
      url = BiliApiEndpoints.PgcSeasonDetail,
      params = params,
    ).rootObject()

    val code = root.int("code")
    if (code != 0) {
      throw PgcApiException("season detail($params)", code, root.string("message"))
    }
    val result = root.obj("result") ?: return null
    val episodes = (result["episodes"] as? JsonArray)
      .orEmpty()
      .mapNotNull { element -> element.asObjectOrNull()?.toEpisode() }
      .filter { episode -> episode.bvid.isNotBlank() && episode.cid > 0L && episode.epId > 0L }
    if (episodes.isEmpty()) return null
    return PgcSeasonDetail(
      seasonId = result.long("season_id").takeIf { it > 0L } ?: params["season_id"]?.toLongOrNull() ?: 0L,
      seasonType = result.int("type").takeIf { it > 0 } ?: result.int("season_type"),
      title = result.string("title").ifBlank { result.string("season_title") },
      episodes = episodes,
    )
  }

  /**
   * 2026-11-28：把 PGC 引用（季 id 或集 id）解析成可播放的一集。
   *
   * 观看历史里 `history.oid` 对影视条目可能是 season_id，也可能是 ep_id，
   * 两种情况都要能吃下；能按 ep_id 匹配就精确匹配，否则退回第一集。
   */
  suspend fun resolveEpisode(seasonId: Long, epId: Long): PgcEpisode? {
    val detail = getSeasonDetail(seasonId = seasonId, epId = epId) ?: return null
    return detail.episodes.firstOrNull { episode -> episode.epId == epId } ?: detail.episodes.firstOrNull()
  }

  /**
   * 2026-12-27：观看历史里电影条目可能只剩普通稿件 bvid/cid，没有 season_id/ep_id。
   * 普通 view 接口的 redirect_url 会指向 `/bangumi/play/epXXXX`，从里面解出 ep_id 再反查完整季详情，
   * 这样《头脑特工队》这类多版本电影从历史进入也能弹出原版/中文选择，而不是拿 bvid 去 UGC 取流报 -404。
   */
  suspend fun resolveSeasonByBvid(bvid: String): PgcSeasonDetail? {
    if (bvid.isBlank()) return null
    val root = apiClient.getJson(
      url = BiliApiEndpoints.View,
      params = mapOf("bvid" to bvid),
    ).rootObject()
    val code = root.int("code")
    if (code != 0) {
      throw PgcApiException("view by bvid($bvid)", code, root.string("message"))
    }
    val redirectUrl = root.obj("data")?.string("redirect_url").orEmpty()
    val epId = parsePgcEpIdFromRedirectUrl(redirectUrl) ?: return null
    BiliLog.i(LogTag, "resolve pgc by bvid=$bvid redirect=$redirectUrl ep_id=$epId")
    return getSeasonDetail(epId = epId)
  }

  /** 短剧：link 形如 https://www.bilibili.com/video/av113519827622999，转普通稿件拿 bvid/cid。 */
  suspend fun getShortPlayVideo(link: String): VideoSummary? {
    val aid = ShortPlayAidRegex.find(link)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: return null

    val root = apiClient.getJson(
      url = BiliApiEndpoints.View,
      params = mapOf("aid" to aid.toString()),
    ).rootObject()

    val code = root.int("code")
    if (code != 0) {
      throw PgcApiException("short play view(aid=$aid)", code, root.string("message"))
    }

    val data = root.obj("data") ?: return null
    if (data.string("bvid").isBlank()) return null
    val archive = VideoSummaryMappers.fromArchive(data)
    return archive.copy(cid = data.long("cid"))
  }

  /**
   * 漫剧行：走 B 站 PGC 媒体搜索（`search_type=media_bangumi`），拿到的是番剧/国创那种 season 条目，
   * 例如「元尊 动态漫」「斗破苍穹 动态漫」，不是 UGC 视频搜索里混进来的真人竖屏短剧。
   * 标题里带 `<em class="keyword">` 高亮标签，需要剥掉再展示。
   */
  suspend fun searchBangumi(keyword: String): PgcSearchResult {
    if (keyword.isBlank()) {
      return PgcSearchResult(code = -1, message = "blank keyword", keyword = keyword, seasons = emptyList())
    }

    val sessData = sessionStore.sessData.first()
    val keys = runCatching { wbiKeyRepository.ensureKeys(sessData) }.getOrNull()
    val params = mutableMapOf(
      "keyword" to keyword,
      "search_type" to "media_bangumi",
      "page" to "1",
      "page_size" to PageSize.toString(),
      "order" to "pubdate",
    )
    val signedParams = if (keys != null) {
      wbiSigner.sign(params, keys.imgKey, keys.subKey)
    } else {
      params
    }

    val root = apiClient.getJson(
      url = BiliApiEndpoints.Search,
      params = signedParams,
      sessData = sessData,
    ).rootObject()

    val code = root.int("code")
    val message = root.string("message")
    val seasons = (root.obj("data")?.get("result") as? JsonArray)
      .orEmpty()
      .mapNotNull { it.asObjectOrNull() }
      .mapNotNull { item ->
        val seasonId = item.long("season_id")
        if (seasonId <= 0L) return@mapNotNull null
        val title = item.string("title").stripHtmlTags()
        if (title.isBlank()) return@mapNotNull null
        PgcSeasonCard(
          seasonId = seasonId,
          epId = 0L,
          // 这些条目本质是番剧/国创区的「动态漫」季，按番剧处理即可走 season 详情 → episodes。
          seasonType = 1,
          title = title,
          cover = normalizeCover(item.string("cover")),
          indexShow = item.string("index_show"),
          badge = item.string("badge"),
          score = item.string("score"),
          order = item.string("styles"),
          link = "https://www.bilibili.com/bangumi/play/ss$seasonId",
        )
      }

    return PgcSearchResult(code = code, message = message, keyword = keyword, seasons = seasons)
  }

  private fun String.stripHtmlTags(): String = replace(Regex("<[^>]*>"), "").trim()

  private fun JsonObject.toSeasonCard(seasonType: Int): PgcSeasonCard? {
    val seasonId = long("season_id")
    if (seasonId <= 0L) return null
    val title = string("title").ifBlank { string("subTitle") }
    if (title.isBlank()) return null
    return PgcSeasonCard(
      seasonId = seasonId,
      epId = obj("first_ep")?.long("ep_id") ?: 0L,
      seasonType = int("season_type").takeIf { it > 0 } ?: seasonType,
      title = title,
      cover = normalizeCover(string("cover")),
      indexShow = string("index_show"),
      badge = string("badge"),
      score = string("score"),
      order = string("order"),
      link = string("link"),
    )
  }

  private fun JsonObject.toEpisode(): PgcEpisode? {
    val bvid = string("bvid")
    if (bvid.isBlank()) return null
    return PgcEpisode(
      epId = long("ep_id"),
      bvid = bvid,
      cid = long("cid"),
      title = string("title").ifBlank { string("long_title") },
      longTitle = string("long_title"),
      durationSeconds = BiliNumberParser.parseDuration(this["duration"]),
    )
  }

  private fun normalizeCover(url: String): String {
    return when {
      url.startsWith("//") -> "https:$url"
      url.startsWith("http://") -> "https://${url.removePrefix("http://")}"
      else -> url
    }
  }

  private companion object {
    const val LogTag = "BiliTV"
    const val PageSize = 20
    val ShortPlayAidRegex = Regex("/av(\\d+)")
  }
}

private val PgcEpIdInRedirectUrlRegex = Regex("/ep(\\d+)")

internal fun parsePgcEpIdFromRedirectUrl(redirectUrl: String): Long? {
  return PgcEpIdInRedirectUrlRegex.find(redirectUrl)
    ?.groupValues
    ?.getOrNull(1)
    ?.toLongOrNull()
    ?.takeIf { it > 0L }
}

internal class PgcApiException(
  val context: String,
  val code: Int,
  val biliMessage: String,
) : Exception("PGC $context failed with code $code: $biliMessage")
