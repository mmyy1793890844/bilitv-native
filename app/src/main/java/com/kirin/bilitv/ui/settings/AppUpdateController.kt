package com.kirin.bilitv.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kirin.bilitv.BuildConfig
import com.kirin.bilitv.core.update.AppUpdate
import com.kirin.bilitv.core.update.AppUpdateRepository
import com.kirin.bilitv.core.update.AppUpdateSource
import com.kirin.bilitv.core.update.UpdateError
import com.kirin.bilitv.core.update.UpdateException
import com.kirin.bilitv.core.update.UpdateInstallOutcome
import com.kirin.bilitv.core.update.UpdateInstaller
import com.kirin.bilitv.core.update.UpdatePackageVerifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** 更新面板对外暴露的阶段；文案由界面按 strings.xml 组装，控制器只给状态。 */
enum class AppUpdateStage {
  Idle,
  Checking,
  UpToDate,
  UnsupportedBySdk,
  Available,
  Downloading,
  Ready,
  Installing,
  LauncherOpened,
  SessionSubmitted,
  PermissionRequired,
  Error,
}

/**
 * 内建更新控制器。只负责「检查 → 下载 → 校验 → 交给系统安装」这条链路，
 * 不在首页冷启路径上做任何同步网络等待（只有设置页里显式触发才会发起请求）。
 */
class AppUpdateController(private val context: Context) {
  /** 设置页用的是按语言包出来的 ContextWrapper，不是 Activity 本身，必须顺着 baseContext 找真正的宿主。 */
  private val hostActivity: Activity? = context.findHostActivity()
  private val source: AppUpdateSource = AppUpdateRepository()
  private val apkFile = File(context.cacheDir, UpdateApkRelativePath)
  private var job: Job? = null
  private var pendingUpdate: AppUpdate? = null

  val currentVersionName: String = BuildConfig.VERSION_NAME
  val currentVersionCode: Long = BuildConfig.VERSION_CODE.toLong()

  var stage by mutableStateOf(AppUpdateStage.Idle)
    private set
  var error by mutableStateOf<UpdateError?>(null)
    private set
  var progress by mutableIntStateOf(0)
    private set
  var remoteVersionName by mutableStateOf("")
    private set
  var remoteNotes by mutableStateOf("")
    private set
  var remoteSizeBytes by mutableLongStateOf(0L)
    private set
  var sourceReport by mutableStateOf("")
    private set

  val isBusy: Boolean
    get() = stage == AppUpdateStage.Checking ||
      stage == AppUpdateStage.Downloading ||
      stage == AppUpdateStage.Installing

  val canInstall: Boolean
    get() = stage == AppUpdateStage.Ready ||
      stage == AppUpdateStage.LauncherOpened ||
      stage == AppUpdateStage.PermissionRequired

  /** 设置页行尾的值：当前版本，下载完成后换成新版本号。 */
  val rowValueVersion: String
    get() = remoteVersionName.takeIf { stage == AppUpdateStage.Ready } ?: currentVersionName

  fun check(scope: CoroutineScope) {
    if (isBusy) return
    error = null
    sourceReport = ""
    stage = AppUpdateStage.Checking
    job = scope.launch {
      try {
        val latest = withContext(Dispatchers.IO) { source.latest() }
        sourceReport = source.sourceReport
        if (!latest.newerThan(currentVersionCode, android.os.Build.VERSION.SDK_INT)) {
          pendingUpdate = null
          stage = if (latest.versionCode > currentVersionCode) {
            AppUpdateStage.UnsupportedBySdk
          } else {
            AppUpdateStage.UpToDate
          }
          return@launch
        }
        pendingUpdate = latest
        remoteVersionName = latest.versionName
        remoteNotes = latest.notes
        remoteSizeBytes = latest.size
        stage = AppUpdateStage.Available
        // 命中新版就直接接着下，用户只需要按一次「安装」。
        download(scope)
      } catch (throwable: Throwable) {
        fail(throwable)
      }
    }
  }

  fun download(scope: CoroutineScope) {
    val update = pendingUpdate ?: return
    if (stage == AppUpdateStage.Downloading || stage == AppUpdateStage.Installing) return
    stage = AppUpdateStage.Downloading
    progress = 0
    job = scope.launch {
      val channel = Channel<Int>(Channel.CONFLATED)
      val worker = launch(Dispatchers.IO) {
        runCatching { source.download(update, apkFile) { channel.trySend(it) } }
          .onSuccess { channel.close() }
          .onFailure { channel.close(it) }
      }
      try {
        for (percent in channel) {
          progress = percent
        }
        worker.join()
        sourceReport = source.sourceReport
        stage = AppUpdateStage.Ready
      } catch (throwable: Throwable) {
        fail(throwable)
      }
    }
  }

  fun install(scope: CoroutineScope) {
    val update = pendingUpdate ?: return
    val activity = hostActivity
    if (activity == null) {
      error = UpdateError.Installer
      stage = AppUpdateStage.Error
      return
    }
    if (stage == AppUpdateStage.Downloading || stage == AppUpdateStage.Checking) return
    stage = AppUpdateStage.Installing
    scope.launch {
      try {
        withContext(Dispatchers.IO) {
          UpdatePackageVerifier.validate(activity, apkFile, update, currentVersionCode)
        }
        when (UpdateInstaller.install(activity, apkFile)) {
          UpdateInstallOutcome.LauncherOpened -> stage = AppUpdateStage.LauncherOpened
          UpdateInstallOutcome.SessionSubmitted -> stage = AppUpdateStage.SessionSubmitted
          UpdateInstallOutcome.PermissionRequired -> stage = AppUpdateStage.PermissionRequired
          UpdateInstallOutcome.Failed -> {
            error = UpdateError.Installer
            stage = AppUpdateStage.Error
          }
        }
      } catch (throwable: Throwable) {
        fail(throwable)
      }
    }
  }

  fun cancel() {
    job?.cancel()
    job = null
    source.cancel()
    if (isBusy) stage = AppUpdateStage.Idle
  }

  fun close() {
    cancel()
    source.close()
  }

  private fun fail(throwable: Throwable) {
    sourceReport = source.sourceReport
    error = (throwable as? UpdateException)?.kind
      ?: if (throwable is IOException) UpdateError.Network else UpdateError.Metadata
    stage = AppUpdateStage.Error
  }

  private companion object {
    const val UpdateApkRelativePath = "updates/bilitv-update.apk"
  }
}

/** 顺着 ContextWrapper 链找宿主 Activity；找不到返回 null。 */
internal fun Context.findHostActivity(): Activity? {
  var current: Context? = this
  var guard = 0
  while (current != null && guard < 8) {
    if (current is Activity) return current
    current = (current as? ContextWrapper)?.baseContext
    guard++
  }
  return null
}
