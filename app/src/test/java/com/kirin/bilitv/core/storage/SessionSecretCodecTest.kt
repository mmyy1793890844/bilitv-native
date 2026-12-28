package com.kirin.bilitv.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionSecretCodecTest {
  @Test
  fun encodedValueUsesPrefixAndRoundTripsThroughCipher() {
    val cipher = ReversibleCipher()

    val encoded = SessionSecretCodec.encode("SESSDATA-123", cipher)

    assertTrue(SessionSecretCodec.isEncrypted(encoded))
    assertTrue(encoded.startsWith(SessionSecretCodec.ENCRYPTED_PREFIX))
    assertFalse(encoded.contains("SESSDATA-123"))
    assertEquals(
      "SESSDATA-123",
      SessionSecretCodec.decode(encoded, legacyPlaintext = null, cipher = cipher),
    )
  }

  @Test
  fun legacyPlaintextStillReadableBeforeMigration() {
    val cipher = ReversibleCipher()

    assertEquals(
      "legacy-sessdata",
      SessionSecretCodec.decode(
        encryptedStored = null,
        legacyPlaintext = "legacy-sessdata",
        cipher = cipher,
      ),
    )
  }

  @Test
  fun brokenCiphertextFallsBackToLegacyPlaintext() {
    val cipher = object : SecretCipher {
      override fun encrypt(plaintext: String): String? = "x"
      override fun decrypt(ciphertext: String): String? = null
    }

    assertEquals(
      "legacy",
      SessionSecretCodec.decode(
        encryptedStored = SessionSecretCodec.ENCRYPTED_PREFIX + "broken",
        legacyPlaintext = "legacy",
        cipher = cipher,
      ),
    )
    assertNull(
      SessionSecretCodec.decode(
        encryptedStored = SessionSecretCodec.ENCRYPTED_PREFIX + "broken",
        legacyPlaintext = null,
        cipher = cipher,
      ),
    )
  }

  @Test
  fun encryptionFailureFallsBackToPlaintextWithoutMarkingEncrypted() {
    val unavailableCipher = object : SecretCipher {
      override fun encrypt(plaintext: String): String? = null
      override fun decrypt(ciphertext: String): String? = null
    }

    val encoded = SessionSecretCodec.encode("cookie", unavailableCipher)
    assertEquals("cookie", encoded)
    assertFalse(SessionSecretCodec.isEncrypted(encoded))
  }

  private class ReversibleCipher : SecretCipher {
    override fun encrypt(plaintext: String): String =
      plaintext.reversed().map { it.code.toString(16) }.joinToString("-")

    override fun decrypt(ciphertext: String): String =
      ciphertext.split("-").joinToString("") { it.toInt(16).toChar().toString() }.reversed()
  }
}