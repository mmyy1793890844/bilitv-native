package com.kirin.bilitv.core.update

/**
 * 更新源分层：NAS 局域网主源 → 国内加速 → GitHub 原站。
 * 三层共用同一份 update.json 协议；任一层失败都只影响本层，不会降低包校验标准。
 */
data class UpdateEndpoint(
  val label: String,
  val manifestUrl: String,
  val apkUrl: (tag: String, fileName: String) -> String,
)

internal object UpdateEndpoints {
  const val NAS_HOST = "192.0.2.10"
  const val NAS_PORT = 8899
  const val NAS_ROOT = "http://$NAS_HOST:$NAS_PORT/bilitv"

  const val GITHUB_REPOSITORY = "mmyy1793890844/bilitv-native"
  const val GITHUB_RELEASES = "https://github.com/$GITHUB_REPOSITORY/releases"
  const val DOMESTIC_PREFIX = "https://gh-proxy.com/"

  val all: List<UpdateEndpoint> = listOf(
    UpdateEndpoint(
      label = "NAS 主源",
      manifestUrl = "$NAS_ROOT/update.json",
      apkUrl = { tag, name -> "$NAS_ROOT/releases/$tag/$name" },
    ),
    UpdateEndpoint(
      label = "国内加速",
      manifestUrl = "$DOMESTIC_PREFIX$GITHUB_RELEASES/latest/download/update.json",
      apkUrl = { tag, name -> "$DOMESTIC_PREFIX$GITHUB_RELEASES/download/$tag/$name" },
    ),
    UpdateEndpoint(
      label = "GitHub 备份",
      manifestUrl = "$GITHUB_RELEASES/latest/download/update.json",
      apkUrl = { tag, name -> "$GITHUB_RELEASES/download/$tag/$name" },
    ),
  )

  val httpsHosts = setOf(
    "gh-proxy.com",
    "github.com",
    "release-assets.githubusercontent.com",
    "objects.githubusercontent.com",
  )

  /** 只额外放开 NAS 的固定局域网 HTTP 地址；其余下载域仍强制 HTTPS 白名单。 */
  fun isAllowed(url: okhttp3.HttpUrl): Boolean {
    if (url.scheme == "http") {
      return url.host == NAS_HOST && url.port == NAS_PORT
    }
    return url.scheme == "https" && url.host in httpsHosts
  }
}
