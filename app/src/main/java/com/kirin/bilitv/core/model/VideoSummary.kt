package com.kirin.bilitv.core.model

data class VideoSummary(
  val bvid: String,
  val title: String,
  val pic: String,
  val ownerName: String,
  val ownerFace: String,
  val ownerMid: Long,
  val view: Int,
  val danmaku: Int,
  val duration: Int,
  val pubdate: Long,
  val badge: String,
  val progress: Int = ProgressUnset,
  val viewAt: Long = 0L,
  val cid: Long = 0L,
  val historyPage: Int = 0,
  val historyPart: String = "",
  val historyVideos: Int = 0,
  val isLive: Boolean = false,
  val liveArea: String = "",
  // vc147 问题1：PGC 模块（动漫/影视）打开的视频一次返回即退出播放并回该行原卡片。
  val singleBackExit: Boolean = false,
  // 2026-11-28：电影/番剧这类 PGC 条目本身没有 bvid，只有季/集引用。
  // 列表（搜索结果、观看历史）先带着引用展示，点开时再解析出可播放的一集。
  val pgcSeasonId: Long = 0L,
  val pgcEpId: Long = 0L,
) {
  /** 没有可用 bvid/cid 但有 PGC 引用：点开前需要先解析出正片。 */
  val needsPgcResolve: Boolean
    // 2026-12-27：历史记录的 oid 可能是 season_id，同时 bvid/cid 又都有值；
    // 不能因为 bvid/cid 存在就跳过解析，否则会把 season_id 当 ep_id 去取流直接 -404。
    get() = pgcSeasonId > 0L || pgcEpId > 0L

  /**
   * 有些历史电影条目只带普通 bvid/cid（oid 可能是 season_id，或字段缺失），但发布者是
   * 「哔哩哔哩电影」等官方 PGC 账号：点开时仍需用 bvid 反查 ep_id，否则会走 UGC 取流报 -404。
   */
  val shouldResolvePgcByBvid: Boolean
    get() = !needsPgcResolve && bvid.isNotBlank() && looksLikePgcCatalog

  private val looksLikePgcCatalog: Boolean
    get() = ownerName in PgcCatalogOwnerNames ||
      badge.trim() in PgcCatalogBadges
}

private val PgcCatalogOwnerNames = setOf(
  "哔哩哔哩电影",
  "哔哩哔哩番剧",
  "哔哩哔哩国创",
  "哔哩哔哩纪录片",
  "哔哩哔哩电视剧",
  "哔哩哔哩综艺",
)

private val PgcCatalogBadges = setOf(
  "电影",
  "影视",
  "番剧",
  "国创",
  "纪录片",
  "电视剧",
  "综艺",
)

const val ProgressUnset = -1
