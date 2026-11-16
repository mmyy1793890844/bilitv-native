package com.kirin.bilitv.core.pgc

import com.kirin.bilitv.R
import com.kirin.bilitv.core.model.HomeSection
import com.kirin.bilitv.core.model.VideoSummary

/**
 * PGC 索引里的一个「季」卡片。
 *
 * season_type 取值（B 站 PGC 只有 1~8 这 8 类，没有独立的「漫剧」类型）：
 * 1 番剧、2 电影、3 纪录片、4 国创、5 电视剧、7 综艺、8 竖屏短剧。
 */
internal data class PgcSeasonCard(
  val seasonId: Long,
  val epId: Long,
  val seasonType: Int,
  val title: String,
  val cover: String,
  val indexShow: String,
  val badge: String,
  val score: String,
  val order: String,
  val link: String,
)

/** 季详情 episodes[] 里的第一集（bvid + cid 交给现有 PlayerScreen）。 */
internal data class PgcEpisode(
  val epId: Long,
  val bvid: String,
  val cid: Long,
  val title: String,
)

/** 漫剧行：PGC 媒体搜索（search_type=media_bangumi），保留 code/message/keyword 便于排障与报告核对。 */
internal data class PgcSearchResult(
  val code: Int,
  val message: String,
  val keyword: String,
  val seasons: List<PgcSeasonCard>,
)

internal enum class PgcRowType(
  val seasonType: Int,
  val titleRes: Int,
) {
  Anime(1, R.string.pgc_row_anime),
  Guochuang(4, R.string.pgc_row_guochuang),
  Manju(-1, R.string.pgc_row_manju),
  ShortPlay(8, R.string.pgc_row_short_play),
  Movie(2, R.string.pgc_row_movie),
  Tv(5, R.string.pgc_row_tv),
  Documentary(3, R.string.pgc_row_documentary),
  Variety(7, R.string.pgc_row_variety),
  ;

  val isSearchRow: Boolean get() = seasonType < 0
}

internal val HomeSection.pgcRows: List<PgcRowType>?
  get() = when (this) {
    // vc148 问题B：漫剧改走 PGC 媒体搜索（search_type=media_bangumi，keyword=漫剧→动态漫），
    // 返回的是「元尊/斗破苍穹 动态漫」这类真实 season，不再是 UGC 里混进来的真人短剧；为空时页面按空态隐藏整行。
    HomeSection.Anime -> listOf(PgcRowType.Anime, PgcRowType.Guochuang, PgcRowType.Manju, PgcRowType.ShortPlay)
    HomeSection.Movie -> listOf(PgcRowType.Movie, PgcRowType.Tv, PgcRowType.Documentary, PgcRowType.Variety)
    else -> null
  }

internal val HomeSection.isPgcModule: Boolean
  get() = pgcRows != null

/** 行内卡片的统一展示模型：番剧/国创/短剧来自 PGC 索引，漫剧来自搜索。 */
internal data class PgcCardItem(
  val key: String,
  val title: String,
  val cover: String,
  val badge: String,
  val meta: String,
  val season: PgcSeasonCard? = null,
  val video: VideoSummary? = null,
) {
  companion object {
    fun fromSeason(card: PgcSeasonCard): PgcCardItem {
      val meta = card.indexShow.ifBlank {
        val score = card.score.trim()
        when {
          score.isNotEmpty() && score != "0.0" -> score
          card.order.isNotBlank() -> card.order
          else -> ""
        }
      }
      return PgcCardItem(
        key = "pgc-${card.seasonId}",
        title = card.title,
        cover = card.cover,
        badge = card.badge,
        meta = meta,
        season = card,
      )
    }

    fun fromVideo(video: VideoSummary): PgcCardItem {
      val meta = when {
        video.duration > 0 -> formatDuration(video.duration)
        video.ownerName.isNotBlank() -> video.ownerName
        else -> ""
      }
      return PgcCardItem(
        key = "ugc-${video.bvid}",
        title = video.title,
        cover = video.pic,
        badge = video.badge,
        meta = meta,
        video = video,
      )
    }

    private fun formatDuration(seconds: Int): String {
      val minutes = seconds / 60
      val remain = seconds % 60
      return if (minutes >= 60) {
        val hours = minutes / 60
        "%d:%02d:%02d".format(hours, minutes % 60, remain)
      } else {
        "%d:%02d".format(minutes, remain)
      }
    }
  }
}
