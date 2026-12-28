package com.kirin.bilitv

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import com.kirin.bilitv.core.app.AppBackgroundRelease
import com.kirin.bilitv.ui.shell.BiliTvApp
import com.kirin.bilitv.ui.theme.BiliTvTheme

class MainActivity : ComponentActivity() {
  private var immersiveAppliedKey: String? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureImmersiveWindow()
    val appContainer = (application as BiliTvApplication).appContainer
    // T-28 Z0：首帧前把持久化设置塞进内存快照，主题色/效果档位一次到位，不再读回后跳变。
    appContainer.appSettingsStore.snapshotBlocking()
    setContent {
      // 1.3.30：关闭系统内容捕获（小T助手等读取屏幕文本的通道），焦点移动时不再构建/上报 ContentCapture 事件树。
      val rootView = LocalView.current
      DisposableEffect(rootView) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          rootView.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        }
        onDispose {}
      }
      BiliTvTheme {
        BiliTvApp(
          videoRepository = appContainer.videoRepository,
          playbackRepository = appContainer.playbackRepository,
          videoInteractionRepository = appContainer.videoInteractionRepository,
          danmakuSettingsStore = appContainer.danmakuSettingsStore,
          playbackHttpClient = appContainer.playbackHttpClient,
          codecCapabilityProbe = appContainer.codecCapabilityProbe,
          authRepository = appContainer.authRepository,
          appSettingsStore = appContainer.appSettingsStore,
          appCacheManager = appContainer.appCacheManager,
          searchHistoryStore = appContainer.searchHistoryStore,
          sessionStore = appContainer.sessionStore,
        )
      }
    }
  }

  override fun onResume() {
    super.onResume()
    configureImmersiveWindow()
  }

  // T-30：回桌面/退后台时回收空闲播放器与封面位图缓存；有播放任务时内部直接跳过，不打断播放。
  // FIX-BG-PAUSE：但「不打断播放」不等于「留在后台继续播」——切到别的应用后视频必须停。
  // 先暂停所有正在播的，再走原来的回收流程（回收只看真空闲的，暂停后的播放器 state=READY 不会被收）。
  override fun onStop() {
    super.onStop()
    if (isChangingConfigurations) return
    AppBackgroundRelease.markForeground(false)
    runCatching { AppBackgroundRelease.pauseForBackground() }
    runCatching { AppBackgroundRelease.releaseOnBackground(applicationContext) }
  }

  // FIX-BG-PAUSE：回前台把上一步因退后台暂停的播放器恢复；用户自己按的暂停不在恢复之列。
  override fun onStart() {
    super.onStart()
    AppBackgroundRelease.markForeground(true)
    runCatching { AppBackgroundRelease.resumeFromBackground() }
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) {
      configureImmersiveWindow()
    }
  }

  @Suppress("DEPRECATION")
  private fun configureImmersiveWindow() {
    // T-27：上中下三处都调，原来 onCreate/onResume/onWindowFocus 各跑一遍 = 每轮多次 window Binder 写。
    // 状态没变就直接返回（分辨率/系统栏可见性变了才重配）。
    val key = "${window.decorView.width}x${window.decorView.height}"
    if (immersiveAppliedKey == key) return
    immersiveAppliedKey = key
    WindowCompat.setDecorFitsSystemWindows(window, false)
    window.statusBarColor = Color.TRANSPARENT
    window.navigationBarColor = Color.TRANSPARENT
    window.decorView.systemUiVisibility =
      View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
        View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
        View.SYSTEM_UI_FLAG_FULLSCREEN
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      window.attributes = window.attributes.apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
      }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      window.isStatusBarContrastEnforced = false
      window.isNavigationBarContrastEnforced = false
    }
    WindowCompat.getInsetsController(window, window.decorView).apply {
      systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      hide(WindowInsetsCompat.Type.systemBars())
    }
  }
}

