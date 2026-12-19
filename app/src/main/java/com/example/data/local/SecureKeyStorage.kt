package com.example.data.local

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
 * Encrypts and stores the user's optional BYOK AI API keys (Gemini and custom OpenAI-compatible)
 * in a dedicated SharedPreferences file (`aklaty_secure_prefs.xml`, explicitly excluded from
 * Android cloud backup & device transfer) using an Android Keystore AES-256-GCM secret key.
 */
class SecureKeyStorage(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun readApiKey(): String = readSecret(KEY_GEMINI_API_CIPHERTEXT, KEY_TEST_FALLBACK)

    /**
     * BUG-05: returns true only when the key was really persisted (or cleared).
     * Returns false when encryption failed on a device that has AndroidKeyStore, so callers
     * can tell the user instead of pretending the key was saved.
     */
    fun saveApiKey(rawKey: String): Boolean =
        saveSecret(rawKey, KEY_GEMINI_API_CIPHERTEXT, KEY_TEST_FALLBACK)

    fun readCustomApiKey(): String =
        readSecret(KEY_CUSTOM_AI_CIPHERTEXT, KEY_CUSTOM_AI_TEST_FALLBACK)

    fun saveCustomApiKey(rawKey: String): Boolean =
        saveSecret(rawKey, KEY_CUSTOM_AI_CIPHERTEXT, KEY_CUSTOM_AI_TEST_FALLBACK)

    private fun readSecret(cipherKey: String, fallbackKey: String): String {
        val encoded = prefs.getString(cipherKey, null)
        if (!encoded.isNullOrBlank()) {
            val decrypted = decryptWithKeystore(encoded)
            if (decrypted != null) return decrypted
        }
        // Fallback used only in JVM/Robolectric unit test environments without AndroidKeyStore
        return prefs.getString(fallbackKey, "").orEmpty()
    }

    private fun saveSecret(rawKey: String, cipherKey: String, fallbackKey: String): Boolean {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            return prefs.edit()
                .remove(cipherKey)
                .remove(fallbackKey)
                .commit()
        }

        val encrypted = encryptWithKeystore(trimmed)
        return if (encrypted != null) {
            prefs.edit()
                .putString(cipherKey, encrypted)
                .remove(fallbackKey)
                .commit()
        } else if (!isKeystoreProviderAvailable()) {
            // Only permitted when AndroidKeyStore provider does not exist (e.g. local Robolectric JVM)
            prefs.edit()
                .putString(fallbackKey, trimmed)
                .remove(cipherKey)
                .commit()
        } else {
            false
        }
    }

    private fun isKeystoreProviderAvailable(): Boolean {
        return runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            true
        }.getOrDefault(false)
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encryptWithKeystore(plaintext: String): String? {
        return runCatching {
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + ciphertext.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun decryptWithKeystore(encoded: String): String? {
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 2) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (ivLen <= 0 || combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        const val PREFS_NAME = "aklaty_secure_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "aklaty_gemini_key_aes_gcm_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val KEY_GEMINI_API_CIPHERTEXT = "gemini_api_key_enc"
        private const val KEY_TEST_FALLBACK = "gemini_api_key_test_fallback"
        private const val KEY_CUSTOM_AI_CIPHERTEXT = "custom_ai_api_key_enc"
        private const val KEY_CUSTOM_AI_TEST_FALLBACK = "custom_ai_api_key_test_fallback"
    }
}
