package com.kirin.bilitv.core.player

import com.kirin.bilitv.core.logging.BiliLog

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import java.util.Locale

data class CodecCapability(
  val supportsH264: Boolean,
  val supportsH265: Boolean,
  val supportsAv1: Boolean,
  val supportsDolbyVision: Boolean = false,
  val supportsAc3: Boolean = false,
  val supportsEac3: Boolean = false,
  val supportsFlac: Boolean = false,
) {
  fun supports(preference: PlaybackCodecPreference): Boolean {
    return when (preference) {
      PlaybackCodecPreference.Auto -> true
      PlaybackCodecPreference.H264 -> supportsH264
      PlaybackCodecPreference.H265 -> supportsH265
      PlaybackCodecPreference.Av1 -> supportsAv1
    }
  }
}

class CodecCapabilityProbe {
  private var cached: CodecCapability? = null

  @Synchronized
  fun probe(): CodecCapability {
    cached?.let { return it }
    val decoderInfos = decoderInfos()
    val hardwareVideoMimeTypes = decoderInfos.asSequence()
      .filter(::isHardwareDecoderInfo)
      .filter { info -> info.supportedTypes.any { type -> type.startsWith("video/", ignoreCase = true) } }
      .flatMap { info -> info.supportedTypes.asSequence() }
      .map(String::lowercase)
      .toSet()
    // 音频解码不要求硬件：本机 FLAC 是 c2.android.flac.decoder 软解，硬过滤会把 FLAC 误判成不支持。
    val allDecoderMimeTypes = decoderInfos.asSequence()
      .flatMap { info -> info.supportedTypes.asSequence() }
      .map(String::lowercase)
      .toSet()
    val capability = CodecCapability(
      supportsH264 = "video/avc" in hardwareVideoMimeTypes,
      supportsH265 = "video/hevc" in hardwareVideoMimeTypes,
      supportsAv1 = "video/av01" in hardwareVideoMimeTypes,
      supportsDolbyVision = "video/dolby-vision" in hardwareVideoMimeTypes ||
        "video/dolby-vision" in allDecoderMimeTypes,
      supportsAc3 = allDecoderMimeTypes.any { mime -> mime == "audio/ac3" || mime.startsWith("audio/ac3-") },
      supportsEac3 = allDecoderMimeTypes.any { mime -> mime == "audio/eac3" || mime.startsWith("audio/eac3-") },
      supportsFlac = "audio/flac" in allDecoderMimeTypes,
    )
    BiliLog.i(
      LogTag,
      "Hardware codecs h264=${capability.supportsH264} h265=${capability.supportsH265} av1=${capability.supportsAv1} " +
        "dolbyVision=${capability.supportsDolbyVision} ac3=${capability.supportsAc3} eac3=${capability.supportsEac3} flac=${capability.supportsFlac}",
    )
    cached = capability
    return capability
  }

  private fun decoderInfos(): List<MediaCodecInfo> {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .filterNot(MediaCodecInfo::isEncoder)
    } else {
      @Suppress("DEPRECATION")
      (0 until MediaCodecList.getCodecCount()).asSequence()
        .map { index ->
          @Suppress("DEPRECATION")
          MediaCodecList.getCodecInfoAt(index)
        }
        .filterNot(MediaCodecInfo::isEncoder)
        .toList()
    }
  }

  private fun isHardwareDecoderInfo(info: MediaCodecInfo): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      return info.isHardwareAccelerated
    }
    val codecName = info.name.lowercase(Locale.US)
    return !codecName.startsWith("omx.google.") &&
      !codecName.startsWith("c2.android.") &&
      !codecName.startsWith("c2.google.") &&
      !codecName.contains("ffmpeg") &&
      !codecName.contains("software") &&
      !codecName.contains(".sw.")
  }

  private companion object {
    const val LogTag = "BiliTVNative:Codec"
  }
}
