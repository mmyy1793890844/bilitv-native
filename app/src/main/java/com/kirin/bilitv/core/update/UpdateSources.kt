package com.kirin.bilitv.core.update

import com.kirin.bilitv.BuildConfig

/**
 * 更新源分层：NAS 局域网主源（可选，本机构建配置）→ 国内加速 → GitHub 原站。
 * 三层共用同一份 update.json 协议；任一层失败都只影响本层，不会降低包校验标准。
 *
 * 公开仓库不保存家庭内网地址：NAS_HOST 由构建参数 bilitvNasHost / 环境变量 BILITV_NAS_HOST 注入，
 * 未配置时自动跳过 NAS 主源，只保留两个 HTTPS 更新源。
 */
data class UpdateEndpoint(
  val label: String,
  val manifestUrl: String,
  val apkUrl: (tag: String, fileName: String) -> String,
)

internal object UpdateEndpoints {
  /** 本机构建注入的 NAS 主机地址；公开仓库默认空。 */
  val NAS_HOST: String = BuildConfig.NAS_HOST.trim()
  const val NAS_PORT = 8899

  const val GITHUB_REPOSITORY = "mmyy1793890844/bilitv-native"
  const val GITHUB_RELEASES = "https://github.com/$GITHUB_REPOSITORY/releases"
  const val DOMESTIC_PREFIX = "https://gh-proxy.com/"

  /** 按给定 NAS 主机生成更新源顺序；主机为空时跳过 NAS 主源。 */
  fun endpoints(nasHost: String = NAS_HOST): List<UpdateEndpoint> {
    val host = nasHost.trim()
    val result = mutableListOf<UpdateEndpoint>()
    if (host.isNotEmpty()) {
      val nasRoot = "http://$host:$NAS_PORT/bilitv"
      result += UpdateEndpoint(
        label = "NAS 主源",
        manifestUrl = "$nasRoot/update.json",
        apkUrl = { tag, name -> "$nasRoot/releases/$tag/$name" },
      )
    }
    result += UpdateEndpoint(
      label = "国内加速",
      manifestUrl = "$DOMESTIC_PREFIX$GITHUB_RELEASES/latest/download/update.json",
      apkUrl = { tag, name -> "$DOMESTIC_PREFIX$GITHUB_RELEASES/download/$tag/$name" },
    )
    result += UpdateEndpoint(
      label = "GitHub 备份",
      manifestUrl = "$GITHUB_RELEASES/latest/download/update.json",
      apkUrl = { tag, name -> "$GITHUB_RELEASES/download/$tag/$name" },
    )
    return result
  }

  val all: List<UpdateEndpoint> = endpoints()

  val httpsHosts = setOf(
    "gh-proxy.com",
    "github.com",
    "release-assets.githubusercontent.com",
    "objects.githubusercontent.com",
  )

  /** 只额外放开本机构建配置的 NAS 局域网 HTTP 地址；其余下载域仍强制 HTTPS 白名单。 */
  fun isAllowed(url: okhttp3.HttpUrl, nasHost: String = NAS_HOST): Boolean {
    if (url.scheme == "http") {
      val host = nasHost.trim()
      return host.isNotEmpty() && url.host == host && url.port == NAS_PORT
    }
    return url.scheme == "https" && url.host in httpsHosts
  }
}