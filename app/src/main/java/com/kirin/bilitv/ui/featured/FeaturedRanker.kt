package com.kirin.bilitv.ui.featured

import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.storage.FeaturedInterestProfile
import com.kirin.bilitv.core.storage.FeaturedKeywords

/**
 * 精选流本地重排（FIX-FEATURED-PERSONALIZE）。
 *
 * 服务端一批 20 条已经按账号历史召回，这里只做三件它不替我们做的事：
 * 1. 把「常看的 UP 主 + 命中口味词」的条目提到前面，划过的往下沉；
 * 2. 同一 UP 主不连排（电视上一刷到底，连排同一人很快腻）；
 * 3. 看过的 bvid 优先剔除，避免「刚看完又出现」。
 *
 * 没有口味数据时按原顺序返回，等于关闭这套逻辑，不会把首用体验弄乱。
 */
internal object FeaturedRanker {

  fun rank(videos: List<VideoSummary>, profile: FeaturedInterestProfile): List<VideoSummary> {
    if (videos.size <= 1 || profile.isEmpty()) return videos

    val unseen = videos.filter { video -> video.bvid !in profile.watched }
    // FIX-FEATURED-HIDE-WATCHED（2026-11-24）：主人要求「推荐里别再出现看过的」。
    // 旧阈值要求 60% 都没看过才过滤，实际一批 20 条里看过 9 条（45% 未看）照旧全留，
    // 于是刚看完的又冒出来。现在只要未看条目够铺满一屏（>=5 条）就全部剔除已看；
    // 只有真的快全看完了（未看<5）才退回降权，避免空屏。
    val pool = if (unseen.size >= 5) unseen else videos

    val remaining = pool.toMutableList()
    val ranked = ArrayList<VideoSummary>(pool.size)
    val recentOwners = ArrayDeque<Long>()

    while (remaining.isNotEmpty()) {
      var bestIndex = 0
      var bestScore = Float.NEGATIVE_INFINITY
      for (index in remaining.indices) {
        val video = remaining[index]
        var score = scoreOf(video, profile)
        if (recentOwners.contains(video.ownerMid)) {
          score -= SameOwnerPenalty
        }
        if (score > bestScore) {
          bestScore = score
          bestIndex = index
        }
      }
      val picked = remaining.removeAt(bestIndex)
      ranked.add(picked)
      recentOwners.addLast(picked.ownerMid)
      if (recentOwners.size > DiversityWindow) {
        recentOwners.removeFirst()
      }
    }
    return ranked
  }

  private fun scoreOf(video: VideoSummary, profile: FeaturedInterestProfile): Float {
    val ownerScore = profile.ownerScore(video.ownerMid) * OwnerWeight
    val words = FeaturedKeywords.extract(video.title)
    val keywordScore = if (words.isEmpty()) {
      0f
    } else {
      words.sumOf { word -> profile.keywordScore(word).toDouble() }.toFloat() / words.size * KeywordWeight
    }
    val watchedPenalty = if (video.bvid in profile.watched) WatchedPenalty else 0f
    return ownerScore + keywordScore - watchedPenalty
  }

  /** 口味权重放大倍数：UP 主信号比标题词更可信，给得稍高。 */
  private const val OwnerWeight = 1.7f
  private const val KeywordWeight = 2.0f

  /** 已看过的条目降权而不是直接丢，保证小推荐池不会一屏变空。 */
  private const val WatchedPenalty = 100f

  /** 同一 UP 主的降权幅度，与 [DiversityWindow] 配合保证不连排。 */
  private const val SameOwnerPenalty = 1.6f
  private const val DiversityWindow = 2
}

private fun FeaturedInterestProfile.isEmpty(): Boolean =
  owners.isEmpty() && keywords.isEmpty() && watched.isEmpty()
