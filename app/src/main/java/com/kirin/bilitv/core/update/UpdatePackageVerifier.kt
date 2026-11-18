package com.kirin.bilitv.core.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File

/**
 * 安装前的最后一道闸：SHA-256 + 包名/版本/最低系统 + 与已装版本签名一致。
 * 任何一条不满足都不进入安装入口，界面提示「已阻止安装」。
 */
internal object UpdatePackageVerifier {
  @Suppress("DEPRECATION")
  fun validate(context: Context, apk: File, update: AppUpdate, installedVersionCode: Long) {
    if (!UpdateFiles.verify(apk, update)) {
      throw UpdateException(UpdateError.Checksum, "安装包校验未通过")
    }
    val pm = context.packageManager
    val flags = signatureFlags()
    val candidate = pm.getPackageArchiveInfo(apk.path, flags)
      ?: throw UpdateException(UpdateError.Package, "安装包无法识别")
    val installed = pm.getPackageInfo(context.packageName, flags)
    val candidateVersion =
      if (Build.VERSION.SDK_INT >= 28) candidate.longVersionCode else candidate.versionCode.toLong()
    // 部分 ROM 的 getPackageArchiveInfo 不回填 applicationInfo，取不到就不拿 minSdk 卡安装。
    val candidateMinSdk = candidate.applicationInfo?.minSdkVersion
    val mismatched =
      candidate.packageName != AppUpdate.PACKAGE_NAME ||
        candidateVersion != update.versionCode ||
        candidate.versionName != update.versionName ||
        candidateVersion <= installedVersionCode ||
        (Build.VERSION.SDK_INT >= 24 && candidateMinSdk != null && candidateMinSdk != update.minSdk)
    if (mismatched) {
      throw UpdateException(UpdateError.Package, "新版包名或版本不匹配")
    }
    verifySignatures(installed, candidate)
  }

  private fun signatureFlags(): Int =
    PackageManager.GET_SIGNATURES or
      (if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0)

  @Suppress("DEPRECATION")
  private fun signers(info: PackageInfo): Set<String> {
    val modern = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else null
    // 电视 ROM 常只填旧签名字段；但新字段有值时必须用它，不能用旧字段兜底放过被换签名的包。
    val certificates = modern?.takeIf { it.isNotEmpty() } ?: info.signatures
    return certificates?.map { it.toCharsString() }?.toSet().orEmpty()
  }

  private fun verifySignatures(installed: PackageInfo, candidate: PackageInfo) {
    val current = signers(installed)
    val downloaded = signers(candidate)
    if (current.isEmpty() || downloaded.isEmpty()) {
      throw UpdateException(UpdateError.Package, "无法读取安装包签名")
    }
    if (current != downloaded) {
      throw UpdateException(UpdateError.Package, "新版签名不匹配")
    }
  }
}
