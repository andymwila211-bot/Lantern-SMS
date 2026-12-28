package com.lantern.sms.data.local

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.lantern.sms.diagnostics.CrashReporter
import java.io.File
import java.security.SecureRandom

/**
 * Hardware/Keystore-backed encrypted storage for API keys, custom request headers,
 * and the SQLCipher database passphrase. Nothing stored here is ever logged or exported.
 *
 * Hardened against common Android Keystore / Samsung Android 11 startup failures:
 * retries once after resetting corrupt encrypted preference metadata, and if the device
 * Keystore itself is unusable, falls back to app-private SharedPreferences while
 * recording a visible warning in diagnostics instead of crashing silently on launch.
 */
class SecurePreferences(context: Context) {
    private val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences = createPrefsSafely(appContext)

    @Volatile
    var isEncrypted: Boolean = false
        private set

    private fun createPrefsSafely(context: Context): SharedPreferences {
        try {
            return createEncryptedPrefs(context).also {
                isEncrypted = true
                CrashReporter.keystoreStatus = "Encrypted (Android Keystore)"
            }
        } catch (firstError: Throwable) {
            CrashReporter.recordWarning(
                "Keystore",
                "EncryptedSharedPreferences failed on first attempt; retrying after clearing cache",
                firstError
            )
            runCatching {
                File(context.filesDir.parent, "shared_prefs/$FILE_NAME.xml").delete()
            }
        }

        try {
            return createEncryptedPrefs(context).also {
                isEncrypted = true
                CrashReporter.keystoreStatus = "Encrypted (recovered after cache reset)"
            }
        } catch (secondError: Throwable) {
            isEncrypted = false
            val reason = "${secondError::class.java.simpleName}: ${secondError.message ?: "no detail"}"
            CrashReporter.keystoreStatus = "Fallback (app-private unencrypted prefs): $reason"
            CrashReporter.recordWarning(
                "Keystore",
                "Android Keystore unavailable; using app-private fallback preferences",
                secondError
            )
            return context.getSharedPreferences(FALLBACK_FILE_NAME, Context.MODE_PRIVATE)
        }
    }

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
        val existing = runCatching { prefs.getString(KEY_DB_PASSPHRASE, null) }.getOrNull()
        if (!existing.isNullOrBlank()) {
            val decoded = runCatching { Base64.decode(existing, Base64.NO_WRAP) }.getOrNull()
            if (decoded != null && decoded.isNotEmpty()) {
                return decoded
            }
        }
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        runCatching {
            prefs.edit()
                .putString(KEY_DB_PASSPHRASE, Base64.encodeToString(bytes, Base64.NO_WRAP))
                .apply()
        }.onFailure { err ->
            CrashReporter.recordWarning("Keystore", "Could not persist DB passphrase", err)
        }
        return bytes
    }

    fun setApiKey(profileId: String, apiKey: String) {
        runCatching {
            prefs.edit().putString("$KEY_API_PREFIX$profileId", apiKey.trim()).apply()
        }.onFailure { err ->
            CrashReporter.recordWarning("Keystore", "Failed saving API key", err)
        }
    }

    fun getApiKey(profileId: String): String {
        return runCatching {
            prefs.getString("$KEY_API_PREFIX$profileId", "") ?: ""
        }.getOrDefault("")
    }

    fun deleteApiKey(profileId: String) {
        runCatching {
            prefs.edit().remove("$KEY_API_PREFIX$profileId").apply()
        }.onFailure { err ->
            CrashReporter.recordWarning("Keystore", "Failed deleting API key", err)
        }
    }

    fun setExtraHeadersJson(profileId: String, headersJson: String) {
        runCatching {
            prefs.edit().putString("$KEY_HEADERS_PREFIX$profileId", headersJson).apply()
        }.onFailure { err ->
            CrashReporter.recordWarning("Keystore", "Failed saving custom headers", err)
        }
    }

    fun getExtraHeadersJson(profileId: String): String {
        return runCatching {
            prefs.getString("$KEY_HEADERS_PREFIX$profileId", "{}") ?: "{}"
        }.getOrDefault("{}")
    }

    fun resetSecurityCache(): Boolean {
        return runCatching {
            val f1 = File(appContext.filesDir.parent, "shared_prefs/$FILE_NAME.xml").delete()
            val f2 = File(appContext.filesDir.parent, "shared_prefs/$FALLBACK_FILE_NAME.xml").delete()
            f1 || f2
        }.getOrDefault(false)
    }

    companion object {
        private const val FILE_NAME = "lantern_secure_store"
        private const val FALLBACK_FILE_NAME = "lantern_secure_fallback"
        private const val KEY_DB_PASSPHRASE = "db_passphrase_v1"
        private const val KEY_API_PREFIX = "api_key_"
        private const val KEY_HEADERS_PREFIX = "extra_headers_"
    }
}
