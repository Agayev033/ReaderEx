package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM secret store for API keys and tokens.
 * Secrets are never stored in Room, never hardcoded, and never written to logs.
 */
class SecureCredentialStore(context: Context) {
  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private fun getOrCreateKey(): SecretKey {
    val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val existing = keyStore.getKey(KEY_ALIAS, null)
    if (existing is SecretKey) return existing

    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
    val spec = KeyGenParameterSpec.Builder(
      KEY_ALIAS,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .build()
    generator.init(spec)
    return generator.generateKey()
  }

  fun putSecret(providerId: String, plainSecret: String) {
    val trimmed = plainSecret.trim()
    if (trimmed.isEmpty()) {
      deleteSecret(providerId)
      return
    }
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
    val iv = cipher.iv
    val ciphertext = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
    val combined = ByteArray(iv.size + ciphertext.size)
    System.arraycopy(iv, 0, combined, 0, iv.size)
    System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
    val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
    prefs.edit().putString(keyPrefix(providerId), encoded).apply()
  }

  fun getSecret(providerId: String): String? {
    val encoded = prefs.getString(keyPrefix(providerId), null) ?: return null
    return runCatching {
      val combined = Base64.decode(encoded, Base64.NO_WRAP)
      if (combined.size <= GCM_IV_LENGTH) return null
      val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
      val ciphertext = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
      String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }.getOrNull()
  }

  fun hasSecret(providerId: String): Boolean = prefs.contains(keyPrefix(providerId))

  fun deleteSecret(providerId: String) {
    prefs.edit().remove(keyPrefix(providerId)).apply()
  }

  fun redact(secret: String?): String {
    if (secret.isNullOrEmpty()) return "Not set"
    if (secret.length <= 6) return "••••••"
    return "••••" + secret.takeLast(4)
  }

  private fun keyPrefix(providerId: String) = "sec_$providerId"

  companion object {
    private const val PREFS_NAME = "open_reader_keystore_vault"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "open_reader_cred_master_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH = 12
    private const val GCM_TAG_BITS = 128
  }
}
