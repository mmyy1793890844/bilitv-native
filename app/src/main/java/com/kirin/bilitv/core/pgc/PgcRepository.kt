package com.kirin.bilitv.core.pgc

import com.kirin.bilitv.core.auth.WbiKeyRepository
import com.kirin.bilitv.core.auth.WbiSigner
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.network.BiliApiClient
import com.kirin.bilitv.core.network.BiliApiEndpoints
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
    if (seasonId <= 0L) return null

    val root = apiClient.getJson(
      url = BiliApiEndpoints.PgcSeasonDetail,
      params = mapOf("season_id" to seasonId.toString()),
    ).rootObject()

    val code = root.int("code")
    if (code != 0) {
      throw PgcApiException("season detail(season_id=$seasonId)", code, root.string("message"))
    }

    val episodes = root.obj("result")?.get("episodes") as? JsonArray ?: return null
    return episodes
      .mapNotNull { element -> element.asObjectOrNull()?.toEpisode() }
      .firstOrNull { episode -> episode.bvid.isNotBlank() && episode.cid > 0L }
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
    const val PageSize = 20
    val ShortPlayAidRegex = Regex("/av(\\d+)")
  }
}

internal class PgcApiException(
  val context: String,
  val code: Int,
  val biliMessage: String,
) : Exception("PGC $context failed with code $code: $biliMessage")
