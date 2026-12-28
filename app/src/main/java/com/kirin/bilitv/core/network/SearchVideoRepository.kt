package com.kirin.bilitv.core.network

import com.kirin.bilitv.core.auth.WbiKeyRepository
import com.kirin.bilitv.core.auth.WbiSigner
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.storage.SessionStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

data class SearchVideoPage(
  val videos: List<VideoSummary>,
  val hasMore: Boolean,
)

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
  ): SearchVideoPage {
    if (keyword.isBlank()) return SearchVideoPage(emptyList(), hasMore = false)

    val sessData = sessionStore.sessData.first()
    val keys = runCatching { wbiKeyRepository.ensureKeys(sessData) }.getOrNull()
    val params = mutableMapOf(
      "keyword" to keyword,
      "search_type" to "video",
      "page" to page.toString(),
      "pagesize" to SearchPageSize.toString(),
      "order" to order,
    )

    val signedParams = if (keys != null) {
      wbiSigner.sign(params, keys.imgKey, keys.subKey)
    } else {
      params
    }

    val resultPage = runCatching {
      val signedRoot = apiClient.getJson(
        url = BiliApiEndpoints.Search,
        params = signedParams,
        sessData = sessData,
      ).rootObject()
      signedRoot.requireBiliCodeOk("search")
      signedRoot.searchPageOrNull(page)
    }.getOrNull()
      ?: runCatching {
        val unsignedRoot = apiClient.getJson(
          url = BiliApiEndpoints.Search,
          params = params,
        ).rootObject()
        unsignedRoot.requireBiliCodeOk("search fallback")
        unsignedRoot.searchPageOrNull(page)
      }.getOrNull()
      ?: return SearchVideoPage(emptyList(), hasMore = false)

    return resultPage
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

  private fun JsonObject.searchPageOrNull(page: Int): SearchVideoPage? {
    val data = obj("data") ?: return null
    val rows = data["result"] as? JsonArray ?: return null
    val rawItems = rows.mapNotNull { it.asObjectOrNull() }
    val videos = rawItems
      .filter { it.string("bvid").isNotBlank() }
      .map(VideoSummaryMappers::fromSearch)

    // 1.3.33 根因修复：`search_type=video` 的原始结果会混入 type=ketang 等没有 bvid 的课程卡片。
    // 之前拿过滤后的 videos.size(18) < pagesize(20) 判断"已到底"，导致搜 AI 第一页就显示
    // "已显示全部 18 条"；现按接口分页元数据 numPages / next 判断是否还有下一页。
    // PGC 影视结果由 SearchViewModel.loadPgcResults 单独拉取，不再混入 UGC 计数。
    val numPages = data.int("numPages")
    val nextPage = data.int("next")
    val hasMore = when {
      numPages > 0 -> page < numPages
      nextPage > 0 -> nextPage > page
      else -> rawItems.size >= SearchPageSize
    }
    return SearchVideoPage(
      videos = videos,
      hasMore = hasMore && rawItems.isNotEmpty(),
    )
  }

  private companion object {
    const val SearchPageSize = 20
  }

}
