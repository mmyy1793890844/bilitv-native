package com.kirin.bilitv.core.update

import com.kirin.bilitv.core.logging.BiliLog

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException

enum class UpdateInstallOutcome { LauncherOpened, SessionSubmitted, PermissionRequired, Failed }

/**
 * 安装入口。
 *
 * 这台电视（TCL Android 14）既没有处理 `application/vnd.android.package-archive` 的安装器 Activity，
 * 也没有 `MANAGE_UNKNOWN_APP_SOURCES` 授权页，所以「拉起系统安装器」这条路在真机上是空的：
 * 唯一可靠的入口是 PackageInstaller 会话（和电视卫士装包走同一套系统安装逻辑）。
 * 因此顺序改成：能装（已授权）就先走会话 → 再兜底各个安装器入口 → 都不行才算失败。
 * 全程只用应用自己的 cache 目录，不外泄也不放宽目录权限。
 */
object UpdateInstaller {
  private const val TAG = "BiliUpdate"

  /** 常见电视/手机安装器的组件名；隐式匹配失败时按组件直达。 */
  private val INSTALLER_COMPONENTS =
    listOf(
      // Android 7+ 的公开入口是 InstallStart；PackageInstallerActivity 只在少数厂商 ROM 可直接拉起，放后面兜底。
      "com.android.packageinstaller" to "com.android.packageinstaller.InstallStart",
      "com.google.android.packageinstaller" to "com.android.packageinstaller.InstallStart",
      "com.miui.packageinstaller" to "com.miui.packageinstaller.PackageInstallerActivity",
      "com.android.packageinstaller" to "com.android.packageinstaller.PackageInstallerActivity",
      "com.google.android.packageinstaller" to "com.android.packageinstaller.PackageInstallerActivity",
    )

  fun install(activity: Activity, apk: File): UpdateInstallOutcome {
    val canInstall =
      Build.VERSION.SDK_INT < Build.VERSION_CODES.O || activity.packageManager.canRequestPackageInstalls()
    if (!canInstall && openUnknownSourceSettings(activity)) return UpdateInstallOutcome.PermissionRequired
    // 已获授权时先走会话：电视上这是唯一在真机验证过能弹安装确认的入口。
    if (canInstall && submitSession(activity, apk)) return UpdateInstallOutcome.SessionSubmitted
    val uri =
      runCatching {
          FileProvider.getUriForFile(activity, "${activity.packageName}.updates", apk)
        }
        .getOrNull()
    if (uri != null && launchInstaller(activity, uri, legacyApk(activity, apk))) {
      return UpdateInstallOutcome.LauncherOpened
    }
    if (!canInstall && submitSession(activity, apk)) return UpdateInstallOutcome.SessionSubmitted
    return UpdateInstallOutcome.Failed
  }

  private fun submitSession(activity: Activity, apk: File): Boolean =
    runCatching { UpdateInstallSession.submit(activity, apk) }
      .onFailure { BiliLog.w(TAG, "session failure=${installerError(it)}") }
      .isSuccess

  private fun openUnknownSourceSettings(activity: Activity): Boolean =
    runCatching {
        activity.startActivity(
          Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${activity.packageName}"),
          ),
        )
        true
      }
      .getOrDefault(false)

  /**
   * Android 6 只有旧式 file:// 入口；先把包复制到应用外部目录，复制完成后再暴露路径。
   * 其余版本返回 null。
   */
  private fun legacyApk(activity: Activity, apk: File): File? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) return null
    return runCatching {
      val directory = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        ?: throw IOException("外部目录不可用")
      directory.mkdirs()
      val target = File(directory, "bilitv-update.apk")
      val temporary = File(directory, "bilitv-update.apk.part")
      apk.inputStream().use { input -> temporary.outputStream().use { input.copyTo(it) } }
      if (!temporary.renameTo(target)) throw IOException("无法保存安装副本")
      target
    }.getOrNull()
  }

  @Suppress("DEPRECATION")
  private fun launchInstaller(activity: Activity, uri: Uri, legacy: File?): Boolean {
    val type = "application/vnd.android.package-archive"
    val sources = mutableListOf<Intent>()
    val uris = listOfNotNull(uri, legacy?.let(Uri::fromFile))
    for (source in uris) {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        sources += Intent(Intent.ACTION_INSTALL_PACKAGE).setDataAndType(source, type)
      }
      sources += Intent(Intent.ACTION_VIEW).setDataAndType(source, type)
      for ((pkg, cls) in INSTALLER_COMPONENTS) {
        sources += Intent(Intent.ACTION_VIEW).setClassName(pkg, cls).setDataAndType(source, type)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
          sources +=
            Intent(Intent.ACTION_INSTALL_PACKAGE).setClassName(pkg, cls).setDataAndType(source, type)
        }
      }
    }
    sources.forEachIndexed { index, candidate ->
      candidate.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      candidate.clipData = ClipData.newRawUri("更新安装包", uri)
      val result = runCatching { activity.startActivity(candidate) }
      if (result.isSuccess) return true
      // 只记入口序号与异常类别，不输出文件路径。
      BiliLog.w(TAG, "installer entry=${index + 1} failure=${installerError(result.exceptionOrNull()!!)}")
    }
    return false
  }

  internal fun installerError(error: Throwable): String = when (error) {
    is android.content.ActivityNotFoundException -> "入口不存在"
    is SecurityException -> "系统拒绝"
    else -> "调用失败"
  }
}
