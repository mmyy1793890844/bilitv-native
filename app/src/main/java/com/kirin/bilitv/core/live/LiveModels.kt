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
  /** 同一码流的其他 CDN 线路（url_info 多条 host），主线路 Source error 时按序回退。 */
  val alternateUrls: List<String> = emptyList(),
  /** 本房间实际可选画质档位（来自 getRoomPlayInfo 的 accept_qn ∩ g_qn_desc）。 */
  val qualities: List<LiveQuality> = emptyList(),
)

/** 直播画质档位。[qn] 是 B 站档位码，[desc] 是接口给的档位名（原画/蓝光/超清/高清/流畅）。 */
data class LiveQuality(
  val qn: Int,
  val desc: String,
)

/** 直播弹幕长连接参数（token 与 host 均由 getDanmuInfo 下发）。 */
data class LiveDanmuInfo(
  val token: String,
  val hosts: List<String>,
  /** vc144：host_list 里下发的端口（实测 2245）。token 与端口是一起下发的，用 443 会被服务端秒断。 */
  val wssPort: Int = DefaultWssPort,
  /** vc144：明文 ws 端口（实测 host_list 下发 2243）。TLS 通道被秒断时降级到它。 */
  val wsPort: Int = DefaultWsPort,
) {
  val primaryHost: String get() = hosts.firstOrNull().orEmpty()
}

internal const val DefaultWssPort = 443
internal const val DefaultWsPort = 2243

/** 一条直播弹幕：只保留渲染需要的三个字段，避免把原始 JSON 留在内存里。 */
data class LiveDanmakuMessage(
  val text: String,
  val userName: String,
  val receivedAtMs: Long,
)

/** 直播分区（父分区）格子。[id] 用于取该分区在线主播。 */
data class LiveArea(
  val id: Int,
  val name: String,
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
