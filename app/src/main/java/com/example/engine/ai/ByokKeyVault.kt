package com.example.engine.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Abstraction for storing BYOK provider secrets so orchestrators and tests stay decoupled. */
interface ByokSecretStore {
    fun setKey(profileId: String, rawApiKey: String)
    fun getKey(profileId: String): String?
    fun hasKey(profileId: String): Boolean = !getKey(profileId).isNullOrBlank()
    fun deleteKey(profileId: String)
    fun maskedPreview(profileId: String): String {
        val raw = getKey(profileId).orEmpty()
        if (raw.isBlank()) return "Not set"
        return if (raw.length <= 8) "••••" else "${raw.take(4)}••••${raw.takeLast(4)}"
    }
}

/** Pure in-memory secret vault for offline JVM unit tests. */
class InMemoryByokSecretStore(initial: Map<String, String> = emptyMap()) : ByokSecretStore {
    private val map = HashMap<String, String>(initial)
    override fun setKey(profileId: String, rawApiKey: String) {
        val trimmed = rawApiKey.trim()
        if (trimmed.isEmpty()) map.remove(profileId) else map[profileId] = trimmed
    }

    override fun getKey(profileId: String): String? = map[profileId]
    override fun deleteKey(profileId: String) {
        map.remove(profileId)
    }
}

/**
 * Encrypts per-profile BYOK API keys using an Android Keystore AES-256-GCM key so raw secrets
 * never appear in `app_settings.json` or project files.
 */
class ByokKeyVault(context: Context) : ByokSecretStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun setKey(profileId: String, rawApiKey: String) {
        val trimmed = rawApiKey.trim()
        if (trimmed.isEmpty()) {
            deleteKey(profileId)
            return
        }
        val cipherTextB64 = encrypt(trimmed.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(KEY_PREFIX + profileId, cipherTextB64).apply()
    }

    override fun getKey(profileId: String): String? {
        val stored = prefs.getString(KEY_PREFIX + profileId, null) ?: return null
        return runCatching {
            val raw = decrypt(stored)
            String(raw, Charsets.UTF_8)
        }.getOrNull()
    }

    override fun deleteKey(profileId: String) {
        prefs.edit().remove(KEY_PREFIX + profileId).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private fun encrypt(plainBytes: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainBytes)
        val combined = ByteArray(1 + iv.size + encrypted.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): ByteArray {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val payload = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(payload)
    }

    companion object {
        private const val PREFS_NAME = "cweaver_byok_vault"
        private const val KEY_PREFIX = "secret_"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "cweaver_byok_vault_aes_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
