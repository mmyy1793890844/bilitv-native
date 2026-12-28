package com.kirin.bilitv.core.settings

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.kirin.bilitv.core.i18n.ChineseTextVariant
import com.kirin.bilitv.core.model.HomeSection
import com.kirin.bilitv.core.player.PlaybackCodecPreference
import com.kirin.bilitv.core.player.PlaybackQualityPreference
import com.kirin.bilitv.core.storage.biliDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

class AppSettingsStore(private val context: Context) {
  private val defaultVisualPerformanceMode by lazy(LazyThreadSafetyMode.NONE) {
    context.defaultVisualPerformanceMode()
  }

  private val cachedSnapshot = java.util.concurrent.atomic.AtomicReference<AppSettings?>(null)

  /** 首帧同步快照：Application 启动时 warmUp() 填充，未填好前返回 null。 */
  fun cachedSnapshotOrNull(): AppSettings? = cachedSnapshot.get()

  /** 预热：把持久化设置读一次塞进内存快照，供首帧直接用（不阻塞首屏渲染）。 */
  suspend fun warmUp() {
    migrateChineseVariantIfNeeded()
    cachedSnapshot.set(settings.first())
  }

  /**
   * T-28 Z0：首帧必须拿到持久化值，否则先画默认 Pink/Balanced、读回后再变 smooth/深色=肉眼可见跳变。
   * Application 的 warmUp 是异步的，常与 Activity 首帧赛跑；这里主线程补一次同步读兜底。
   * 只有快照还没好时才真读盘（DataStore 读一个文件，几十毫秒级），之后恒走内存。
   */
  fun snapshotBlocking(): AppSettings =
    cachedSnapshot.get()
      ?: kotlinx.coroutines.runBlocking {
        migrateChineseVariantIfNeeded()
        settings.first()
      }.also { cachedSnapshot.set(it) }

  /**
   * B3/B9：旧版本可能保留了“繁体”语言设置，导致界面资源仍走 zh-rTW/rHK。
   * 只做一次迁移，把已有安装切回简体；迁移标记落盘后，用户以后主动选择繁体仍有效。
   */
  private suspend fun migrateChineseVariantIfNeeded() {
    context.biliDataStore.edit { preferences ->
      if (preferences[Keys.ChineseVariantMigrated] != true) {
        preferences[Keys.ChineseTextVariant] = ChineseTextVariant.Simplified.key
        preferences[Keys.ChineseVariantMigrated] = true
      }
    }
  }

  val settings: Flow<AppSettings> = context.biliDataStore.data.map { preferences ->
    // vc143：顶部栏固定 5 项，直播来自旧版本从未持久化过的 key，这里强制补上，
    // 避免从 vc142 升级后顶部栏少了「直播」只剩 4 项。
    val enabledSections = preferences[Keys.EnabledHomeSections]
      ?.mapNotNull(HomeSection::fromKey)
      ?.toSet()
      ?.takeIf { sections -> sections.isNotEmpty() }
      ?.plus(HomeSection.Live)
      ?: HomeSection.DefaultOrder.toSet()

    val autoConfirmOnFocus = preferences[Keys.AutoConfirmOnFocus] ?: false
    val autoRefreshOnSwitch = autoConfirmOnFocus && (preferences[Keys.AutoRefreshOnSwitch] ?: false)
    val liquidGlassCardsEnabled = supportsLiquidGlassCards() && (preferences[Keys.LiquidGlassCardsEnabled] ?: false)

    val visualPerformanceMode = preferences[Keys.VisualPerformanceMode]
      ?.let(AppVisualPerformanceMode::fromKey)
      ?: if (preferences[Keys.LowSpecMode] == true) {
        AppVisualPerformanceMode.Smooth
      } else {
        defaultVisualPerformanceMode
      }

    AppSettings(
      visualPerformanceMode = visualPerformanceMode,
      homeThemeVariant = HomeThemeVariant.fromKey(preferences[Keys.HomeThemeVariant]),
      // 只保留简体：旧版本残留的繁体偏好一律忽略，不再做简繁转换。
      chineseTextVariant = ChineseTextVariant.Simplified,
      playbackQualityPreference = PlaybackQualityPreference.fromKey(preferences[Keys.PlaybackQualityPreference]),
      playbackCodecPreference = PlaybackCodecPreference.fromKey(preferences[Keys.PlaybackCodecPreference]),
      featuredCompletionBehavior = FeaturedCompletionBehavior.fromKey(preferences[Keys.FeaturedCompletionBehavior]),
      seekPreviewSpritesEnabled = preferences[Keys.SeekPreviewSpritesEnabled] ?: true,
      airJumpAssistantEnabled = preferences[Keys.AirJumpAssistantEnabled] ?: false,
      confirmPlaybackExit = preferences[Keys.ConfirmPlaybackExit] ?: true,
      playbackAutoPlayMode = PlaybackAutoPlayMode.fromKey(preferences[Keys.PlaybackAutoPlayMode]),
      // 片尾提前提示秒数：默认 5 秒（旧版「播完确认倒计时」的 10 秒配置不再沿用，避免默认弹太早）。
      completionCountdownSeconds = (preferences[Keys.CompletionCountdownSeconds] ?: 5)
        .coerceIn(5, 15)
        .let { value -> if (value in listOf(5, 10, 15)) value else 5 },
      autoPlayNextEpisode = preferences[Keys.AutoPlayNextEpisode] ?: true,
      autoPlayRelatedVideo = preferences[Keys.AutoPlayRelatedVideo] ?: true,
      autoReturnHomeOnCompletion = preferences[Keys.AutoReturnHomeOnCompletion] ?: false,
      showClock = preferences[Keys.ShowClock] ?: true,
      showMiniProgressBar = preferences[Keys.ShowMiniProgressBar] ?: true,
      autoConfirmOnFocus = autoConfirmOnFocus,
      autoRefreshOnSwitch = autoRefreshOnSwitch,
      liquidGlassCardsEnabled = liquidGlassCardsEnabled,
      enabledHomeSections = enabledSections,
    )
  }.onEach { cachedSnapshot.set(it) }

  suspend fun setLowSpecMode(enabled: Boolean) {
    setVisualPerformanceMode(if (enabled) AppVisualPerformanceMode.Smooth else AppVisualPerformanceMode.Balanced)
  }

  suspend fun setVisualPerformanceMode(mode: AppVisualPerformanceMode) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.VisualPerformanceMode] = mode.key
      preferences[Keys.LowSpecMode] = mode == AppVisualPerformanceMode.Smooth
    }
  }

  suspend fun setHomeThemeVariant(variant: HomeThemeVariant) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.HomeThemeVariant] = variant.key
    }
  }

  suspend fun setChineseTextVariant(variant: ChineseTextVariant) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.ChineseTextVariant] = variant.key
    }
  }

  suspend fun setSeekPreviewSpritesEnabled(enabled: Boolean) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.SeekPreviewSpritesEnabled] = enabled
    }
  }

  suspend fun setPlaybackCodecPreference(preference: PlaybackCodecPreference) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.PlaybackCodecPreference] = preference.key
    }
  }

  suspend fun setPlaybackQualityPreference(preference: PlaybackQualityPreference) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.PlaybackQualityPreference] = preference.key
    }
  }

  suspend fun setAirJumpAssistantEnabled(enabled: Boolean) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.AirJumpAssistantEnabled] = enabled
    }
  }

  suspend fun setConfirmPlaybackExit(enabled: Boolean) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.ConfirmPlaybackExit] = enabled
    }
  }

  suspend fun setPlaybackAutoPlayMode(mode: PlaybackAutoPlayMode) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.PlaybackAutoPlayMode] = mode.key
      // 同步旧开关，避免降级/外部读取时语义不一致。
      preferences[Keys.AutoPlayNextEpisode] = mode != PlaybackAutoPlayMode.Stop
      preferences[Keys.AutoPlayRelatedVideo] = mode == PlaybackAutoPlayMode.Smart
    }
  }

  suspend fun setCompletionCountdownSeconds(seconds: Int) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.CompletionCountdownSeconds] = seconds.coerceIn(5, 15)
    }
  }

  suspend fun setAutoPlayNextEpisode(enabled: Boolean) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.AutoPlayNextEpisode] = enabled
    }
  }

  suspend fun setAutoPlayRelatedVideo(enabled: Boolean) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.AutoPlayRelatedVideo] = enabled
    }
  }

  suspend fun setAutoReturnHomeOnCompletion(enabled: Boolean) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.AutoReturnHomeOnCompletion] = enabled
    }
  }

  suspend fun setShowClock(enabled: Boolean) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.ShowClock] = enabled
    }
  }

  suspend fun setShowMiniProgressBar(enabled: Boolean) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.ShowMiniProgressBar] = enabled
    }
  }

  suspend fun setAutoConfirmOnFocus(enabled: Boolean) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.AutoConfirmOnFocus] = enabled
      if (!enabled) {
        preferences[Keys.AutoRefreshOnSwitch] = false
      }
    }
  }

  suspend fun setAutoRefreshOnSwitch(enabled: Boolean) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.AutoRefreshOnSwitch] = enabled && (preferences[Keys.AutoConfirmOnFocus] ?: false)
    }
  }

  suspend fun setLiquidGlassCardsEnabled(enabled: Boolean) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.LiquidGlassCardsEnabled] = enabled && supportsLiquidGlassCards()
    }
  }

  suspend fun setHomeSectionEnabled(section: HomeSection, enabled: Boolean) {
    context.biliDataStore.edit { preferences ->
      val current = preferences[Keys.EnabledHomeSections]
        ?.mapNotNull(HomeSection::fromKey)
        ?.toMutableSet()
        ?: HomeSection.DefaultOrder.toMutableSet()

      if (enabled) {
        current.add(section)
      } else if (current.size > 1) {
        current.remove(section)
      }

      preferences[Keys.EnabledHomeSections] = current.map { item -> item.key }.toSet()
    }
  }

  suspend fun setFeaturedCompletionBehavior(behavior: FeaturedCompletionBehavior) {
    context.biliDataStore.edit { preferences ->
      preferences[Keys.FeaturedCompletionBehavior] = behavior.key
    }
  }

  private object Keys {
    val LowSpecMode = booleanPreferencesKey("low_spec_mode")
    val VisualPerformanceMode = stringPreferencesKey("visual_performance_mode")
    val HomeThemeVariant = stringPreferencesKey("home_theme_variant")
    val ChineseTextVariant = stringPreferencesKey("chinese_text_variant")
    val ChineseVariantMigrated = booleanPreferencesKey("chinese_variant_migrated_v57")
    val PlaybackQualityPreference = stringPreferencesKey("playback_quality_preference")
    val PlaybackCodecPreference = stringPreferencesKey("playback_codec_preference")
    val SeekPreviewSpritesEnabled = booleanPreferencesKey("seek_preview_sprites_enabled")
    val AirJumpAssistantEnabled = booleanPreferencesKey("air_jump_assistant_enabled")
    val ConfirmPlaybackExit = booleanPreferencesKey("confirm_playback_exit")
    val AutoPlayNextEpisode = booleanPreferencesKey("auto_play_next_episode")
    val AutoPlayRelatedVideo = booleanPreferencesKey("auto_play_related_video")
    val AutoReturnHomeOnCompletion = booleanPreferencesKey("auto_return_home_on_completion")
    val PlaybackAutoPlayMode = stringPreferencesKey("playback_auto_play_mode")
    val CompletionCountdownSeconds = androidx.datastore.preferences.core.intPreferencesKey("pre_end_prompt_lead_seconds")
    val ShowClock = booleanPreferencesKey("show_clock")
    val ShowMiniProgressBar = booleanPreferencesKey("show_mini_progress_bar")
    val AutoConfirmOnFocus = booleanPreferencesKey("auto_confirm_on_focus")
    val AutoRefreshOnSwitch = booleanPreferencesKey("auto_refresh_on_switch")
    val LiquidGlassCardsEnabled = booleanPreferencesKey("liquid_glass_cards_enabled")
    val EnabledHomeSections = stringSetPreferencesKey("enabled_home_sections")
    val FeaturedCompletionBehavior = stringPreferencesKey("featured_completion_behavior")
  }
}

fun supportsLiquidGlassCards(): Boolean {
  return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
}

private fun Context.defaultVisualPerformanceMode(): AppVisualPerformanceMode {
  return DeviceCapabilityProfile.defaultVisualPerformanceMode(this)
}
