package com.kirin.bilitv.core.update

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateSourcesTest {
  @Test
  fun endpointsStayInRequiredFallbackOrder() {
    assertEquals(listOf("NAS 主源", "国内加速", "GitHub 备份"), UpdateEndpoints.all.map { it.label })
    assertTrue(UpdateEndpoints.all[0].manifestUrl.startsWith("http://192.0.2.10:8899/"))
    assertTrue(UpdateEndpoints.all[1].manifestUrl.startsWith("https://gh-proxy.com/https://github.com/"))
    assertTrue(UpdateEndpoints.all[2].manifestUrl.startsWith("https://github.com/"))
  }

  @Test
  fun apkUrlKeepsTagAndFileNameOnEverySource() {
    val tag = "v1.0.83"
    val name = "bilitv-native-1.0.83.apk"
    assertTrue(UpdateEndpoints.all[0].apkUrl(tag, name).endsWith("/releases/$tag/$name"))
    assertTrue(UpdateEndpoints.all[1].apkUrl(tag, name).startsWith("https://gh-proxy.com/"))
    assertTrue(UpdateEndpoints.all[2].apkUrl(tag, name).startsWith("https://github.com/"))
    UpdateEndpoints.all.forEach { assertTrue(it.apkUrl(tag, name).endsWith("$tag/$name")) }
  }

  @Test
  fun onlyFixedNasAddressMayUseCleartext() {
    assertTrue(UpdateEndpoints.isAllowed("http://192.0.2.10:8899/bilitv/update.json".toHttpUrl()))
    assertFalse(UpdateEndpoints.isAllowed("http://192.0.2.11:8899/bilitv/update.json".toHttpUrl()))
    assertFalse(UpdateEndpoints.isAllowed("http://github.com/".toHttpUrl()))
    assertTrue(UpdateEndpoints.isAllowed("https://gh-proxy.com/https://github.com/x".toHttpUrl()))
    assertTrue(UpdateEndpoints.isAllowed("https://release-assets.githubusercontent.com/x".toHttpUrl()))
  }
}
