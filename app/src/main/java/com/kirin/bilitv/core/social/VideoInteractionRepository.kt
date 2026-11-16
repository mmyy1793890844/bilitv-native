package com.kirin.bilitv.core.social

import com.kirin.bilitv.core.network.BiliApiClient
import com.kirin.bilitv.core.network.BiliApiEndpoints
import com.kirin.bilitv.core.network.asObjectOrNull
import com.kirin.bilitv.core.network.boolean
import com.kirin.bilitv.core.network.int
import com.kirin.bilitv.core.network.long
import com.kirin.bilitv.core.network.obj
import com.kirin.bilitv.core.network.requireBiliCodeOk
import com.kirin.bilitv.core.network.rootObject
import com.kirin.bilitv.core.network.string
import com.kirin.bilitv.core.storage.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import java.util.concurrent.ConcurrentHashMap

/** 当前视频的账号互动状态（点赞 / 我投的币数 / 是否已收藏）。 */
data class VideoInteractionSnapshot(
  val liked: Boolean = false,
  val coinCount: Int = 0,
  val favorited: Boolean = false,
)

/** 互动失败：统一带上 B 站原始 code，UI 只负责翻译成人话，不吞错误。 */
class VideoInteractionException(
  val code: Int,
  val biliMessage: String,
  val context: String,
) : Exception("$context failed code=$code message=$biliMessage")

/**
 * vc149 三连：点赞 / 投币 / 收藏都走真实账号接口。
 *
 * - 只读 [snapshot] 用来回显，失败不抛（界面拿默认值继续）；
 * - 写操作失败一律抛 [VideoInteractionException]，调用方必须给出可见反馈；
 * - 收藏需要 aid（av 号），用 View 接口按 bvid 解析并缓存；
 * - 默认收藏夹（attr bit0=1）首次使用时解析并缓存。
 */
class VideoInteractionRepository(
  private val apiClient: BiliApiClient,
  private val sessionStore: SessionStore,
) {
  private val aidCache = ConcurrentHashMap<String, Long>()
  private var defaultFolderId: Long = 0L

  suspend fun snapshot(bvid: String): VideoInteractionSnapshot = withContext(Dispatchers.IO) {
    if (bvid.isBlank()) return@withContext VideoInteractionSnapshot()
    val session = sessionStore.session.first()
    if (!session.isLoggedIn) return@withContext VideoInteractionSnapshot()
    val root = runCatching {
      apiClient.getJson(
        url = BiliApiEndpoints.ArchiveRelation,
        params = mapOf("bvid" to bvid),
        sessData = session.sessData,
        biliJct = session.biliJct,
      ).rootObject()
    }.getOrNull() ?: return@withContext VideoInteractionSnapshot()
    if (root.int("code") != 0) return@withContext VideoInteractionSnapshot()
    val data = root.obj("data") ?: return@withContext VideoInteractionSnapshot()
    VideoInteractionSnapshot(
      liked = data.boolean("like"),
      coinCount = data.int("coin"),
      favorited = data.boolean("favorite"),
    )
  }

  suspend fun setLike(bvid: String, liked: Boolean): Boolean = withContext(Dispatchers.IO) {
    val session = requireSession()
    val root = apiClient.postFormJson(
      url = BiliApiEndpoints.ArchiveLike,
      params = mapOf(
        "bvid" to bvid,
        "like" to if (liked) "1" else "0",
        "csrf" to session.biliJct.orEmpty(),
      ),
      sessData = session.sessData,
      biliJct = session.biliJct,
    ).rootObject()
    ensureOk(root, "点赞")
    true
  }

  /** 投币：每次调用投 [count] 枚（1 或 2），失败不吞。 */
  suspend fun addCoin(bvid: String, count: Int): Boolean = withContext(Dispatchers.IO) {
    val session = requireSession()
    val multiply = count.coerceIn(1, 2).toString()
    val root = apiClient.postFormJson(
      url = BiliApiEndpoints.ArchiveCoinAdd,
      params = mapOf(
        "bvid" to bvid,
        "multiply" to multiply,
        "select_like" to "0",
        "csrf" to session.biliJct.orEmpty(),
      ),
      sessData = session.sessData,
      biliJct = session.biliJct,
    ).rootObject()
    ensureOk(root, "投币")
    true
  }

  /** 收藏到默认收藏夹（已收藏则不重复调用）。 */
  suspend fun setFavorite(bvid: String, favorite: Boolean): Boolean = withContext(Dispatchers.IO) {
    val session = requireSession()
    val aid = resolveAid(bvid, session.sessData, session.biliJct)
    if (aid <= 0L) {
      throw VideoInteractionException(-404, "无法解析稿件 av 号", "收藏")
    }
    val folderId = ensureDefaultFolder(session.sessData, session.biliJct, session.mid ?: 0L)
    if (folderId <= 0L) {
      throw VideoInteractionException(-404, "没有可用的收藏夹", "收藏")
    }
    val root = apiClient.postFormJson(
      url = BiliApiEndpoints.FavResourceDeal,
      params = buildMap {
        put("rid", aid.toString())
        put("type", "2")
        if (favorite) put("add_media_ids", folderId.toString()) else put("del_media_ids", folderId.toString())
        put("csrf", session.biliJct.orEmpty())
      },
      sessData = session.sessData,
      biliJct = session.biliJct,
    ).rootObject()
    ensureOk(root, if (favorite) "收藏" else "取消收藏")
    true
  }

  private suspend fun requireSession() = sessionStore.session.first().also {
    if (!it.isLoggedIn || it.biliJct.isNullOrBlank()) {
      throw VideoInteractionException(-101, "账号未登录或登录态失效", "账号")
    }
  }

  private suspend fun resolveAid(bvid: String, sessData: String?, biliJct: String?): Long {
    aidCache[bvid]?.let { return it }
    val root = apiClient.getJson(
      url = BiliApiEndpoints.View,
      params = mapOf("bvid" to bvid),
      sessData = sessData,
      biliJct = biliJct,
    ).rootObject()
    ensureOk(root, "稿件信息")
    val aid = root.obj("data")?.long("aid") ?: 0L
    if (aid > 0L) aidCache[bvid] = aid
    return aid
  }

  private suspend fun ensureDefaultFolder(sessData: String?, biliJct: String?, mid: Long): Long {
    if (defaultFolderId > 0L) return defaultFolderId
    val root = apiClient.getJson(
      url = BiliApiEndpoints.FavFolderList,
      params = mapOf("up_mid" to mid.toString()),
      sessData = sessData,
      biliJct = biliJct,
    ).rootObject()
    ensureOk(root, "收藏夹列表")
    val list = root.obj("data")?.get("list") as? JsonArray ?: return 0L
    val folders = list.mapNotNull { it.asObjectOrNull() }
    val picked = folders.firstOrNull { (it.int("attr") and 1) != 0 }
      ?: folders.firstOrNull { it.long("id") > 0L }
    defaultFolderId = picked?.long("id") ?: 0L
    return defaultFolderId
  }

  private fun ensureOk(root: kotlinx.serialization.json.JsonObject, context: String) {
    val code = root.int("code")
    if (code == 0) return
    throw VideoInteractionException(
      code = code,
      biliMessage = root.string("message"),
      context = context,
    )
  }
}
