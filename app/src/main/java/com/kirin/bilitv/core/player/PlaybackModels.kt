package com.kirin.bilitv.core.player

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class PlaybackRequest(
  val bvid: String,
  val cid: Long,
  val title: String,
  val startPositionMs: Long = 0L,
  val aid: Long = 0L,
  val ownerName: String = "",
  val ownerFace: String = "",
  val ownerMid: Long = 0L,
  val viewCount: Int = 0,
  val danmakuCount: Int = 0,
  val pubdate: Long = 0L,
  val preferredQualityId: Int? = null,
  val forceStartPosition: Boolean = false,
  val historyPage: Int = 0,
  val advanceToNextHistoryEpisode: Boolean = false,
  // vc147 问题1：来自 PGC 模块的播放，返回键一次即退出（不弹「再按一次」确认）。
  val singleBackExit: Boolean = false,
  // 2026-12-25：PGC 剧集 id。>0 时播放地址改走 /pgc/player/web/playurl（ep_id），
  // 走 UGC 的 /x/player/wbi/playurl 会 -404「啥都木有」。
  val pgcEpId: Long = 0L,
  // 2026-12-27：PGC 季 id，用于按季拉取完整分集/版本列表（历史 oid 可能只是季 id）。
  val pgcSeasonId: Long = 0L,
) : java.io.Serializable

data class PlaybackInfo(
  val bvid: String,
  val cid: Long,
  val title: String,
  val durationMs: Long,
  val qualities: List<PlaybackQuality>,
  val selectedQuality: PlaybackQuality,
  val videoTracks: List<PlaybackTrack>,
  val audioTracks: List<PlaybackTrack>,
  val headers: BiliPlaybackHeaders,
  // 2026-12-25：PGC 返回 is_preview=1 表示当前账号只有试看片源（付费/会员片未购买/未开通）。
  val isPreview: Boolean = false,
  // PGC 试看/无 DASH 时接口只给 durl（mp4 直链），这里存第一条可播地址；空串表示走 DASH。
  val progressiveUrl: String = "",
) {
  val selectedVideoTrack: PlaybackTrack?
    get() = videoTracks.firstOrNull()

  val selectedAudioTrack: PlaybackTrack?
    get() = audioTracks.firstOrNull()

  /** 状态胶囊：画质 + 高帧率 + 最高音轨，例如「杜比视界 · 杜比全景声」「超清 4K · 60fps」。 */
  val qualitySummaryLabel: String
    get() {
      val parts = mutableListOf(selectedQuality.description)
      val fps = selectedVideoTrack?.frameRate ?: 0.0
      if (fps >= 48.0) {
        parts += if (abs(fps - fps.roundToInt()) < 0.05) {
          "${fps.roundToInt()}fps"
        } else {
          String.format(Locale.US, "%.1ffps", fps)
        }
      }
      selectedAudioTrack?.audioLabel?.takeIf { it.isNotBlank() }?.let(parts::add)
      return parts.filter { it.isNotBlank() }.distinct().joinToString(" · ")
    }
}

data class PlaybackQuality(
  val id: Int,
  val description: String,
)

data class PlaybackVideoMetadata(
  val aid: Long,
  val bvid: String,
  val cid: Long,
  val title: String,
  val ownerName: String,
  val ownerFace: String,
  val ownerMid: Long,
  val viewCount: Int,
  val danmakuCount: Int,
  val pubdate: Long,
  val pages: List<PlaybackEpisode>,
  // PGC 电影一季多条 episode 是「原版 / 中文」等版本，不是连续剧集；自动连播不能从原版跳到中文。
  val pgcMultiVersion: Boolean = false,
  val pgcSeasonId: Long = 0L,
  val pgcSeasonType: Int = 0,
)

data class PlaybackEpisode(
  val cid: Long,
  val page: Int,
  val title: String,
  val durationSeconds: Int,
  // PGC 分集的 ep_id 与 bvid：选集/连播时必须和 cid 一起替换，
  // 否则 playurl 仍按旧 ep_id 取流，表现为「一直播同一集」。
  val pgcEpId: Long = 0L,
  val bvid: String = "",
)

data class PlaybackTrack(
  val id: Int,
  val baseUrl: String,
  val backupUrls: List<String>,
  val bandwidth: Int,
  val codecs: String,
  val width: Int,
  val height: Int,
  val mimeType: String,
  val segmentBase: PlaybackSegmentBase,
  // 2026-12-27 最高档修复：API 对每条视频轨都返回 frameRate（如 62.500 / 120.000），
  // 旧模型丢弃了它，DASH manifest 也没写 frameRate；补上用于选轨排序与 MPD 声明。
  val frameRate: Double = 0.0,
  // 音频轨采样率/声道数：API 不直接给，按 B 站音质 id 的固定规格补齐（见 PlaybackRepository）。
  val audioSampleRate: Int = 0,
  val audioChannelCount: Int = 0,
) {
  val isH264: Boolean
    get() = codecs.contains("avc", ignoreCase = true)

  val isH265: Boolean
    get() = codecs.contains("hev", ignoreCase = true) || codecs.contains("hvc", ignoreCase = true)

  val isAv1: Boolean
    get() = codecs.contains("av01", ignoreCase = true)

  val isDolbyVision: Boolean
    get() = codecs.contains("dvhe", ignoreCase = true) ||
      codecs.contains("dvh1", ignoreCase = true) ||
      codecs.contains("dav1", ignoreCase = true) ||
      id == 126

  val isEac3: Boolean
    get() = codecs.contains("ec-3", ignoreCase = true) || codecs.contains("eac3", ignoreCase = true)

  val isAc3: Boolean
    get() = codecs.equals("ac-3", ignoreCase = true) || codecs.contains("ac3", ignoreCase = true)

  val isDolbyAudio: Boolean
    get() = isEac3 || isAc3

  val isDolbyAtmos: Boolean
    get() = id == 30250

  val isDolbySurround: Boolean
    get() = id == 30255

  val isFlac: Boolean
    get() = id == 30251 || codecs.contains("flac", ignoreCase = true)

  val isHiRes: Boolean
    get() = isFlac

  val isAac: Boolean
    get() = codecs.contains("mp4a", ignoreCase = true)

  /** 播放器状态胶囊/日志用的音轨名：杜比全景声 > 杜比音效 > Hi-Res 无损 > AAC 档位。 */
  val audioLabel: String
    get() = when {
      isDolbyAtmos -> "杜比全景声"
      isDolbySurround -> "杜比音效"
      isHiRes -> "Hi-Res 无损"
      id == 30280 -> "AAC 192K"
      id == 30232 -> "AAC 132K"
      id == 30216 -> "AAC 64K"
      isDolbyAudio -> "杜比音效"
      isFlac -> "FLAC 无损"
      else -> codecs.ifBlank { mimeType }
    }

  val videoCodecLabel: String
    get() = when {
      isDolbyVision -> "杜比视界"
      isAv1 -> "AV1"
      isH265 -> "H.265"
      isH264 -> "H.264"
      else -> codecs
    }
}

data class PlaybackSegmentBase(
  val initializationRange: String,
  val indexRange: String,
)

/**
 * 切换到某个分集/版本时，cid、bvid、ep_id 必须一起替换。
 * 之前选集和连播只换 cid 不带 ep_id，PGC playurl 仍按旧 ep_id 返回上一集，
 * 用户看到的就是「大头图图一直播同一集」；历史续播拿 season_id 当 ep_id 则直接 -404。
 */
fun PlaybackRequest.withPlaybackEpisode(
  episode: PlaybackEpisode,
  metadata: PlaybackVideoMetadata? = null,
  selectedQualityId: Int? = preferredQualityId,
): PlaybackRequest {
  val multiVersion = metadata?.pgcMultiVersion == true
  val nextTitle = if (multiVersion) {
    val baseTitle = metadata?.title.orEmpty().ifBlank { title }
    val versionLabel = episode.title.trim()
    if (versionLabel.isNotBlank() && !baseTitle.contains(versionLabel)) {
      "$baseTitle · $versionLabel"
    } else {
      baseTitle
    }
  } else {
    title
  }
  return copy(
    cid = episode.cid,
    bvid = episode.bvid.ifBlank { bvid },
    title = nextTitle,
    startPositionMs = 0L,
    preferredQualityId = selectedQualityId,
    forceStartPosition = true,
    historyPage = episode.page,
    advanceToNextHistoryEpisode = false,
    pgcEpId = episode.pgcEpId.takeIf { it > 0L } ?: pgcEpId,
    pgcSeasonId = metadata?.pgcSeasonId?.takeIf { it > 0L } ?: pgcSeasonId,
  )
}
