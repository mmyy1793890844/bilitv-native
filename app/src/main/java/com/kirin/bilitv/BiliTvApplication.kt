package com.kirin.bilitv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.kirin.bilitv.core.app.AppContainer
import com.kirin.bilitv.core.settings.DeviceCapabilityProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BiliTvApplication : Application(), ImageLoaderFactory {
  lateinit var appContainer: AppContainer
    private set

  private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    appContainer = AppContainer(this)
    // T-25 a：把持久化设置先读进内存快照，首帧直接用它，Tab 数与主题色不再读回后跳变。
    backgroundScope.launch { runCatching { appContainer.appSettingsStore.warmUp() } }
    // 编解码能力枚举是硬件查询，不能占用首帧；后台预热后设置页/播放只读缓存。
    backgroundScope.launch { runCatching { appContainer.codecCapabilityProbe.probe() } }
  }

  override fun newImageLoader(): ImageLoader {
    return ImageLoader.Builder(this)
      .memoryCache {
        MemoryCache.Builder(this)
          .maxSizePercent(DeviceCapabilityProfile.imageMemoryCachePercent(this))
          .build()
      }
      .diskCache {
        DiskCache.Builder()
          .directory(cacheDir.resolve(ImageDiskCacheDirectory))
          .maxSizeBytes(ImageDiskCacheMaxBytes)
          .build()
      }
      // 2GB 机的封面不需要位图复用池无限增长：给个小池子（Coil 3 的图片池按内存缓存自动管，这里显式关硬件位图）。
      // 关掉硬件位图：首页/精选要读像素做渐变与量测时不用来回拷贝，2GB 上更省内存。
      .allowHardware(false)
      .crossfade(false)
      .build()
  }

  private companion object {
    const val ImageDiskCacheDirectory = "image_cache"
    // T-27：128MB 磁盘封面缓存在 2GB 机上占得太狠，收成 48MB（封面 960x540 已够用）。
    const val ImageDiskCacheMaxBytes = 48L * 1024L * 1024L
  }
}
