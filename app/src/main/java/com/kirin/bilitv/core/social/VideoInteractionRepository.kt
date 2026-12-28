package com.kirin.bilitv.core.social

import com.kirin.bilitv.core.logging.BiliLog


import com.kirin.bilitv.core.network.BiliApiClient
import com.kirin.bilitv.core.network.BiliApiEndpoints
import com.kirin.bilitv.core.network.BiliNetworkException
import com.kirin.bilitv.core.network.asObjectOrNull
import com.kirin.bilitv.core.network.boolish
import com.kirin.bilitv.core.network.int
import com.kirin.bilitv.core.network.long
import com.kirin.bilitv.core.network.obj
import com.kirin.bilitv.core.network.rootObject
import com.kirin.bilitv.core.network.string
import com.kirin.bilitv.core.storage.SessionStore
import com.kirin.bilitv.core.storage.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.util.concurrent.ConcurrentHashMap

/** 当前视频的账号互动状态（点赞 / 我投的币数 / 是否已收藏）。 */
data class VideoInteractionSnapshot(
  val liked: Boolean = false,
  val coinCount: Int = 0,
  val favorited: Boolean = false,
)

/** 一键三连的服务端结果：三项各自的真实成败 + 本次投了几枚币。 */
data class TripleLikeResult(
  val liked: Boolean = false,
  val coined: Boolean = false,
  val favorited: Boolean = false,
  val coinCount: Int = 0,
)

/** 互动失败：统一带上 B 站原始 code，UI 只负责翻译成人话，不吞错误。 */
class VideoInteractionException(
  val code: Int,
  val biliMessage: String,
  val context: String,
) : Exception("$context failed code=$code message=$biliMessage") {
  /** 风控/节流类失败：重试仍有意义，UI 可以提示「稍后再试」而不是「操作失败」。 */
  val throttled: Boolean
    get() = code == -412 || code == -352 || code == -799 || code == -509 || code == -429
}

/**
 * vc151 三连加固：点赞 / 投币 / 收藏走真实账号接口。
 *
 * vc149 的间歇性失败来自四个叠加因素，这里逐条堵掉：
 * 1. 写接口只带 SESSDATA + bili_jct，缺 buvid3/buvid4/DedeUserID —— B 站风控对此类请求
 *    间歇返回 -412「请求被拒绝」，表现就是「有的时候」失败；
 * 2. 没有 Origin 头，POST 的风控校验比浏览器弱一档；
 * 3. 连按/长按充能/三连会和单键点赞并发打同一接口，互相触发节流；
 * 4. [snapshot] 只按布尔解析 relation 状态，而接口回的是 0/1 数字 —— 状态永远是「未点赞」，
 *    于是「取消点赞」实际发出去的是 like=1，用户看到的就是「点赞不能取消」。
 *
 * 另外收藏取消原来固定删默认收藏夹，稿件在别的收藏夹里时删不掉；这里改成先反查
 * 稿件实际所在的收藏夹再删。
 */
class VideoInteractionRepository(
  private val apiClient: BiliApiClient,
  private val sessionStore: SessionStore,
) {
  private val aidCache = ConcurrentHashMap<String, Long>()
  @Volatile private var defaultFolderId: Long = 0L
  @Volatile private var defaultFolderMid: Long = 0L

  /**
   * 写接口闸门：同一时刻只放一个写请求出去。
   * 遥控器连按、菜单充能完成、三连串行三种路径会互相踩，B 站对同一账号的重复写
   * 直接判风控（-412）；串行化之后重复请求变成「依次成功」，不会再被拒。
   */
  private val writeGate = Mutex()

  suspend fun snapshot(bvid: String): VideoInteractionSnapshot = withContext(Dispatchers.IO) {
    if (bvid.isBlank()) return@withContext VideoInteractionSnapshot()
    val session = sessionStore.session.first().takeIf { it.isLoggedIn }
      ?: return@withContext VideoInteractionSnapshot()
    val root = attemptOrNull {
      getJsonRetry(
        url = BiliApiEndpoints.ArchiveRelation,
        params = mapOf("bvid" to bvid),
        session = session,
        context = "互动状态",
      )
    } ?: return@withContext VideoInteractionSnapshot()
    val data = root.obj("data") ?: return@withContext VideoInteractionSnapshot()
    VideoInteractionSnapshot(
      liked = data.flag("like", "liked"),
      coinCount = data.count("coin", "coins").coerceIn(0, 2),
      favorited = data.flag("favorite", "favored", "fav"),
    )
  }

  suspend fun setLike(bvid: String, liked: Boolean): Boolean = write("点赞") {
    val session = requireSession()
    postAction(
      url = BiliApiEndpoints.ArchiveLike,
      params = mapOf(
        "bvid" to bvid,
        // web 端 like：1=点赞，2=取消赞。vc154 前误用 0，服务端直接 -400「请求错误」，
        // 这就是主人说的「点赞根本取消不掉」。
        "like" to if (liked) "1" else "2",
      ),
      session = session,
      context = if (liked) "点赞" else "取消点赞",
    )
    true
  }

  /** 一键三连：单次请求 like/triple，服务端自己完成点赞+投币+收藏，避免三次写互相触发风控。 */
  suspend fun tripleLike(bvid: String): TripleLikeResult = write("一键三连") {
    val session = requireSession()
    val root = postAction(
      url = BiliApiEndpoints.ArchiveTripleLike,
      params = mapOf("bvid" to bvid),
      session = session,
      context = "一键三连",
    )
    val data = root.obj("data")
    TripleLikeResult(
      liked = data?.flag("like") ?: false,
      coined = data?.flag("coin") ?: false,
      favorited = data?.flag("fav") ?: false,
      coinCount = (data?.int("multiply") ?: 0).coerceIn(0, 2),
    )
  }

  /** 投币：每次调用投 [count] 枚（1 或 2），失败不吞。 */
  suspend fun addCoin(bvid: String, count: Int): Boolean = write("投币") {
    val session = requireSession()
    postAction(
      url = BiliApiEndpoints.ArchiveCoinAdd,
      params = mapOf(
        "bvid" to bvid,
        "multiply" to count.coerceIn(1, 2).toString(),
        "select_like" to "0",
      ),
      session = session,
      context = "投币",
    )
    true
  }

  /** 收藏 / 取消收藏。取消时按稿件实际所在的收藏夹删，不再盲删默认收藏夹。 */
  suspend fun setFavorite(bvid: String, favorite: Boolean): Boolean = write(if (favorite) "收藏" else "取消收藏") {
    val session = requireSession()
    val aid = resolveAid(bvid, session)
    if (aid <= 0L) {
      throw VideoInteractionException(-404, "无法解析稿件 av 号", "收藏")
    }
    if (favorite) {
      val folderId = ensureDefaultFolder(session)
      if (folderId <= 0L) {
        throw VideoInteractionException(-404, "没有可用的收藏夹", "收藏")
      }
      postAction(
        url = BiliApiEndpoints.FavResourceDeal,
        params = mapOf(
          "rid" to aid.toString(),
          "type" to "2",
          "add_media_ids" to folderId.toString(),
        ),
        session = session,
        context = "收藏",
      )
    } else {
      // 取消收藏：先精确反查它实际在哪些收藏夹（web 端同款做法，避免往不相关的夹发删除）。
      // 反查接口被风控打挂时返回 null，此时才退回「全部收藏夹」兜底，避免出现
      // 「提示已取消、其实还在收藏夹」的假成功。
      val contained = favoriteFolderIds(aid, session)
      val folderIds = when {
        contained == null -> allFolderIds(session)
        else -> contained
      }
      // 反查成功且确实不在任何收藏夹：直接算取消成功，不给用户看一个假失败。
      if (folderIds.isEmpty()) return@write true
      postAction(
        url = BiliApiEndpoints.FavResourceDeal,
        params = mapOf(
          "rid" to aid.toString(),
          "type" to "2",
          "del_media_ids" to folderIds.joinToString(","),
        ),
        session = session,
        context = "取消收藏",
      )
    }
    true
  }

  private suspend fun <T> write(context: String, block: suspend () -> T): T = withContext(Dispatchers.IO) {
    try {
      writeGate.withLock { block() }
    } catch (error: VideoInteractionException) {
      throw error
    } catch (error: Exception) {
      if (error is kotlinx.coroutines.CancellationException) throw error
      throw VideoInteractionException(-1, error.message.orEmpty(), context)
    }
  }

  /**
   * 写接口统一出口：csrf 只在这里拼一次，风控类错误码自动退避重试。
   * 重试只针对「请求被拒绝 / 过于频繁 / 风控校验」这类可恢复失败，
   * 业务失败（投币上限、未登录、稿件不存在）立即上抛，不浪费时间。
   */
  private suspend fun postAction(
    url: String,
    params: Map<String, String>,
    session: UserSession,
    context: String,
  ): JsonObject {
    var attempt = 0
    while (true) {
      // vc152：写接口带视频页 Referer —— B 站风控对写操作校验来源页，缺失时偶发 -412/HTTP 412。
      val referer = params["bvid"]?.takeIf { it.isNotBlank() }
        ?.let { "https://www.bilibili.com/video/$it" }
      val root = try {
        apiClient.postFormJson(
          url = url,
          params = params + ("csrf" to session.biliJct.orEmpty()),
          headers = referer?.let { mapOf("Referer" to it) }.orEmpty(),
          sessData = session.sessData,
          biliJct = session.biliJct,
          buvid3 = session.buvid3,
          buvid4 = session.buvid4,
          dedeUserId = session.mid,
        ).rootObject()
      } catch (error: BiliNetworkException) {
        BiliLog.w(
          WriteLogTag,
          "$context http=${error.statusCode} buvid3=${!session.buvid3.isNullOrBlank()} " +
            "buvid4=${!session.buvid4.isNullOrBlank()} mid=${session.mid} body=${error.responseBody.take(240)}",
        )
        if (error.statusCode in RetryableHttpStatus && attempt < MaxAttempts - 1) {
          delay(retryDelayMs(attempt))
          attempt += 1
          continue
        }
        throw VideoInteractionException(
          code = if (error.statusCode == 412 || error.statusCode == 429) -412 else -error.statusCode,
          biliMessage = "HTTP ${error.statusCode}",
          context = context,
        )
      }
      val code = root.int("code")
      if (code == 0) {
        BiliLog.i(WriteLogTag, "$context ok attempt=$attempt")
        return root
      }
      BiliLog.w(
        WriteLogTag,
        "$context code=$code msg=${root.string("message")} attempt=$attempt " +
          "params=${params + ("csrf" to "*")} referer=$referer body=${root.toString().take(220)}",
      )
      if (isRetryableCode(code) && attempt < MaxAttempts - 1) {
        delay(retryDelayMs(attempt))
        attempt += 1
        continue
      }
      throw VideoInteractionException(
        code = code,
        biliMessage = root.string("message"),
        context = context,
      )
    }
  }

  private suspend fun requireSession(): UserSession = sessionStore.session.first().also {
    if (!it.isLoggedIn || it.biliJct.isNullOrBlank()) {
      throw VideoInteractionException(-101, "账号未登录或登录态失效", "账号")
    }
  }

  private suspend fun resolveAid(bvid: String, session: UserSession): Long {
    aidCache[bvid]?.let { return it }
    val root = getJsonRetry(
      url = BiliApiEndpoints.View,
      params = mapOf("bvid" to bvid),
      session = session,
      context = "稿件信息",
    )
    val aid = root.obj("data")?.long("aid") ?: 0L
    if (aid > 0L) aidCache[bvid] = aid
    return aid
  }

  /** 稿件当前所在的收藏夹 id 列表；查询失败返回 null（调用方据此走兜底，不当成「没收藏」）。 */
  private suspend fun favoriteFolderIds(aid: Long, session: UserSession): List<Long>? {
    val root = attemptOrNull {
      getJsonRetry(
        url = BiliApiEndpoints.FavResourceIds,
        params = mapOf("aid" to aid.toString(), "type" to "2"),
        session = session,
        context = "收藏夹反查",
      )
    } ?: return null
    val data = root["data"] as? JsonArray ?: return emptyList()
    return data.mapNotNull { element ->
      element.asObjectOrNull()?.long("id")?.takeIf { it > 0L }
        ?: element.toString().trim('"').toLongOrNull()?.takeIf { it > 0L }
    }.distinct()
  }

  /** 当前账号可见的全部收藏夹 id（默认夹 + 自建夹），用于取消收藏兜底。 */
  private suspend fun allFolderIds(session: UserSession): List<Long> {
    val root = attemptOrNull {
      getJsonRetry(
        url = BiliApiEndpoints.FavFolderList,
        params = mapOf("up_mid" to (session.mid ?: 0L).toString()),
        session = session,
        context = "收藏夹列表",
      )
    } ?: return emptyList()
    val data = root.obj("data") ?: return emptyList()
    val list = data["list"] as? JsonArray ?: return emptyList()
    val folders = list.mapNotNull { it.asObjectOrNull() }
    // 默认收藏夹（attr bit0）也要带一个合法夹，避免账号一个自建夹都没有时列表为空。
    return folders.mapNotNull { it.long("id").takeIf { id -> id > 0L } }.distinct()
  }

  private suspend fun ensureDefaultFolder(session: UserSession): Long {
    val mid = session.mid ?: 0L
    if (defaultFolderId > 0L && defaultFolderMid == mid) return defaultFolderId
    val root = getJsonRetry(
      url = BiliApiEndpoints.FavFolderList,
      params = mapOf("up_mid" to mid.toString()),
      session = session,
      context = "收藏夹列表",
    )
    val list = root.obj("data")?.get("list") as? JsonArray ?: return 0L
    val folders = list.mapNotNull { it.asObjectOrNull() }
    val picked = folders.firstOrNull { (it.int("attr") and 1) != 0 }
      ?: folders.firstOrNull { it.long("id") > 0L }
    defaultFolderId = picked?.long("id") ?: 0L
    defaultFolderMid = mid
    return defaultFolderId
  }

  private suspend fun getJsonRetry(
    url: String,
    params: Map<String, String>,
    session: UserSession,
    context: String,
  ): JsonObject {
    var attempt = 0
    while (true) {
      val root = try {
        apiClient.getJson(
          url = url,
          params = params,
          sessData = session.sessData,
          biliJct = session.biliJct,
          buvid3 = session.buvid3,
          buvid4 = session.buvid4,
          dedeUserId = session.mid,
        ).rootObject()
      } catch (error: BiliNetworkException) {
        if (error.statusCode in RetryableHttpStatus && attempt < MaxAttempts - 1) {
          delay(retryDelayMs(attempt))
          attempt += 1
          continue
        }
        throw VideoInteractionException(-error.statusCode, "HTTP ${error.statusCode}", context)
      }
      val code = root.int("code")
      if (code == 0) return root
      if (isRetryableCode(code) && attempt < MaxAttempts - 1) {
        delay(retryDelayMs(attempt))
        attempt += 1
        continue
      }
      throw VideoInteractionException(code, root.string("message"), context)
    }
  }

  private fun isRetryableCode(code: Int): Boolean {
    return code == -412 || code == -352 || code == -799 || code == -509
  }

  /** 查询类调用失败只返回 null，但协程取消必须透传（不能被 swallow 成「查询失败」）。 */
  private suspend fun <T> attemptOrNull(block: suspend () -> T): T? {
    return try {
      block()
    } catch (error: kotlinx.coroutines.CancellationException) {
      throw error
    } catch (error: Exception) {
      null
    }
  }  private fun retryDelayMs(attempt: Int): Long = RetryDelaysMs.getOrElse(attempt) { RetryDelaysMs.last() }

  private companion object {
    const val WriteLogTag = "BiliWrite"
    const val MaxAttempts = 4
    val RetryDelaysMs = longArrayOf(600L, 1500L, 3000L)
    val RetryableHttpStatus = setOf(412, 429, 503)
  }
}

/** relation 接口对 like/favorite 时而给 0/1 数字、时而给布尔，两种都要认。 */
private fun JsonObject.flag(vararg names: String): Boolean = names.any { name -> boolish(name) }

/** 同一字段多别名取最大值，避免旧字段缺失时把已投币数读成 0。 */
private fun JsonObject.count(vararg names: String): Int {
  var result = 0
  names.forEach { name ->
    val value = int(name)
    if (value > result) result = value
  }
  return result
}
