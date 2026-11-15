package com.kirin.bilitv.core.model

/**
 * 主页顶部栏分区（vc143 起重构为固定 5 项：推荐 / 热门 / 动漫 / 影视 / 直播）。
 *
 * - [Live] 不走向点播分区接口，由直播页承载（[isLive]）。
 * - [Anime] 的「动漫」内容取 B 站「番剧(13)」+「动画(1)」两个分区的合并流，
 *   因为现有播放链路只能播 UGC 稿件（bvid/cid），PGC 番剧正片不兼容。
 */
enum class HomeSection(
  val key: String,
  val regionTid: Int?,
  val secondaryRegionTid: Int? = null,
  val isLive: Boolean = false,
) {
  Recommend("recommend", null),
  Popular("popular", null),
  Anime("anime", 13, secondaryRegionTid = 1),
  Movie("movie", 181),
  Live("live", null, isLive = true);

  companion object {
    val DefaultOrder = entries.toList()

    fun fromKey(key: String): HomeSection? {
      return entries.firstOrNull { section -> section.key == key }
    }
  }
}
