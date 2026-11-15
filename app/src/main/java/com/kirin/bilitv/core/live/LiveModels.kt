package com.kirin.bilitv.core.live

/**
 * S2 阶段只做「单个固定房间号出画面」，默认档位由监工拍板固定为 250（720P 超清）。
 * qn 收成单一常量，S4 按 A/B 数据改默认值时只动这里；诊断/取证可用 intent extra 临时覆盖，
 * 交付默认值不变。
 */
object LiveDefaults {
  const val FixedRoomId: Long = 7734200L
  const val Qn: Int = 250
  const val ExtraRoomId = "live_room_id"
  const val ExtraQn = "live_qn"
  const val ExtraDiagTexture = "live_diag_texture"

  /**
   * 直播落后直播边缘的目标偏移：播放列表 TARGETDURATION=3s、滑动窗口 3 个分片（9s），
   * 取 6s（约两个分片）给弱机留出重缓冲余量，避免频繁贴边追帧导致的卡顿。
   */
  const val LiveTargetOffsetMs: Long = 6000L
}

data class LiveRoomInfo(
  val roomId: Long,
  val title: String,
  val anchorName: String,
  val online: Long,
  val liveStatus: Int,
  val areaName: String,
)

data class LiveStreamInfo(
  val roomId: Long,
  val requestedQn: Int,
  val servedQn: Int,
  val protocol: String,
  val format: String,
  val codec: String,
  val m3u8Url: String,
  val host: String,
)

/** F7 S3 直播列表卡片。[online] 为 -1 表示来源无在线数字段（L1），UI 不得显示 0 人或编造。 */
data class LiveRoomSummary(
  val roomId: Long,
  val title: String,
  val anchorName: String,
  val cover: String,
  val online: Long,
  val areaName: String,
  val face: String,
)

/** 三级降级链层级标识，用于在 UI 明示当前处于哪一级。 */
enum class LiveTier {
  Following,
  Recommend,
  RoomInput,
}
