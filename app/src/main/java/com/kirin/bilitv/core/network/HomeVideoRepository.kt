package com.kirin.bilitv.core.network

import com.kirin.bilitv.core.auth.WbiKeyRepository
import com.kirin.bilitv.core.auth.WbiSigner
import com.kirin.bilitv.core.model.HomeSection
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.storage.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray

internal class HomeVideoRepository(
  private val apiClient: BiliApiClient,
  private val wbiKeyRepository: WbiKeyRepository,
  private val wbiSigner: WbiSigner,
  private val sessionStore: SessionStore,
) {
  private val keyWarmUpScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  suspend fun getHomeSectionVideos(
    section: HomeSection,
    page: Int = 1,
    idx: Int = 0,
  ): List<VideoSummary> {
    return when (section) {
      HomeSection.Recommend -> getRecommendVideos(idx)
      HomeSection.Popular -> getPopularVideos(page)
      HomeSection.Live -> emptyList()
      HomeSection.Anime -> getMergedRegionVideos(section = section, page = page)
      else -> getRegionVideos(
        tid = section.regionTid ?: return emptyList(),
        page = page,
      )
    }
  }

  /**
   * 动漫页 = 番剧(13) + 动画(1) 合并流。副分区失败不影响主分区（runCatching 兜住），
   * 合并后按 bvid 去重，避免同一稿件在两个分区同时上榜时出现两张一样的卡片。
   */
  private suspend fun getMergedRegionVideos(section: HomeSection, page: Int): List<VideoSummary> {
    val primaryTid = section.regionTid ?: return emptyList()
    val primary = getRegionVideos(tid = primaryTid, page = page)
    val secondaryTid = section.secondaryRegionTid ?: return primary
    val secondary = runCatching {
      getRegionVideos(tid = secondaryTid, page = page)
    }.getOrDefault(emptyList())
    if (secondary.isEmpty()) {
      return primary
    }
    val merged = ArrayList<VideoSummary>(primary.size + secondary.size)
    val seen = HashSet<String>(primary.size + secondary.size)
    (primary + secondary).forEach { video ->
      if (seen.add(video.bvid)) {
        merged.add(video)
      }
    }
    return merged
  }

  suspend fun getRecommendVideos(idx: Int = 0): List<VideoSummary> {
    val sessData = sessionStore.sessData.first()
    // T-24 C1：首屏不再等 /x/web-interface/nav（冷启第一次必空跑一次 RTT）。
    // 有新鲜缓存就用缓存签名；没有就直接发无签名 rcmd（WbiKeyRepository.ensureKeys 已容忍金额外补）
    // 并把这个补 key 的活丢到后台，不阻塞首屏。
    val keys = wbiKeyRepository.cachedFreshKeys()
    if (keys == null) {
      keyWarmUpScope.launch { runCatching { wbiKeyRepository.ensureKeys(sessData) } }
    }

    val params = mutableMapOf(
      "fresh_idx" to idx.toString(),
      // fresh_idx_1h：服务端按「一小时内第几次刷新」做跨批次去重，不传会反复召回同一批。
      "fresh_idx_1h" to idx.toString(),
      "brush" to idx.toString(),
      "homepage_ver" to "1",
      "fresh_type" to "4",
      "ps" to "20",
    )

    val signedParams = if (keys != null) {
      wbiSigner.sign(params, keys.imgKey, keys.subKey)
    } else {
      params
    }

    val root = apiClient.getJson(
      url = BiliApiEndpoints.Recommend,
      params = signedParams,
      sessData = sessData,
    ).rootObject()
    root.requireBiliCodeOk("recommend")

    val item = root.obj("data")?.get("item") as? JsonArray ?: return emptyList()
    return item
      .mapNotNull { it.asObjectOrNull() }
      .filter { it.string("bvid").isNotBlank() }
      .map(VideoSummaryMappers::fromArchive)
  }

  suspend fun getRelatedVideos(bvid: String): List<VideoSummary> {
    if (bvid.isBlank()) return emptyList()

    val sessData = sessionStore.sessData.first()
    val root = apiClient.getJson(
      url = BiliApiEndpoints.ArchiveRelated,
      params = mapOf("bvid" to bvid),
      sessData = sessData,
    ).rootObject()
    root.requireBiliCodeOk("archive related")

    val list = root["data"] as? JsonArray ?: return emptyList()
    return list
      .mapNotNull { it.asObjectOrNull() }
      .filter { it.string("bvid").isNotBlank() }
      .map(VideoSummaryMappers::fromArchive)
  }

  private suspend fun getPopularVideos(page: Int): List<VideoSummary> {
    val root = apiClient.getJson(
      url = BiliApiEndpoints.Popular,
      params = mapOf(
        "pn" to page.toString(),
        "ps" to "20",
      ),
    ).rootObject()
    root.requireBiliCodeOk("popular")

    val list = root.obj("data")?.get("list") as? JsonArray ?: return emptyList()
    return list
      .mapNotNull { it.asObjectOrNull() }
      .filter { it.string("bvid").isNotBlank() }
      .map(VideoSummaryMappers::fromArchive)
  }

  private suspend fun getRegionVideos(tid: Int, page: Int): List<VideoSummary> {
    val root = apiClient.getJson(
      url = BiliApiEndpoints.RegionLatest,
      params = mapOf(
        "rid" to tid.toString(),
        "pn" to page.toString(),
        "ps" to "20",
      ),
    ).rootObject()
    root.requireBiliCodeOk("region")

    val archives = root.obj("data")?.get("archives") as? JsonArray ?: return emptyList()
    return archives
      .mapNotNull { it.asObjectOrNull() }
      .filter { it.string("bvid").isNotBlank() }
      .map(VideoSummaryMappers::fromArchive)
  }
}
