package com.kirin.bilitv

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kirin.bilitv.core.live.LiveDefaults
import com.kirin.bilitv.core.live.LiveLaunchClock
import com.kirin.bilitv.ui.live.LivePlayerScreen
import com.kirin.bilitv.ui.theme.BiliTvTheme

/**
 * 直播播放入口：独立 Activity，不碰侧栏结构、不碰精选页、不碰点播播放层。
 * 前台入口由直播列表显式 Intent 拉起，房间号与 qn 均来自 Intent extra。
 */
class LivePlayerActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    LiveLaunchClock.markStart()
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    WindowCompat.setDecorFitsSystemWindows(window, false)
    WindowInsetsControllerCompat(window, window.decorView).apply {
      hide(WindowInsetsCompat.Type.systemBars())
      systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }
    val roomId = intent.getStringExtra(LiveDefaults.ExtraRoomId)?.toLongOrNull()
      ?: LiveDefaults.FixedRoomId
    val qn = if (intent.hasExtra(LiveDefaults.ExtraQn)) {
      intent.getIntExtra(LiveDefaults.ExtraQn, LiveDefaults.Qn)
    } else {
      LiveDefaults.Qn
    }
    setContent {
      BiliTvTheme {
        LivePlayerScreen(
          roomId = roomId,
          requestedQn = qn,
          onExit = { finish() },
        )
      }
    }
  }
}
