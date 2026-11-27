package com.example.nova.core.security

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

/**
 * Encrypted local vault backed by Android Keystore AES-256-GCM.
 * Excluded from plain-text cloud/device backups via backup_rules.xml & data_extraction_rules.xml.
 */
class SecureVault(
    context: Context,
    private val crypto: KeystoreCryptoManager = KeystoreCryptoManager()
) {
    private val prefs: SharedPreferences = context.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun getOrCreateDeviceId(): String {
        val existing = getEncryptedString(KEY_DEVICE_ID)
        if (existing.isNotBlank()) return existing
        val generated = UUID.randomUUID().toString()
        putEncryptedString(KEY_DEVICE_ID, generated)
        return generated
    }

    fun saveCustomGeminiApiKey(apiKey: String) {
        if (apiKey.isBlank()) {
            prefs.edit().remove(KEY_CUSTOM_GEMINI_API).apply()
        } else {
            putEncryptedString(KEY_CUSTOM_GEMINI_API, apiKey.trim())
        }
    }

    fun getCustomGeminiApiKey(): String = getEncryptedString(KEY_CUSTOM_GEMINI_API)

    fun hasCustomGeminiApiKey(): Boolean = getCustomGeminiApiKey().isNotBlank()

    fun wipeAllSecrets() {
        val deviceId = getOrCreateDeviceId()
        prefs.edit().clear().apply()
        putEncryptedString(KEY_DEVICE_ID, deviceId)
    }

    private fun putEncryptedString(key: String, value: String) {
        prefs.edit().putString(key, crypto.encrypt(value)).apply()
    }

    private fun getEncryptedString(key: String): String {
        val stored = prefs.getString(key, null) ?: return ""
        return crypto.decrypt(stored)
    }

    companion object {
        private const val PREFS_NAME = "nova_secure_vault"
        private const val KEY_CUSTOM_GEMINI_API = "enc_custom_gemini_api"
        private const val KEY_DEVICE_ID = "enc_device_id"
    }
}
