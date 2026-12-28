package com.kirin.bilitv.core.settings

import com.kirin.bilitv.core.i18n.ChineseTextVariant
import com.kirin.bilitv.core.model.HomeSection
import com.kirin.bilitv.core.player.PlaybackCodecPreference
import com.kirin.bilitv.core.player.PlaybackQualityPreference

enum class AppVisualPerformanceMode(val key: String) {
  Smooth("smooth"),
  Balanced("balanced"),
  Refined("refined");

  companion object {
    fun fromKey(key: String?): AppVisualPerformanceMode {
      return entries.firstOrNull { mode -> mode.key == key } ?: Balanced
    }
  }
}

enum class FeaturedCompletionBehavior(val key: String) {
  Loop("loop"),
  AutoNext("auto_next"),
  Manual("manual"),
  ;

 companion object {
    fun fromKey(key: String?): FeaturedCompletionBehavior =
      entries.firstOrNull { behavior -> behavior.key == key } ?: AutoNext
  }
}

enum class PlaybackAutoPlayMode(val key: String) {
  /** 智能连播：有下一 P/下一集就倒计时续播，没有就推荐下一条；长按/确认可立即播放或取消。 */
  Smart("smart"),
  /** 列表循环：播完当前列表后从第一条重新开始。 */
  ListLoop("list_loop"),
  /** 单集循环：重复播放当前一集。 */
  SingleLoop("single_loop"),
  /** 播完停止：不自动切下一部。 */
  Stop("stop");

  companion object {
    fun fromKey(key: String?): PlaybackAutoPlayMode {
      return entries.firstOrNull { mode -> mode.key == key } ?: Smart
    }
  }
}

enum class HomeThemeVariant(val key: String) {
  Pink("pink"),
  Black("black"),
  Gray("gray"),
  BlueGray("blue_gray");

  companion object {
    fun fromKey(key: String?): HomeThemeVariant {
      return entries.firstOrNull { theme -> theme.key == key } ?: Pink
    }
  }
}

data class AppSettings(
  val visualPerformanceMode: AppVisualPerformanceMode = AppVisualPerformanceMode.Balanced,
  val homeThemeVariant: HomeThemeVariant = HomeThemeVariant.Pink,
  val chineseTextVariant: ChineseTextVariant = ChineseTextVariant.Simplified,
  val playbackQualityPreference: PlaybackQualityPreference = PlaybackQualityPreference.Highest,
  val playbackCodecPreference: PlaybackCodecPreference = PlaybackCodecPreference.Auto,
  val featuredCompletionBehavior: FeaturedCompletionBehavior = FeaturedCompletionBehavior.AutoNext,
  val seekPreviewSpritesEnabled: Boolean = true,
  val airJumpAssistantEnabled: Boolean = true,
  val confirmPlaybackExit: Boolean = true,
  // 片尾提前提示：默认剩余 5 秒在右下角弹出小卡，可取消或等倒计时结束自动播放下一集。
  val playbackAutoPlayMode: PlaybackAutoPlayMode = PlaybackAutoPlayMode.Smart,
  val completionCountdownSeconds: Int = 5,
  val autoPlayNextEpisode: Boolean = true,
  val autoPlayRelatedVideo: Boolean = true,
  val autoReturnHomeOnCompletion: Boolean = false,
  val showClock: Boolean = true,
  val showMiniProgressBar: Boolean = true,
  val autoConfirmOnFocus: Boolean = false,
  val autoRefreshOnSwitch: Boolean = false,
  val liquidGlassCardsEnabled: Boolean = false,
  val enabledHomeSections: Set<HomeSection> = HomeSection.DefaultOrder.toSet(),
) {
  val lowSpecMode: Boolean
    get() = visualPerformanceMode == AppVisualPerformanceMode.Smooth
}

data class AppPerformancePolicy(
  val lowSpecMode: Boolean,
  val visualPerformanceMode: AppVisualPerformanceMode,
  val motionEnabled: Boolean,
  val smoothScrollingEnabled: Boolean,
  val videoThumbnailWidthPx: Int,
  val videoThumbnailHeightPx: Int,
  val videoThumbnailRgb565Enabled: Boolean,
  val ownerAvatarSizePx: Int,
  val ownerAvatarRgb565Enabled: Boolean,
  val imageMemoryCacheEnabled: Boolean,
  val videoThumbnailPrefetchCount: Int,
  val focusShadowEnabled: Boolean,
  val loadMoreFocusThreshold: Int,
  val focusedCoverBlurEnabled: Boolean,
  val refinedVisualEffectsEnabled: Boolean,
  val cinematicVisualEffectsEnabled: Boolean,
  val liquidGlassCardsEnabled: Boolean,
) {
  companion object {
    val Balanced = AppPerformancePolicy(
      lowSpecMode = false,
      visualPerformanceMode = AppVisualPerformanceMode.Balanced,
      motionEnabled = true,
      smoothScrollingEnabled = true,
      videoThumbnailWidthPx = 640,
      videoThumbnailHeightPx = 360,
      videoThumbnailRgb565Enabled = false,
      ownerAvatarSizePx = 96,
      ownerAvatarRgb565Enabled = false,
      imageMemoryCacheEnabled = true,
      videoThumbnailPrefetchCount = 24,
      focusShadowEnabled = true,
      loadMoreFocusThreshold = 18,
      focusedCoverBlurEnabled = false,
      refinedVisualEffectsEnabled = true,
      cinematicVisualEffectsEnabled = false,
      liquidGlassCardsEnabled = false,
    )

    val Refined = AppPerformancePolicy(
      lowSpecMode = false,
      visualPerformanceMode = AppVisualPerformanceMode.Refined,
      motionEnabled = true,
      smoothScrollingEnabled = true,
      videoThumbnailWidthPx = 640,
      videoThumbnailHeightPx = 360,
      videoThumbnailRgb565Enabled = false,
      ownerAvatarSizePx = 96,
      ownerAvatarRgb565Enabled = false,
      imageMemoryCacheEnabled = true,
      videoThumbnailPrefetchCount = 24,
      focusShadowEnabled = true,
      loadMoreFocusThreshold = 18,
      focusedCoverBlurEnabled = true,
      refinedVisualEffectsEnabled = true,
      cinematicVisualEffectsEnabled = true,
      liquidGlassCardsEnabled = false,
    )

    val LowSpec = AppPerformancePolicy(
      lowSpecMode = true,
      visualPerformanceMode = AppVisualPerformanceMode.Smooth,
      motionEnabled = false,
      smoothScrollingEnabled = false,
      videoThumbnailWidthPx = 320,
      videoThumbnailHeightPx = 180,
      videoThumbnailRgb565Enabled = true,
      ownerAvatarSizePx = 48,
      ownerAvatarRgb565Enabled = true,
      // T-29 A1：原来关掉内存缓存，等于「预热进磁盘、滚动再解码」，每次换行都重走一遍解码。
      // 改为开启：ImageLoader 的内存缓存上限已按低端机 8%（约十几 MB）封顶，只影响封面缩略图。
      imageMemoryCacheEnabled = true,
      videoThumbnailPrefetchCount = 0,
      focusShadowEnabled = false,
      loadMoreFocusThreshold = 6,
      focusedCoverBlurEnabled = false,
      refinedVisualEffectsEnabled = false,
      cinematicVisualEffectsEnabled = false,
      liquidGlassCardsEnabled = false,
    )

    private val ConstrainedTv = Balanced.copy(
      videoThumbnailWidthPx = 480,
      videoThumbnailHeightPx = 270,
      videoThumbnailRgb565Enabled = true,
      ownerAvatarSizePx = 72,
      ownerAvatarRgb565Enabled = true,
      videoThumbnailPrefetchCount = 8,
      focusShadowEnabled = false,
      loadMoreFocusThreshold = 8,
      focusedCoverBlurEnabled = false,
      refinedVisualEffectsEnabled = false,
      cinematicVisualEffectsEnabled = false,
    )

    val Standard = Balanced

    fun fromSettings(
      settings: AppSettings,
      constrainedTvUi: Boolean = false,
    ): AppPerformancePolicy {
      if (settings.visualPerformanceMode == AppVisualPerformanceMode.Smooth) {
        return LowSpec
      }
      if (constrainedTvUi) {
        return when (settings.visualPerformanceMode) {
          AppVisualPerformanceMode.Smooth -> LowSpec
          AppVisualPerformanceMode.Balanced -> ConstrainedTv.copy(visualPerformanceMode = AppVisualPerformanceMode.Balanced)
          AppVisualPerformanceMode.Refined -> Refined.copy(liquidGlassCardsEnabled = settings.liquidGlassCardsEnabled)
        }
      }
      return when (settings.visualPerformanceMode) {
        AppVisualPerformanceMode.Smooth -> LowSpec
        AppVisualPerformanceMode.Balanced -> Balanced
        AppVisualPerformanceMode.Refined -> Refined.copy(liquidGlassCardsEnabled = settings.liquidGlassCardsEnabled)
      }
    }
  }
}
