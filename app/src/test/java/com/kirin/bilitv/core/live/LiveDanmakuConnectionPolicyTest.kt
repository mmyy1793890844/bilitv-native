package com.kirin.bilitv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveDanmakuConnectionPolicyTest {
  @Test
  fun fallbackUsesWssThenWsForEveryHostAndTerminates() {
    val policy = LiveDanmakuRetryPolicy(listOf("host-a", "host-b"))
    val visited = mutableListOf<String>()
    var target = policy.initialTarget()
    var terminal = false

    while (target != null) {
      visited += "${target.hostIndex}:${if (target.usePlain) "ws" else "wss"}"
      val next = policy.nextAfterFailure(target)
      if (next == null) terminal = true
      target = next
    }

    assertEquals(listOf("0:wss", "0:ws", "1:wss", "1:ws"), visited)
    assertTrue(terminal)
  }

  @Test
  fun emptyOrDuplicateHostsHaveBoundedFallback() {
    assertNull(LiveDanmakuRetryPolicy(listOf("", " ")).initialTarget())

    val policy = LiveDanmakuRetryPolicy(listOf("host-a", "host-a", ""))
    val secure = policy.initialTarget()!!
    val plain = policy.nextAfterFailure(secure)!!
    assertEquals("host-a", plain.host)
    assertTrue(plain.usePlain)
    assertNull(policy.nextAfterFailure(plain))
  }

  @Test
  fun newGenerationInvalidatesOldSocketAndRetryCallbacks() {
    val generation = LiveDanmakuGeneration()
    val oldSocket = generation.next()
    assertTrue(generation.isCurrent(oldSocket))

    val newSocket = generation.next()

    assertFalse(generation.isCurrent(oldSocket))
    assertTrue(generation.isCurrent(newSocket))
    assertFalse(generation.isCurrent(generation.token() - 1))
  }
}
