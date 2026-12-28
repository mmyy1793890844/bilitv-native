package com.kirin.bilitv.core.storage

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

data class UserSession(
  val sessData: String? = null,
  val biliJct: String? = null,
  val buvid3: String? = null,
  val buvid4: String? = null,
  val mid: Long? = null,
  val face: String? = null,
  val uname: String? = null,
  val isVip: Boolean = false,
) {
  val isLoggedIn: Boolean
    get() = !sessData.isNullOrBlank()
}

/**
 * 登录会话存储。
 *
 * 自本轮工程化起，SESSDATA / bili_jct / buvid3 / buvid4 通过 Android Keystore AES-GCM
 * 加密后写入 `*_enc_v1` key；旧的明文 key 仅作只读兼容，并在启动后台任务中迁移后删除。
 * 对上层暴露的属性与 Flow 保持不变，调用方不需要感知加密细节。
 */
class SessionStore internal constructor(
  private val context: Context,
  private val secretCipher: SecretCipher,
) {
  constructor(context: Context) : this(context, AndroidKeystoreSecretCipher())

  private val migrationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val migrationStarted = AtomicBoolean(false)

  init {
    scheduleLegacyMigration()
  }

  val session: Flow<UserSession> = context.biliDataStore.data.map { preferences ->
    UserSession(
      sessData = readSecret(preferences, Keys.SessDataEncrypted, Keys.SessData),
      biliJct = readSecret(preferences, Keys.BiliJctEncrypted, Keys.BiliJct),
      buvid3 = readSecret(preferences, Keys.Buvid3Encrypted, Keys.Buvid3),
      buvid4 = readSecret(preferences, Keys.Buvid4Encrypted, Keys.Buvid4),
      mid = preferences[Keys.Mid],
      face = preferences[Keys.Face],
      uname = preferences[Keys.Uname],
      isVip = preferences[Keys.IsVip] ?: false,
    )
  }

  val sessData: Flow<String?> = context.biliDataStore.data.map { preferences ->
    readSecret(preferences, Keys.SessDataEncrypted, Keys.SessData)
  }

  val biliJct: Flow<String?> = context.biliDataStore.data.map { preferences ->
    readSecret(preferences, Keys.BiliJctEncrypted, Keys.BiliJct)
  }

  val buvid3: Flow<String?> = context.biliDataStore.data.map { preferences ->
    readSecret(preferences, Keys.Buvid3Encrypted, Keys.Buvid3)
  }

  val buvid4: Flow<String?> = context.biliDataStore.data.map { preferences ->
    readSecret(preferences, Keys.Buvid4Encrypted, Keys.Buvid4)
  }

  suspend fun saveSession(sessData: String?, biliJct: String?) {
    context.biliDataStore.edit { preferences ->
      preferences.writeSecret(Keys.SessDataEncrypted, Keys.SessData, sessData)
      preferences.writeSecret(Keys.BiliJctEncrypted, Keys.BiliJct, biliJct)
    }
  }

  suspend fun saveDeviceCookies(buvid3: String?, buvid4: String?) {
    context.biliDataStore.edit { preferences ->
      preferences.writeSecret(Keys.Buvid3Encrypted, Keys.Buvid3, buvid3)
      preferences.writeSecret(Keys.Buvid4Encrypted, Keys.Buvid4, buvid4)
    }
  }

  suspend fun saveUserProfile(mid: Long?, face: String?, uname: String?, isVip: Boolean) {
    context.biliDataStore.edit { preferences ->
      if (mid == null || mid <= 0L) {
        preferences.remove(Keys.Mid)
      } else {
        preferences[Keys.Mid] = mid
      }

      if (face.isNullOrBlank()) {
        preferences.remove(Keys.Face)
      } else {
        preferences[Keys.Face] = face
      }

      if (uname.isNullOrBlank()) {
        preferences.remove(Keys.Uname)
      } else {
        preferences[Keys.Uname] = uname
      }

      preferences[Keys.IsVip] = isVip
    }
  }

  suspend fun clearSession() {
    context.biliDataStore.edit { preferences ->
      preferences.remove(Keys.SessDataEncrypted)
      preferences.remove(Keys.SessData)
      preferences.remove(Keys.BiliJctEncrypted)
      preferences.remove(Keys.BiliJct)
      preferences.remove(Keys.Buvid3Encrypted)
      preferences.remove(Keys.Buvid3)
      preferences.remove(Keys.Buvid4Encrypted)
      preferences.remove(Keys.Buvid4)
      preferences.remove(Keys.Mid)
      preferences.remove(Keys.Face)
      preferences.remove(Keys.Uname)
      preferences.remove(Keys.IsVip)
    }
  }

  private fun scheduleLegacyMigration() {
    if (!migrationStarted.compareAndSet(false, true)) return
    migrationScope.launch {
      runCatching {
        context.biliDataStore.edit { preferences ->
          migrateLegacySecret(preferences, Keys.SessDataEncrypted, Keys.SessData)
          migrateLegacySecret(preferences, Keys.BiliJctEncrypted, Keys.BiliJct)
          migrateLegacySecret(preferences, Keys.Buvid3Encrypted, Keys.Buvid3)
          migrateLegacySecret(preferences, Keys.Buvid4Encrypted, Keys.Buvid4)
        }
      }
    }
  }

  private fun migrateLegacySecret(
    preferences: MutablePreferences,
    encryptedKey: Preferences.Key<String>,
    legacyKey: Preferences.Key<String>,
  ) {
    val legacyValue = preferences[legacyKey]
    if (legacyValue.isNullOrBlank()) {
      if (legacyValue != null) preferences.remove(legacyKey)
      return
    }
    val encoded = SessionSecretCodec.encode(legacyValue, secretCipher)
    if (SessionSecretCodec.isEncrypted(encoded)) {
      preferences[encryptedKey] = encoded
      preferences.remove(legacyKey)
    }
  }

  private fun readSecret(
    preferences: Preferences,
    encryptedKey: Preferences.Key<String>,
    legacyKey: Preferences.Key<String>,
  ): String? {
    return SessionSecretCodec.decode(
      encryptedStored = preferences[encryptedKey],
      legacyPlaintext = preferences[legacyKey],
      cipher = secretCipher,
    )
  }

  private fun MutablePreferences.writeSecret(
    encryptedKey: Preferences.Key<String>,
    legacyKey: Preferences.Key<String>,
    value: String?,
  ) {
    if (value.isNullOrBlank()) {
      remove(encryptedKey)
      remove(legacyKey)
      return
    }
    val encoded = SessionSecretCodec.encode(value, secretCipher)
    if (SessionSecretCodec.isEncrypted(encoded)) {
      this[encryptedKey] = encoded
      remove(legacyKey)
    } else {
      // Keystore 不可用时保留可用性：退回明文存储，下次启动可重试迁移。
      remove(encryptedKey)
      this[legacyKey] = value
    }
  }

  private object Keys {
    val SessDataEncrypted = stringPreferencesKey("sessdata_enc_v1")
    val BiliJctEncrypted = stringPreferencesKey("bili_jct_enc_v1")
    val Buvid3Encrypted = stringPreferencesKey("buvid3_enc_v1")
    val Buvid4Encrypted = stringPreferencesKey("buvid4_enc_v1")
    val SessData = stringPreferencesKey("sessdata")
    val BiliJct = stringPreferencesKey("bili_jct")
    val Buvid3 = stringPreferencesKey("buvid3")
    val Buvid4 = stringPreferencesKey("buvid4")
    val Mid = longPreferencesKey("mid")
    val Face = stringPreferencesKey("face")
    val Uname = stringPreferencesKey("uname")
    val IsVip = booleanPreferencesKey("is_vip")
  }
}