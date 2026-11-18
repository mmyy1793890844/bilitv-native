package com.kirin.bilitv.core.update

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/**
 * BT-UPDATE-01：内建自动更新。
 *
 * 协议沿用红果短剧 TV 那套已经在真机跑通的 `update.json`（UTF-8 无 BOM）：
 * ```
 * {"schema":1,"packageName":"com.kirin.bilitv","versionCode":156,"versionName":"1.0.56",
 *  "minSdk":23,"tag":"v1.0.56","notes":"...","apk":{"name":"...apk","size":N,"sha256":"..."}}
 * ```
 * 更新源只托管 APK 与 update.json，不放源码；下载地址由 tag + 文件名拼出，服务端可直接重定向。
 */
data class AppUpdate(
  val versionCode: Long,
  val versionName: String,
  val minSdk: Int,
  val tag: String,
  val fileName: String,
  val size: Long,
  val sha256: String,
  val notes: String,
) {
  fun newerThan(installedVersionCode: Long, sdk: Int): Boolean =
    versionCode > installedVersionCode && minSdk <= sdk

  val downloadUrl: String
    get() = "$RELEASES/download/$tag/$fileName"

  companion object {
    /** 更新源仓库：公开仓库，只托管 APK + update.json。 */
    const val REPOSITORY = "mmyy1793890844/bilitv-native"
    const val RELEASES = "https://github.com/$REPOSITORY/releases"
    const val MANIFEST_URL = "$RELEASES/latest/download/update.json"
    const val PACKAGE_NAME = "com.kirin.bilitv"
    const val MAX_APK_BYTES = 128L * 1024 * 1024
    private const val MAX_NOTES_CHARS = 1500

    /** 严格解析：任何字段异常都直接判为「更新信息格式不正确」，不进入下载。 */
    fun parse(json: String): AppUpdate {
      val root = JSONObject(json)
      require(root.optInt("schema", -1) == 1) { "更新信息 schema 不匹配" }
      require(root.optString("packageName") == PACKAGE_NAME) { "更新信息包名不匹配" }
      val apk = root.optJSONObject("apk") ?: throw IllegalArgumentException("更新信息缺少 apk 字段")
      val update = AppUpdate(
        versionCode = root.getLong("versionCode"),
        versionName = root.getString("versionName"),
        minSdk = root.optInt("minSdk", 23),
        tag = root.getString("tag"),
        fileName = apk.getString("name"),
        size = apk.getLong("size"),
        sha256 = apk.getString("sha256").lowercase(),
        notes = root.optString("notes").take(MAX_NOTES_CHARS),
      )
      require(update.versionCode in 1..Int.MAX_VALUE.toLong()) { "版本号不合法" }
      require(update.minSdk in 21..100) { "最低系统版本不合法" }
      require(update.versionName.matches(Regex("[0-9][0-9A-Za-z.+-]{0,63}"))) { "版本名不合法" }
      require(update.tag.matches(Regex("[0-9A-Za-z][0-9A-Za-z._+-]{0,80}"))) { "标签不合法" }
      require(update.fileName.matches(Regex("[0-9A-Za-z][0-9A-Za-z._+-]{0,120}\\.apk"))) { "安装包文件名不合法" }
      require(update.size in 1..MAX_APK_BYTES) { "安装包大小不合法" }
      require(update.sha256.matches(Regex("[0-9a-f]{64}"))) { "安装包校验值不合法" }
      return update
    }
  }
}

/** 分类型错误，界面据此给可读文案；不把异常正文直接抛给用户。 */
enum class UpdateError { Network, Http, Checksum, Metadata, Package, Installer }

class UpdateException(val kind: UpdateError, message: String) : IOException(message)

/** 下载与校验共用同一份流式实现：长度上限 + 逐块写 + 完成后整文件 SHA-256 复核。 */
object UpdateFiles {
  fun verify(file: File, update: AppUpdate): Boolean {
    if (!file.isFile || file.length() != update.size) return false
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
      val buffer = ByteArray(BUFFER_BYTES)
      while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        digest.update(buffer, 0, read)
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) } == update.sha256
  }

  fun receive(input: InputStream, destination: File, update: AppUpdate, progress: (Int) -> Unit = {}) {
    val partial = File(destination.parentFile, destination.name + ".part")
    destination.parentFile?.mkdirs()
    try {
      partial.outputStream().use { output ->
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0L
        var lastPercent = -1
        while (true) {
          if (Thread.currentThread().isInterrupted) throw UpdateException(UpdateError.Network, "下载已取消")
          val read = input.read(buffer)
          if (read < 0) break
          total += read
          if (total > update.size) throw UpdateException(UpdateError.Checksum, "安装包长度异常")
          output.write(buffer, 0, read)
          val percent = (total * 100 / update.size).toInt()
          if (percent != lastPercent) {
            lastPercent = percent
            progress(percent)
          }
        }
        output.fd.sync()
      }
      if (!verify(partial, update)) throw UpdateException(UpdateError.Checksum, "安装包校验未通过")
      if (!partial.renameTo(destination)) throw UpdateException(UpdateError.Network, "无法保存安装包")
    } finally {
      partial.delete()
    }
  }

  private const val BUFFER_BYTES = 32768
}
