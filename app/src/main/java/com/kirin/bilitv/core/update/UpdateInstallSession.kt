package com.kirin.bilitv.core.update

import com.kirin.bilitv.core.logging.BiliLog

import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import com.kirin.bilitv.R
import java.io.File

/**
 * 兜底安装：把已校验的 APK 交给系统安装会话，不依赖厂商安装器的组件名与外部文件读取权限。
 * 会话结果回到本 App 内不导出的 [UpdateInstallResultActivity]，成功时系统直接覆盖安装（进程会被替换）。
 */
internal object UpdateInstallSession {
  fun submit(context: Context, apk: File): Int {
    val installer = context.packageManager.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
    params.setAppPackageName(context.packageName)
    params.setSize(apk.length())
    val id = installer.createSession(params)
    try {
      installer.openSession(id).use { session ->
        session.openWrite("base.apk", 0, apk.length()).use { output ->
          apk.inputStream().use { it.copyTo(output) }
          session.fsync(output)
        }
        val callback = Intent(context, UpdateInstallResultActivity::class.java)
          .putExtra(PackageInstaller.EXTRA_SESSION_ID, id)
        val flags =
          PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        // 新系统只允许应用可见时委托确认页启动能力，不用于后台打扰。
        val options =
          if (Build.VERSION.SDK_INT >= 35) {
            ActivityOptions.makeBasic()
              .apply {
                setPendingIntentCreatorBackgroundActivityStartMode(
                  if (Build.VERSION.SDK_INT >= 36) {
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                  } else {
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                  },
                )
              }
              .toBundle()
          } else {
            null
          }
        val pending = PendingIntent.getActivity(context, id, callback, flags, options)
        context.getSharedPreferences(UpdateInstallSessionPrefs, 0).edit()
          .putInt(UpdateInstallSessionActiveKey, id)
          .commit()
        session.commit(pending.intentSender)
      }
      return id
    } catch (error: Exception) {
      runCatching { installer.abandonSession(id) }
      context.getSharedPreferences(UpdateInstallSessionPrefs, 0).edit()
        .remove(UpdateInstallSessionActiveKey)
        .apply()
      throw error
    }
  }

  const val UpdateInstallSessionPrefs = "update_install_session"
  const val UpdateInstallSessionActiveKey = "active"
  const val UpdateInstallSessionResultKey = "result_text"
}

/**
 * 系统安装会话的回调页。只有系统持有的显式 PendingIntent 才能进来，因此不导出。
 * 结果文案写回 SharedPreferences，下次打开更新面板时展示。
 */
class UpdateInstallResultActivity : Activity() {
  override fun onCreate(state: Bundle?) {
    super.onCreate(state)
    val preferences = getSharedPreferences(UpdateInstallSession.UpdateInstallSessionPrefs, 0)
    val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
    if (id < 0 || preferences.getInt(UpdateInstallSession.UpdateInstallSessionActiveKey, -1) != id) {
      finish()
      return
    }
    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
    if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
      val confirmation = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
      val opened = confirmation != null && runCatching { startActivity(confirmation) }.isSuccess
      if (!opened) {
        preferences.edit().remove(UpdateInstallSession.UpdateInstallSessionActiveKey).apply()
        runCatching { packageManager.packageInstaller.abandonSession(id) }
        val message = getString(R.string.update_install_session_unavailable)
        preferences.edit().putString(UpdateInstallSession.UpdateInstallSessionResultKey, message).apply()
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
      }
    } else {
      preferences.edit().remove(UpdateInstallSession.UpdateInstallSessionActiveKey).apply()
      BiliLog.i("BiliUpdate", "install session status=$status")
      if (status != PackageInstaller.STATUS_SUCCESS) {
        val message = getString(R.string.update_install_session_failed, status)
        preferences.edit().putString(UpdateInstallSession.UpdateInstallSessionResultKey, message).apply()
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
      }
    }
    finish()
  }
}
