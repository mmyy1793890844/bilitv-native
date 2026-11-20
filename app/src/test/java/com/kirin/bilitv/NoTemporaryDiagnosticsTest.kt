package com.kirin.bilitv

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Release hygiene guard: temporary live diagnostics must never return to the production source set. */
class NoTemporaryDiagnosticsTest {
  @Test
  fun productionSourcesDoNotContainTemporaryDiagnosticHooks() {
    val sourceRoot =
      listOf(File("src/main/java"), File("app/src/main/java"))
        .firstOrNull { it.isDirectory }
        ?: error("production source directory not found")
    val banned =
      listOf(
        "live_diag_texture",
        "DiagUseTextureView",
        "DiagPlayerLogs",
        "DiagControlLogs",
        "DiagSidebarLogs",
        "DiagLiveHomeLogs",
        "DiagDanmakuLogs",
        "ExtraDiagTexture",
      )
    val hits = mutableListOf<String>()
    sourceRoot.walkTopDown()
      .filter { it.isFile && it.extension in setOf("kt", "java") }
      .forEach { file ->
        file.readLines().forEachIndexed { index, line ->
          if (banned.any(line::contains)) {
            hits += "${file.relativeTo(sourceRoot).path}:${index + 1}:$line"
          }
        }
      }
    assertTrue("temporary diagnostic hooks found:\n${hits.joinToString("\n")}", hits.isEmpty())
  }
}
