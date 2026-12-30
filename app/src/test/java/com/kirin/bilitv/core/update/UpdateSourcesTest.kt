package com.kirin.bilitv.core.update

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateSourcesTest {
  private val testNasHost = "nas.example.test"

  @Test
  fun endpointsStayInRequiredFallbackOrderWhenNasConfigured() {
    val endpoints = UpdateEndpoints.endpoints(testNasHost)
    assertEquals(listOf("NAS 主源", "国内加速", "GitHub 备份"), endpoints.map { it.label })
    assertTrue(endpoints[0].manifestUrl.startsWith("http://$testNasHost:8899/"))
    assertTrue(endpoints[1].manifestUrl.startsWith("https://gh-proxy.com/https://github.com/"))
    assertTrue(endpoints[2].manifestUrl.startsWith("https://github.com/"))
  }

  @Test
  fun endpointsSkipNasSourceWhenNasNotConfigured() {
    val endpoints = UpdateEndpoints.endpoints("")
    assertEquals(listOf("国内加速", "GitHub 备份"), endpoints.map { it.label })
    assertTrue(endpoints.all { it.manifestUrl.startsWith("https://") })
  }

  @Test
  fun apkUrlKeepsTagAndFileNameOnEverySource() {
    val tag = "v1.0.83"
    val name = "bilitv-native-1.0.83.apk"
    val endpoints = UpdateEndpoints.endpoints(testNasHost)
    assertTrue(endpoints[0].apkUrl(tag, name).endsWith("/releases/$tag/$name"))
    assertTrue(endpoints[1].apkUrl(tag, name).startsWith("https://gh-proxy.com/"))
    assertTrue(endpoints[2].apkUrl(tag, name).startsWith("https://github.com/"))
    endpoints.forEach { assertTrue(it.apkUrl(tag, name).endsWith("$tag/$name")) }
  }

  @Test
  fun onlyConfiguredNasAddressMayUseCleartext() {
    assertTrue(UpdateEndpoints.isAllowed("http://$testNasHost:8899/bilitv/update.json".toHttpUrl(), testNasHost))
    assertFalse(UpdateEndpoints.isAllowed("http://nas.other.test:8899/bilitv/update.json".toHttpUrl(), testNasHost))
    assertFalse(UpdateEndpoints.isAllowed("http://$testNasHost:8899/bilitv/update.json".toHttpUrl(), ""))
    assertFalse(UpdateEndpoints.isAllowed("http://$testNasHost:9999/bilitv/update.json".toHttpUrl(), testNasHost))
    assertFalse(UpdateEndpoints.isAllowed("http://github.com/".toHttpUrl(), testNasHost))
    assertTrue(UpdateEndpoints.isAllowed("https://gh-proxy.com/https://github.com/x".toHttpUrl(), testNasHost))
    assertTrue(UpdateEndpoints.isAllowed("https://release-assets.githubusercontent.com/x".toHttpUrl(), testNasHost))
  }
}