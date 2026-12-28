package com.kirin.bilitv.core.storage

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** 敏感会话字段的最小加解密接口，便于 SessionStore 在 JVM 单测里替换实现。 */
internal interface SecretCipher {
  fun encrypt(plaintext: String): String?
  fun decrypt(ciphertext: String): String?
}

/**
 * 使用 Android Keystore 中不可导出的 AES-256-GCM 密钥加密会话敏感字段。
 * 密文格式：Base64(12 字节随机 IV + GCM 密文与 16 字节 tag)。
 */
internal class AndroidKeystoreSecretCipher(
  private val alias: String = DEFAULT_ALIAS,
) : SecretCipher {
  override fun encrypt(plaintext: String): String? = runCatching {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, loadOrCreateKey())
    val iv = cipher.iv
    val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
    Base64.encodeToString(iv + ciphertext, Base64.NO_WRAP)
  }.getOrNull()

  override fun decrypt(ciphertext: String): String? = runCatching {
    val payload = Base64.decode(ciphertext, Base64.NO_WRAP)
    if (payload.size <= IV_BYTES) return null
    val iv = payload.copyOfRange(0, IV_BYTES)
    val encrypted = payload.copyOfRange(IV_BYTES, payload.size)
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, loadOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
    String(cipher.doFinal(encrypted), Charsets.UTF_8)
  }.getOrNull()

  private fun loadOrCreateKey(): SecretKey {
    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    generator.init(
      KeyGenParameterSpec.Builder(
        alias,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
      )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setRandomizedEncryptionRequired(true)
        .build(),
    )
    return generator.generateKey()
  }

  private companion object {
    const val DEFAULT_ALIAS = "bilitv_session_secret_v1"
    const val ANDROID_KEYSTORE = "AndroidKeyStore"
    const val TRANSFORMATION = "AES/GCM/NoPadding"
    const val IV_BYTES = 12
    const val TAG_BITS = 128
  }
}

/**
 * 会话字段的落盘格式与旧明文兼容策略：
 * - 新格式带 `enc:v1:` 前缀，内容为 Keystore 密文；
 * - 读到旧的明文 DataStore key 时继续可读，随后迁移任务会加密写入新 key 并删除旧 key；
 * - 设备 Keystore 异常导致加密失败时退回旧明文 key，保证登录态绝不丢失；
 * - 密文损坏且存在旧明文时回退旧明文，否则视为未登录，不让应用崩溃。
 */
internal object SessionSecretCodec {
  const val ENCRYPTED_PREFIX = "enc:v1:"

  fun encode(plaintext: String, cipher: SecretCipher): String {
    val encrypted = cipher.encrypt(plaintext) ?: return plaintext
    return ENCRYPTED_PREFIX + encrypted
  }

  fun isEncrypted(stored: String?): Boolean =
    stored != null && stored.startsWith(ENCRYPTED_PREFIX)

  fun decode(
    encryptedStored: String?,
    legacyPlaintext: String?,
    cipher: SecretCipher,
  ): String? {
    if (isEncrypted(encryptedStored)) {
      val decrypted = cipher.decrypt(encryptedStored!!.removePrefix(ENCRYPTED_PREFIX))
      if (!decrypted.isNullOrBlank()) return decrypted
    } else if (!encryptedStored.isNullOrBlank()) {
      // 兼容未来/手工写入的未加前缀值，避免直接丢弃。
      return encryptedStored
    }
    return legacyPlaintext?.takeIf { it.isNotBlank() }
  }
}