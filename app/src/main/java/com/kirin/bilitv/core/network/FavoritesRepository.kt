package com.kirin.bilitv.core.network

import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.storage.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** 收藏列表一页（`x/v3/fav/resource/list`）。 */
class FavoriteFeedPage(
  val videos: List<VideoSummary>,
  val hasMore: Boolean,
)

/**
 * vc149 收藏板块数据源。
 *
 * 复用「默认收藏夹」语义（attr bit0 = 1），与播放页三连收藏落在同一个夹里，
 * 这样「播放页点收藏 → 收藏板块立刻能看到」是同一条数据链路。
 * 未登录直接返回空页，由 UI 按「未登录」提示（不抛异常，避免首屏报错）。
 */
internal class FavoritesRepository(
  private val apiClient: BiliApiClient,
  private val sessionStore: SessionStore,
) {
  private var defaultFolderId = 0L
  private var defaultFolderMid = 0L

  suspend fun getFavoritePage(page: Int, pageSize: Int = FavoritePageSize): FavoriteFeedPage =
    withContext(Dispatchers.IO) {
      val session = sessionStore.session.first()
      if (!session.isLoggedIn) return@withContext FavoriteFeedPage(emptyList(), hasMore = false)
      val folderId = ensureDefaultFolder(session.mid ?: 0L, session.sessData, session.biliJct)
      if (folderId <= 0L) return@withContext FavoriteFeedPage(emptyList(), hasMore = false)
      val root = apiClient.getJson(
        url = BiliApiEndpoints.FavResourceList,
        params = mapOf(
          "media_id" to folderId.toString(),
          "pn" to page.toString(),
          "ps" to pageSize.toString(),
          "keyword" to "",
          "order" to "mtime",
          "type" to "0",
          "tid" to "0",
          "platform" to "web",
        ),
        sessData = session.sessData,
        biliJct = session.biliJct,
      ).rootObject()
      val code = root.int("code")
      if (code != 0) {
        throw BiliApiCodeException(context = "收藏列表", code = code, biliMessage = root.string("message"))
      }
      val data = root.obj("data") ?: return@withContext FavoriteFeedPage(emptyList(), hasMore = false)
      val medias = (data["medias"] as? JsonArray)
        ?.mapNotNull { it.asObjectOrNull() }
        ?.mapNotNull { VideoSummaryMappers.fromFavoriteMedia(it) }
        .orEmpty()
      FavoriteFeedPage(videos = medias, hasMore = data.boolean("has_more"))
    }

  private suspend fun ensureDefaultFolder(mid: Long, sessData: String?, biliJct: String?): Long {
    if (defaultFolderId > 0L && defaultFolderMid == mid) return defaultFolderId
    val root = apiClient.getJson(
      url = BiliApiEndpoints.FavFolderList,
      params = mapOf("up_mid" to mid.toString()),
      sessData = sessData,
      biliJct = biliJct,
    ).rootObject()
    if (root.int("code") != 0) return 0L
    val folders = (root.obj("data")?.get("list") as? JsonArray)
      ?.mapNotNull { it.asObjectOrNull() }
      .orEmpty()
    val picked = folders.firstOrNull { folder -> (folder.int("attr") and 1) != 0 }
      ?: folders.firstOrNull { folder -> folder.long("id") > 0L }
    defaultFolderId = picked?.long("id") ?: 0L
    defaultFolderMid = mid
    return defaultFolderId
  }

  private companion object {
    const val FavoritePageSize = 20
  }
}

/** 收藏 media → VideoSummary（字段与 v3 接口一致，不做假数据填充）。 */
internal fun VideoSummaryMappers.fromFavoriteMedia(json: JsonObject): VideoSummary? {
  val bvid = json.string("bvid").ifBlank { json.string("bv_id") }
  if (bvid.isBlank()) return null
  val upper = json.obj("upper")
  val counts = json.obj("cnt_info")
  val durationSeconds = json.int("duration")
  return VideoSummary(
    bvid = bvid,
    title = json.string("title"),
    pic = favFixedUrl(json.string("cover")),
    ownerName = upper?.string("name").orEmpty(),
    ownerFace = favFixedUrl(upper?.string("face").orEmpty()),
    ownerMid = upper?.long("mid") ?: 0L,
    view = BiliNumberParser.toInt(counts?.get("play")),
    danmaku = BiliNumberParser.toInt(counts?.get("danmaku")),
    duration = durationSeconds,
    pubdate = json.long("pubtime").takeIf { it > 0L } ?: json.long("ctime"),
    badge = "",
  )
}

private fun favFixedUrl(url: String): String = when {
  url.startsWith("//") -> "https:$url"
  url.startsWith("http://") -> "https://${url.removePrefix("http://")}"
  else -> url
}
