package com.lantern.sms.data.local

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.SecureRandom

/**
 * Hardware/Keystore-backed encrypted storage for API keys, custom request headers,
 * and the SQLCipher database passphrase. Nothing stored here is ever logged or exported.
 */
class SecurePreferences(context: Context) {
    private val prefs: SharedPreferences = createEncryptedPrefs(context.applicationContext)

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun getOrCreateDatabasePassphrase(): ByteArray {
        val existing = prefs.getString(KEY_DB_PASSPHRASE, null)
        if (!existing.isNullOrBlank()) {
            return Base64.decode(existing, Base64.NO_WRAP)
        }
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        prefs.edit().putString(KEY_DB_PASSPHRASE, Base64.encodeToString(bytes, Base64.NO_WRAP)).apply()
        return bytes
    }

    fun setApiKey(profileId: String, apiKey: String) {
        prefs.edit().putString("$KEY_API_PREFIX$profileId", apiKey.trim()).apply()
    }

    fun getApiKey(profileId: String): String {
        return prefs.getString("$KEY_API_PREFIX$profileId", "") ?: ""
    }

    fun deleteApiKey(profileId: String) {
        prefs.edit().remove("$KEY_API_PREFIX$profileId").apply()
    }

    fun setExtraHeadersJson(profileId: String, headersJson: String) {
        prefs.edit().putString("$KEY_HEADERS_PREFIX$profileId", headersJson).apply()
    }

    fun getExtraHeadersJson(profileId: String): String {
        return prefs.getString("$KEY_HEADERS_PREFIX$profileId", "{}") ?: "{}"
    }

    companion object {
        private const val FILE_NAME = "lantern_secure_store"
        private const val KEY_DB_PASSPHRASE = "db_passphrase_v1"
        private const val KEY_API_PREFIX = "api_key_"
        private const val KEY_HEADERS_PREFIX = "extra_headers_"
    }
}
