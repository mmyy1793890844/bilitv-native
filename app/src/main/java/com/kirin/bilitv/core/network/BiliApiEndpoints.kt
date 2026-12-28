package com.kirin.bilitv.core.network

object BiliApiEndpoints {
  const val ApiBase = "https://api.bilibili.com"
  const val PassportBase = "https://passport.bilibili.com"
  const val AppBase = "https://app.bilibili.com"

  const val WbiNav = "$ApiBase/x/web-interface/nav"
  const val BuvidSpi = "$ApiBase/x/frontend/finger/spi"
  const val BuvidActivate = "$ApiBase/x/internal/gaia-gateway/ExClimbWuzhi"
  const val Recommend = "$ApiBase/x/web-interface/wbi/index/top/feed/rcmd"
  const val Popular = "$ApiBase/x/web-interface/popular"
  const val RegionLatest = "$ApiBase/x/web-interface/newlist"
  const val View = "$ApiBase/x/web-interface/view"
  const val ArchiveRelated = "$ApiBase/x/web-interface/archive/related"
  const val SpaceArcSearch = "$ApiBase/x/space/wbi/arc/search"
  const val Relation = "$ApiBase/x/relation"
  const val RelationModify = "$ApiBase/x/relation/modify"
  const val DynamicFeed = "$ApiBase/x/polymer/web-dynamic/v1/feed/all"
  const val HistoryCursor = "$ApiBase/x/web-interface/history/cursor"
  const val Search = "$ApiBase/x/web-interface/wbi/search/type"
  const val SearchSquare = "$ApiBase/x/web-interface/search/square"
  const val SearchSuggest = "https://s.search.bilibili.com/main/suggest"
  const val PlayUrl = "$ApiBase/x/player/wbi/playurl"
  // 2026-12-25：影视/番剧（PGC）剧集不能走上面的 UGC playurl——拿 PGC 剧集的 bvid/cid
  // 调 /x/player/wbi/playurl 会返回 code=-404「啥都木有」（《冰雪奇缘》等动画电影全中）。
  // PGC 剧集必须走这个端点，参数是 ep_id + cid，响应体包在 result 里（不是 data）。
  const val PgcPlayUrl = "$ApiBase/pgc/player/web/playurl"
  const val PlayerVideoshot = "$ApiBase/x/player/videoshot"
  const val PlayerDanmaku = "$ApiBase/x/v1/dm/list.so"
  const val ArchiveRepliesMain = "$ApiBase/x/v2/reply/main"
  const val ArchiveReplies = "$ApiBase/x/v2/reply"
  const val CommentBase = "https://comment.bilibili.com"
  const val SponsorBlockSkipSegments = "https://bsbsb.top/api/skipSegments"
  const val PlayerOnlineTotal = "$ApiBase/x/player/online/total"
  const val PlayerHeartbeat = "$ApiBase/x/click-interface/web/heartbeat"
  const val TvQrCode = "$PassportBase/x/passport-tv-login/qrcode/auth_code"
  const val TvQrPoll = "$PassportBase/x/passport-tv-login/qrcode/poll"

  // ---- live (T-20261115-F7) ----
  const val LiveBase = "https://api.live.bilibili.com"
  const val LiveRoomInfo = "$LiveBase/room/v1/Room/get_info"
  const val LiveRoomPlayInfo = "$LiveBase/xlive/web-room/v2/index/getRoomPlayInfo"
  const val LiveAnchorInfo = "$LiveBase/live_user/v1/UserInfo/get_anchor_in_room"

  // F7 S3 直播列表三级降级链（端点经探活定稿，见 evidence/f7_s3_probe_01_endpoints.txt）
  const val LiveNav = "$ApiBase/x/web-interface/nav"
  const val LiveFollowing = "$LiveBase/xlive/web-ucenter/user/following"
  const val LiveWLiveUsers = "https://api.vc.bilibili.com/dynamic_svr/v1/dynamic_svr/w_live_users"
  const val LiveMoreRecList = "$LiveBase/xlive/web-interface/v1/webMain/getMoreRecList"
  const val LiveUserRecommend = "$LiveBase/room/v1/room/get_user_recommend"
  // vc143：分区格子（父分区列表）与分区内在线主播；两个端点匿名 code=0 实测可用（见 46 号报告）。
  const val LiveAreaList = "$LiveBase/room/v1/Area/getList"
  const val LiveAreaRoomList = "$LiveBase/room/v1/Area/getRoomList"
  // 直播弹幕 token/长连接地址（需 wbi 签名，匿名直连返回 -352）。
  const val LiveDanmuInfo = "$LiveBase/xlive/web-room/v1/index/getDanmuInfo"

  // ---- PGC 动漫/影视模块（T-20261116-F7 vc146）----
  // 索引列表与季详情均匿名可访问（code=0 实测，见 47 号报告）；短剧索引里 season_id 不是
  // pgc 季，详情接口返回 -404，播放改走 link 里的 av -> x/web-interface/view。
  const val PgcSeasonIndex = "$ApiBase/pgc/season/index/result"
  const val PgcSeasonDetail = "$ApiBase/pgc/view/web/season"

  // ---- 播放页三连 / 历史收藏板块（vc149）----
  // 点赞、投币、收藏都是真实账号行为，全部要求 SESSDATA + bili_jct(csrf) 登录态。
  const val ArchiveRelation = "$ApiBase/x/web-interface/archive/relation"
  const val ArchiveLike = "$ApiBase/x/web-interface/archive/like"
  // vc154：服务端自带的一键三连（点赞+投币+收藏一次成型），比我们串三次写稳得多。
  const val ArchiveTripleLike = "$ApiBase/x/web-interface/archive/like/triple"
  const val ArchiveCoinAdd = "$ApiBase/x/web-interface/coin/add"
  const val FavFolderList = "$ApiBase/x/v3/fav/folder/created/list-all"
  const val FavResourceDeal = "$ApiBase/x/v3/fav/resource/deal"
  const val FavResourceList = "$ApiBase/x/v3/fav/resource/list"
  // vc151：取消收藏前先反查稿件实际在哪些收藏夹里，避免盲删默认夹删不掉。
  const val FavResourceIds = "$ApiBase/x/v3/fav/resource/ids"

  fun legacyDanmaku(cid: Long): String = "$CommentBase/$cid.xml"
}
