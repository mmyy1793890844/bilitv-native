package com.kirin.bilitv.core.app

import android.content.Context
import com.kirin.bilitv.core.auth.AuthRepository
import com.kirin.bilitv.core.auth.TvLoginSigner
import com.kirin.bilitv.core.auth.WbiKeyRepository
import com.kirin.bilitv.core.auth.WbiSigner
import com.kirin.bilitv.core.cache.AppCacheManager
import com.kirin.bilitv.core.live.LiveRepository
import com.kirin.bilitv.core.network.BiliApiClient
import com.kirin.bilitv.core.network.BiliHttpClientFactory
import com.kirin.bilitv.core.network.VideoRepository
import com.kirin.bilitv.core.pgc.PgcRepository
import com.kirin.bilitv.core.player.CodecCapabilityProbe
import com.kirin.bilitv.core.player.DanmakuSettingsStore
import com.kirin.bilitv.core.player.PlaybackProgressStore
import com.kirin.bilitv.core.player.PlaybackRepository
import com.kirin.bilitv.core.settings.AppSettingsStore
import com.kirin.bilitv.core.social.VideoInteractionRepository
import com.kirin.bilitv.core.storage.SearchHistoryStore
import com.kirin.bilitv.core.storage.SessionStore
import com.kirin.bilitv.core.storage.WbiKeyStore
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

class AppContainer(context: Context) {
  private val appContext = context.applicationContext

  val json: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
  }

  // T-27：AppContainer 在主线程 onCreate 里构造，其余对象全部改成 lazy，
  // 谁先用谁付构造成本（appSettingsStore 保持立即构造供 warmUp 用）。
  val appSettingsStore: AppSettingsStore = AppSettingsStore(appContext)
  val appCacheManager: AppCacheManager by lazy { AppCacheManager(appContext) }
  val searchHistoryStore: SearchHistoryStore by lazy { SearchHistoryStore(appContext) }
  val sessionStore: SessionStore by lazy { SessionStore(appContext) }
  val wbiKeyStore: WbiKeyStore by lazy { WbiKeyStore(appContext) }
  val httpClientFactory: BiliHttpClientFactory by lazy { BiliHttpClientFactory() }
  val codecCapabilityProbe: CodecCapabilityProbe by lazy { CodecCapabilityProbe() }
  // T-24 C3：播放用的 OkHttp 客户端改为首次播放时才建，冷启主线程不再为它付构造成本。
  val playbackHttpClient: OkHttpClient by lazy { httpClientFactory.createPlaybackClient() }
  val apiClient: BiliApiClient by lazy {
    BiliApiClient(
      client = httpClientFactory.createApiClient(),
      json = json,
    )
  }
  val wbiSigner: WbiSigner by lazy { WbiSigner() }
  val wbiKeyRepository: WbiKeyRepository by lazy {
    WbiKeyRepository(
      apiClient = apiClient,
      keyStore = wbiKeyStore,
    )
  }
  val videoRepository: VideoRepository by lazy {
    VideoRepository(
      apiClient = apiClient,
      wbiKeyRepository = wbiKeyRepository,
      wbiSigner = wbiSigner,
      sessionStore = sessionStore,
    )
  }
  val playbackRepository: PlaybackRepository by lazy {
    PlaybackRepository(
      apiClient = apiClient,
      wbiKeyRepository = wbiKeyRepository,
      wbiSigner = wbiSigner,
      sessionStore = sessionStore,
      codecCapabilityProbe = codecCapabilityProbe,
      progressStore = PlaybackProgressStore(appContext),
    )
  }
  val danmakuSettingsStore: DanmakuSettingsStore by lazy { DanmakuSettingsStore(appContext) }
  // vc149：三连（点赞/投币/收藏）走真实账号接口，全局单例、带 aid 与默认收藏夹缓存。
  val videoInteractionRepository: VideoInteractionRepository by lazy {
    VideoInteractionRepository(
      apiClient = apiClient,
      sessionStore = sessionStore,
    )
  }
  // vc143：直播页与直播播放页共用同一个 LiveRepository（弹幕 token 需要 WBI 签名）。
  val liveRepository: LiveRepository by lazy {
    LiveRepository(
      apiClient = apiClient,
      wbiKeyRepository = wbiKeyRepository,
      wbiSigner = wbiSigner,
      sessionStore = sessionStore,
    )
  }
  val tvLoginSigner: TvLoginSigner by lazy { TvLoginSigner() }
  // vc146：动漫/影视 PGC 模块（索引 + 季详情 + 短剧 av 转换 + 漫剧搜索）。
  internal val pgcRepository: PgcRepository by lazy {
    PgcRepository(
      apiClient = apiClient,
      wbiKeyRepository = wbiKeyRepository,
      wbiSigner = wbiSigner,
      sessionStore = sessionStore,
    )
  }
  val authRepository: AuthRepository by lazy {
    AuthRepository(
      apiClient = apiClient,
      tvLoginSigner = tvLoginSigner,
      sessionStore = sessionStore,
    )
  }
}
