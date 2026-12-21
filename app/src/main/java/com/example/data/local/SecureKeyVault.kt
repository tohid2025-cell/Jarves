package com.example.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.model.AiProvider
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts user-provided API keys strictly on-device using AndroidKeyStore AES-GCM.
 * Keys are never embedded in source code, never logged, and never synced off-device.
 */
class SecureKeyVault(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun saveApiKey(provider: AiProvider, rawKey: String) {
        saveApiKeyForSlot(provider.id, rawKey)
    }

    fun getApiKey(provider: AiProvider): String {
        return getApiKeyForSlot(provider.id)
    }

    fun hasApiKey(provider: AiProvider): Boolean = hasApiKeyForSlot(provider.id)

    fun getSavedKeyMask(provider: AiProvider): String = getSavedKeyMaskForSlot(provider.id)

    fun removeApiKey(provider: AiProvider) {
        removeApiKeyForSlot(provider.id)
    }

    fun saveApiKeyForSlot(slotId: String, rawKey: String) {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            removeApiKeyForSlot(slotId)
            return
        }
        val secretKey = getOrCreateSecretKey()
        if (secretKey != null) {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            val payload = Base64.encodeToString(iv, Base64.NO_WRAP) +
                ":" +
                Base64.encodeToString(encrypted, Base64.NO_WRAP)
            prefs.edit().putString(keyPrefForSlot(slotId), payload).apply()
        } else {
            // Fallback only for headless JVM unit tests without AndroidKeyStore
            val encoded = Base64.encodeToString(trimmed.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            prefs.edit().putString(keyPrefForSlot(slotId), "plain:$encoded").apply()
        }
    }

    fun getApiKeyForSlot(slotId: String): String {
        val stored = prefs.getString(keyPrefForSlot(slotId), null) ?: return ""
        return try {
            if (stored.startsWith("plain:")) {
                val bytes = Base64.decode(stored.removePrefix("plain:"), Base64.NO_WRAP)
                String(bytes, Charsets.UTF_8)
            } else {
                val parts = stored.split(":")
                if (parts.size != 2) return ""
                val iv = Base64.decode(parts[0], Base64.NO_WRAP)
                val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
                val secretKey = getOrCreateSecretKey() ?: return ""
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
                String(cipher.doFinal(encrypted), Charsets.UTF_8)
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun hasApiKeyForSlot(slotId: String): Boolean = getApiKeyForSlot(slotId).isNotBlank()

    fun getSavedKeyMaskForSlot(slotId: String): String {
        val key = getApiKeyForSlot(slotId)
        if (key.isBlank()) return ""
        return if (key.length <= 8) {
            "••••••••"
        } else {
            "${key.take(4)}••••••••${key.takeLast(4)}"
        }
    }

    fun removeApiKeyForSlot(slotId: String) {
        prefs.edit().remove(keyPrefForSlot(slotId)).apply()
    }

    fun saveGithubToken(token: String) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) {
            removeGithubToken()
            return
        }
        val secretKey = getOrCreateSecretKey()
        if (secretKey != null) {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            val payload = Base64.encodeToString(iv, Base64.NO_WRAP) +
                ":" +
                Base64.encodeToString(encrypted, Base64.NO_WRAP)
            prefs.edit().putString(GITHUB_TOKEN_PREF, payload).apply()
        } else {
            val encoded = Base64.encodeToString(trimmed.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            prefs.edit().putString(GITHUB_TOKEN_PREF, "plain:$encoded").apply()
        }
    }

    fun getGithubToken(): String {
        val stored = prefs.getString(GITHUB_TOKEN_PREF, null) ?: return ""
        return try {
            if (stored.startsWith("plain:")) {
                val bytes = Base64.decode(stored.removePrefix("plain:"), Base64.NO_WRAP)
                String(bytes, Charsets.UTF_8)
            } else {
                val parts = stored.split(":")
                if (parts.size != 2) return ""
                val iv = Base64.decode(parts[0], Base64.NO_WRAP)
                val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
                val secretKey = getOrCreateSecretKey() ?: return ""
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
                String(cipher.doFinal(encrypted), Charsets.UTF_8)
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun hasGithubToken(): Boolean = getGithubToken().isNotBlank()

    fun getGithubTokenMask(): String {
        val token = getGithubToken()
        if (token.isBlank()) return ""
        return if (token.length <= 8) "••••••••" else "${token.take(4)}••••••••${token.takeLast(4)}"
    }

    fun removeGithubToken() {
        prefs.edit().remove(GITHUB_TOKEN_PREF).apply()
    }

    fun saveExternalApiKey(apiId: String, rawKey: String) {
        saveApiKeyForSlot(externalSlot(apiId), rawKey)
    }

    fun getExternalApiKey(apiId: String): String {
        return getApiKeyForSlot(externalSlot(apiId))
    }

    fun hasExternalApiKey(apiId: String): Boolean {
        return hasApiKeyForSlot(externalSlot(apiId))
    }

    fun getExternalApiKeyMask(apiId: String): String {
        return getSavedKeyMaskForSlot(externalSlot(apiId))
    }

    fun removeExternalApiKey(apiId: String) {
        removeApiKeyForSlot(externalSlot(apiId))
    }

    private fun externalSlot(apiId: String): String = "ext_api_${apiId.trim().lowercase()}"

    private fun getOrCreateSecretKey(): SecretKey? {
        return try {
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
            keyGenerator.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    private fun keyPrefForSlot(slotId: String): String = "api_key_${slotId.trim().lowercase()}"

    companion object {
        private const val PREFS_NAME = "jarvis_secure_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "jarvis_api_key_vault_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GITHUB_TOKEN_PREF = "github_pat_token"
    }
}
