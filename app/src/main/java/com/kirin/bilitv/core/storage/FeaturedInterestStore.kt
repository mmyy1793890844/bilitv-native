package com.kirin.bilitv.core.storage

import com.kirin.bilitv.core.logging.BiliLog

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs

/**
 * 精选页的本地口味档案（FIX-FEATURED-PERSONALIZE）。
 *
 * B 站 feed/rcmd 一批 20 条是按账号历史召回的，但顺序由服务端给，同一批里也常混着跑题条目。
 * 这里只用 TV 端能确证的信号（这条看了多久、有没有看完、是不是 3 秒就划走）维护一份轻量口味表，
 * 下次取流时在本地重排：常看的 UP 主、常出现的标题词往前提，划走的往后压。
 *
 * 只存三类东西，全部可丢可重建，不涉及任何账号凭证。
 */
class FeaturedInterestStore(private val context: Context) {

  suspend fun profile(): FeaturedInterestProfile {
    val raw = context.biliDataStore.data.first()[Keys.Profile].orEmpty()
    if (raw.isBlank()) return FeaturedInterestProfile()
    return runCatching {
      Json.decodeFromString(FeaturedInterestProfile.serializer(), raw)
    }.getOrDefault(FeaturedInterestProfile())
  }

  /**
   * 一条观看行为落进档案。[durationMs] 拿不到时传 0，此时只看绝对时长。
   * 不足 [SkipThresholdMs] 视为划走，记负反馈（同一 UP 主 / 同一批标题词的权重会被压）。
   */
  suspend fun recordWatch(
    bvid: String,
    ownerMid: Long,
    title: String,
    watchedMs: Long,
    durationMs: Long,
  ) {
    if (bvid.isBlank() || watchedMs < 0L) return
    val keywords = FeaturedKeywords.extract(title)
    val delta = watchDelta(watchedMs, durationMs)

    context.biliDataStore.edit { preferences ->
      val current = preferences[Keys.Profile]
        ?.let { raw ->
          runCatching { Json.decodeFromString(FeaturedInterestProfile.serializer(), raw) }.getOrNull()
        }
        ?: FeaturedInterestProfile()

      val owners = current.owners.toMutableMap()
      if (ownerMid > 0L) {
        val key = ownerMid.toString()
        owners[key] = ((owners[key] ?: 0f) + delta * OwnerWeight)
          .coerceIn(MinOwnerScore, MaxOwnerScore)
      }

      val words = current.keywords.toMutableMap()
      val perKeyword = delta * KeywordWeight
      keywords.forEach { keyword ->
        words[keyword] = ((words[keyword] ?: 0f) + perKeyword).coerceIn(MinKeywordScore, MaxKeywordScore)
      }

      val watched = (listOf(bvid) + current.watched.filterNot { it == bvid }).take(MaxWatchedBvids)
      val prunedWords = words.entries
        .filter { abs(it.value) >= MinKeywordAbsScore }
        .sortedByDescending { abs(it.value) }
        .take(MaxKeywords)
        .associate { it.key to it.value }
      // 分数已经是 0 的 UP 主不必留着占地方。
      val prunedOwners = owners.filterValues { abs(it) >= MinOwnerAbsScore }

      val next = FeaturedInterestProfile(
        owners = prunedOwners,
        keywords = prunedWords,
        watched = watched,
      )
      preferences[Keys.Profile] = Json.encodeToString(FeaturedInterestProfile.serializer(), next)
      if (interestLogBudget.getAndIncrement() < InterestLogLimit) {
        BiliLog.i(
          InterestLogTag,
          "featured_interest bvid=$bvid owner=$ownerMid watched=${watchedMs}ms " +
            "duration=${durationMs}ms delta=$delta owners=${next.owners.size} " +
            "keywords=${next.keywords.size} watched=${next.watched.size}",
        )
      }
    }
  }

  private fun watchDelta(watchedMs: Long, durationMs: Long): Float {
    val ratio = if (durationMs > 0L) watchedMs.toFloat() / durationMs.toFloat() else 0f
    return when {
      watchedMs < SkipThresholdMs -> SkipDelta
      ratio >= 0.75f || watchedMs >= 120_000L -> CompleteDelta
      ratio >= 0.30f || watchedMs >= 30_000L -> HalfDelta
      watchedMs >= 8_000L -> LightDelta
      else -> 0f
    }
  }

  private object Keys {
    val Profile = stringPreferencesKey("featured_interest_profile")
  }

  private companion object {
    const val SkipThresholdMs = 4_000L
    const val SkipDelta = -1.0f
    const val CompleteDelta = 1.6f
    const val HalfDelta = 0.8f
    const val LightDelta = 0.25f

    const val OwnerWeight = 0.6f
    const val KeywordWeight = 0.5f

    const val MinOwnerScore = -4f
    const val MaxOwnerScore = 8f
    const val MinKeywordScore = -3f
    const val MaxKeywordScore = 4f

    const val MinOwnerAbsScore = 0.05f
    const val MinKeywordAbsScore = 0.05f

    const val MaxKeywords = 240
    const val MaxWatchedBvids = 400

    const val InterestLogTag = "BiliTVNative:Interest"
    const val InterestLogLimit = 60
  }
}

/** 单进程内的诊断日志预算：口味学习是逐条发生的，打全了会把 logcat 刷满。 */
private val interestLogBudget = java.util.concurrent.atomic.AtomicInteger(0)

/** 口味档案：UP 主权重 + 标题词权重 + 已看过的 bvid（用于同批去重）。 */
@Serializable
data class FeaturedInterestProfile(
  val owners: Map<String, Float> = emptyMap(),
  val keywords: Map<String, Float> = emptyMap(),
  val watched: List<String> = emptyList(),
) {
  fun ownerScore(ownerMid: Long): Float = owners[ownerMid.toString()] ?: 0f

  fun keywordScore(word: String): Float = keywords[word] ?: 0f
}

/**
 * 标题切词：中文按 2-gram，英文/数字按整词。
 *
 * 电视上没有分词库，也不能给每条标题多跑一次网络；2-gram 对中文标题足够稳，
 * 「红警」「房主」这类高频词天然会浮出来，且不需要词典。
 */
internal object FeaturedKeywords {
  fun extract(title: String): List<String> {
    if (title.isBlank()) return emptyList()
    val out = LinkedHashSet<String>()
    val buffer = StringBuilder()

    fun flushAscii() {
      if (buffer.length >= MinAsciiWordLength) {
        out.add(buffer.toString().lowercase())
      }
      buffer.setLength(0)
    }

    val cjkRun = StringBuilder()
    fun flushCjk() {
      val run = cjkRun.toString()
      cjkRun.setLength(0)
      if (run.length < 2) return
      if (run.length == 2) {
        out.add(run)
        return
      }
      for (index in 0..run.length - 2) {
        out.add(run.substring(index, index + 2))
      }
    }

    title.forEach { ch ->
      when {
        ch.isAsciiWordChar() -> {
          flushCjk()
          buffer.append(ch)
        }
        ch.isCjkChar() -> {
          flushAscii()
          cjkRun.append(ch)
        }
        else -> {
          flushAscii()
          flushCjk()
        }
      }
    }
    flushAscii()
    flushCjk()
    return out.take(MaxKeywordsPerTitle)
  }

  private const val MinAsciiWordLength = 3
  private const val MaxKeywordsPerTitle = 24

  private fun Char.isAsciiWordChar(): Boolean =
    this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

  private fun Char.isCjkChar(): Boolean =
    this in '\u4e00'..'\u9fff' || this in '\u3400'..'\u4dbf'
}
