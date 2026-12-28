package com.kirin.bilitv.core.network

import com.kirin.bilitv.core.auth.WbiKeyRepository
import com.kirin.bilitv.core.auth.WbiSigner
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.storage.SessionStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

internal class SearchVideoRepository(
  private val apiClient: BiliApiClient,
  private val wbiKeyRepository: WbiKeyRepository,
  private val wbiSigner: WbiSigner,
  private val sessionStore: SessionStore,
) {
  suspend fun searchVideos(
    keyword: String,
    page: Int,
    order: String,
  ): List<VideoSummary> {
    if (keyword.isBlank()) return emptyList()

    val sessData = sessionStore.sessData.first()
    val keys = wbiKeyRepository.ensureKeys(sessData)
    val params = mutableMapOf(
      "keyword" to keyword,
      "search_type" to "video",
      "page" to page.toString(),
      "pagesize" to "20",
      "order" to order,
    )

    val signedParams = if (keys != null) {
      wbiSigner.sign(params, keys.imgKey, keys.subKey)
    } else {
      params
    }

    val result = runCatching {
      val signedRoot = apiClient.getJson(
        url = BiliApiEndpoints.Search,
        params = signedParams,
        sessData = sessData,
      ).rootObject()
      signedRoot.requireBiliCodeOk("search")
      signedRoot.searchResultOrNull()
    }.getOrNull()
      ?: runCatching {
        val unsignedRoot = apiClient.getJson(
          url = BiliApiEndpoints.Search,
          params = params,
        ).rootObject()
        unsignedRoot.requireBiliCodeOk("search fallback")
        unsignedRoot.searchResultOrNull()
      }.getOrNull()
      ?: return emptyList()

    return result
      .mapNotNull { it.asObjectOrNull() }
      .filter { it.string("bvid").isNotBlank() }
      .map(VideoSummaryMappers::fromSearch)
      .let { videos ->
        // 2026-11-28：电影/番剧属于 PGC 媒体库，`search_type=video` 永远搜不到，
        // 之前表现为「搜电影名字没结果」。首页追加 PGC 媒体搜索并排在最前面。
        val pgc = if (page == 1) {
          runCatching { searchPgc(keyword, order) }.getOrElse { emptyList() }
        } else {
          emptyList()
        }
        pgc.take(PgcMaxResults) + videos
      }
  }

  /**
   * PGC 媒体搜索：`media_ft` 覆盖电影/电视剧/纪录片/综艺，`media_bangumi` 覆盖番剧/国创。
   * 返回条目没有 bvid，用 season_id 作为引用，点开时由 PgcRepository 解析正片。
   */
  private suspend fun searchPgc(keyword: String, order: String): List<VideoSummary> {
    val sessData = sessionStore.sessData.first()
    val keys = runCatching { wbiKeyRepository.ensureKeys(sessData) }.getOrNull()
    val collected = mutableListOf<VideoSummary>()

    for (searchType in listOf("media_ft", "media_bangumi")) {
      val params = mutableMapOf(
        "keyword" to keyword,
        "search_type" to searchType,
        "page" to "1",
        "pagesize" to PgcPageSize.toString(),
        "order" to order,
      )
      val signedParams = if (keys != null) {
        wbiSigner.sign(params, keys.imgKey, keys.subKey)
      } else {
        params
      }
      val root = runCatching {
        apiClient.getJson(
          url = BiliApiEndpoints.Search,
          params = signedParams,
          sessData = sessData,
        ).rootObject()
      }.getOrNull() ?: continue
      if (root.int("code") != 0) continue

      val rows = root.obj("data")?.get("result") as? JsonArray ?: continue
      collected += rows
        .mapNotNull { it.asObjectOrNull() }
        .mapNotNull { item ->
          val seasonId = item.long("season_id")
          if (seasonId <= 0L) return@mapNotNull null
          val title = item.string("title").replace(HtmlTagRegex, "").trim()
          if (title.isBlank()) return@mapNotNull null
          VideoSummary(
            bvid = "",
            title = title,
            pic = normalizePic(item.string("cover")),
            ownerName = item.string("index_show").ifBlank { item.string("styles") },
            ownerFace = "",
            ownerMid = 0L,
            view = BiliNumberParser.toInt(item["play"]),
            danmaku = BiliNumberParser.toInt(item["danmaku"]),
            duration = 0,
            pubdate = item.long("pubtime"),
            badge = item.string("badge").ifBlank { if (searchType == "media_ft") "影视" else "番剧" },
            singleBackExit = true,
            pgcSeasonId = seasonId,
          )
        }
    }

    return collected.distinctBy { video -> video.pgcSeasonId }
  }

  private fun normalizePic(url: String): String {
    return when {
      url.startsWith("//") -> "https:$url"
      url.startsWith("http://") -> "https://${url.removePrefix("http://")}"
      else -> url
    }
  }

  suspend fun getSearchSuggestions(keyword: String): List<String> {
    if (keyword.isBlank()) return emptyList()

    val root = apiClient.getJson(
      url = BiliApiEndpoints.SearchSuggest,
      params = mapOf(
        "term" to keyword,
        "main_ver" to "v1",
        "highlight" to "",
      ),
    ).rootObject()
    root.requireBiliCodeOk("search suggestions")

    val tags = root.obj("result")?.get("tag") as? JsonArray ?: return emptyList()
    return tags
      .mapNotNull { it.asObjectOrNull()?.string("value") }
      .filter { it.isNotBlank() }
  }

  /**
   * B 站网页端「搜索发现 / 热门搜索」真实词条，替代硬编码的假热搜。
   * 过滤掉过长的句子与明显时政类词条，只留适合电视遥控器点选的短词。
   */
  suspend fun getHotSearchKeywords(limit: Int = 12): List<String> {
    val root = apiClient.getJson(
      url = BiliApiEndpoints.SearchSquare,
      params = mapOf("limit" to limit.coerceIn(6, 20).toString()),
    ).rootObject()
    root.requireBiliCodeOk("search square")
    val list = root.obj("data")?.obj("trending")?.get("list") as? JsonArray ?: return emptyList()
    val blocked = listOf("政治", "政府", "总统", "选举", "战争", "入侵", "军事", "外交部", "主席", "总理", "台湾", "香港", "西藏", "新疆")
    return list
      .mapNotNull { item ->
        val obj = item.asObjectOrNull() ?: return@mapNotNull null
        obj.string("show_name").takeIf { it.isNotBlank() } ?: obj.string("keyword")
      }
      .map { it.trim() }
      .filter { it.length in 2..18 }
      .filter { keyword -> blocked.none { keyword.contains(it) } }
      .filter { keyword -> keyword.none { it in "⏎\n\r\t" } }
      .distinct()
      .take(limit)
  }

  private fun JsonObject.searchResultOrNull(): JsonArray? {
    return obj("data")?.get("result") as? JsonArray
  }

  private companion object {
    const val PgcPageSize = 6
    const val PgcMaxResults = 8
    val HtmlTagRegex = Regex("<[^>]*>")
  }

}
