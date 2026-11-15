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
 * S2 最小直播入口：独立 Activity，不碰侧栏结构、不碰精选页、不碰点播播放层。
 * 取证拉起方式：
 *   adb shell am start -n com.kirin.bilitv/.LivePlayerActivity \
 *     --es live_room_id 7734200 --ei live_qn 250
 * 默认房间固定在 [LiveDefaults.FixedRoomId]，默认档位 [LiveDefaults.Qn]（监工拍板 250）。
 * qn 只做诊断覆盖用，交付默认值不变。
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
    val diagTexture = intent.getBooleanExtra(LiveDefaults.ExtraDiagTexture, false)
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
          diagTextureView = diagTexture,
          onExit = { finish() },
        )
      }
    }
  }
}
