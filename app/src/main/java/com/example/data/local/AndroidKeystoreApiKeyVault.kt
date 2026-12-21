package com.example.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface ApiKeyVault {
    fun putKey(projectId: String, rawApiKey: String)
    fun getKey(projectId: String): String?
    fun removeKey(projectId: String)
    fun hasKey(projectId: String): Boolean
}

/**
 * Hardware/AndroidKeyStore-backed AES-256-GCM vault for operator-supplied Gemini API keys.
 * Ciphertext (IV || encrypted bytes) is stored in MODE_PRIVATE SharedPreferences;
 * plaintext keys are NEVER persisted to disk, Room, DataStore, or logs.
 */
class AndroidKeystoreApiKeyVault(context: Context) : ApiKeyVault {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    override fun putKey(projectId: String, rawApiKey: String) {
        val cleaned = rawApiKey.trim()
        require(cleaned.isNotEmpty()) { "API key must not be empty." }
        val secretKey = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(cleaned.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
        prefs.edit().putString(storageKey(projectId), encoded).apply()
    }

    @Synchronized
    override fun getKey(projectId: String): String? {
        val encoded = prefs.getString(storageKey(projectId), null) ?: return null
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        if (combined.size <= GCM_IV_LENGTH_BYTES) return null
        val iv = combined.copyOfRange(0, GCM_IV_LENGTH_BYTES)
        val ciphertext = combined.copyOfRange(GCM_IV_LENGTH_BYTES, combined.size)
        val secretKey = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        val plaintext = cipher.doFinal(ciphertext)
        return String(plaintext, StandardCharsets.UTF_8)
    }

    @Synchronized
    override fun removeKey(projectId: String) {
        prefs.edit().remove(storageKey(projectId)).apply()
    }

    override fun hasKey(projectId: String): Boolean {
        return prefs.contains(storageKey(projectId))
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun storageKey(projectId: String): String = "enc_key_$projectId"

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "amen_gemini_project_keys_v1"
        private const val PREFS_NAME = "amen_encrypted_project_keys"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val GCM_TAG_LENGTH_BITS = 128

        fun maskKeyLast4(rawKey: String): String {
            val cleaned = rawKey.trim()
            if (cleaned.length <= 4) return "••••"
            return "••••${cleaned.takeLast(4)}"
        }
    }
}
