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
 * Fails closed if Android Keystore-backed preferences cannot be opened. Legacy
 * unencrypted fallback values are migrated only after encrypted storage is available;
 * they are never used as a live fallback for API keys or the database passphrase.
 */
class SecurePreferences(context: Context) {
    private val appContext: Context = context.applicationContext

    @Volatile
    var isEncrypted: Boolean = false
        private set

    private val prefs: SharedPreferences = createPrefsSafely(appContext)

    private fun createPrefsSafely(context: Context): SharedPreferences {
        return try {
            createEncryptedPrefs(context).also { encrypted ->
                migrateLegacyFallbackIfPresent(context, encrypted)
                isEncrypted = true
                CrashReporter.keystoreStatus = "Encrypted (Android Keystore)"
            }
        } catch (error: Throwable) {
            isEncrypted = false
            CrashReporter.keystoreStatus = "Unavailable (secure storage locked)"
            CrashReporter.recordWarning(
                "Keystore",
                "Android Keystore encrypted preferences could not be opened. Unencrypted fallback is disabled.",
                error
            )
            throw IllegalStateException(
                "Lantern secure storage is unavailable. The app refused to open API keys or database keys from unencrypted preferences. " +
                    "Preserve this installation and do not clear app storage while recovering access.",
                error
            )
        }
    }

    /** One-time migration of the old fallback file, but only after Keystore encryption works. */
    private fun migrateLegacyFallbackIfPresent(context: Context, encrypted: SharedPreferences) {
        val legacy = context.getSharedPreferences(FALLBACK_FILE_NAME, Context.MODE_PRIVATE)
        val legacyValues = legacy.all
        if (legacyValues.isEmpty()) return

        val editor = encrypted.edit()
        val current = encrypted.all
        val currentDbKey = current[KEY_DB_PASSPHRASE] as? String
        val legacyDbKey = legacyValues[KEY_DB_PASSPHRASE] as? String
        if (currentDbKey != null && legacyDbKey != null && currentDbKey != legacyDbKey) {
            throw IllegalStateException(
                "Encrypted and legacy database keys conflict. Neither key store was overwritten or deleted."
            )
        }
        legacyValues.forEach { (key, value) ->
            if (!current.containsKey(key) && value is String) editor.putString(key, value)
        }
        if (!editor.commit()) {
            throw IllegalStateException("Could not migrate legacy secure preferences into encrypted storage.")
        }
        // Keep the old file until the encrypted copy has been committed successfully.
        val cleared = legacy.edit().clear().commit()
        if (!cleared) {
            throw IllegalStateException("Encrypted preferences were written, but the legacy plaintext key file could not be cleared.")
        }
        val legacyFile = File(context.filesDir.parent, "shared_prefs/$FALLBACK_FILE_NAME.xml")
        if (legacyFile.exists() && !legacyFile.delete()) {
            throw IllegalStateException("Encrypted preferences were written, but the legacy plaintext key file could not be erased.")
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
        val existing = prefs.getString(KEY_DB_PASSPHRASE, null)
        if (existing != null) {
            val decoded = runCatching { Base64.decode(existing, Base64.NO_WRAP) }.getOrNull()
            if (decoded == null || decoded.size != 32) {
                throw IllegalStateException("The stored database encryption key is corrupt. It was not replaced.")
            }
            return decoded
        }

        if (appContext.getDatabasePath("lantern_sms_enc.db").exists()) {
            throw IllegalStateException(
                "The encrypted database exists but its stored key is missing. A replacement key was not generated; preserve the database for recovery."
            )
        }

        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val committed = prefs.edit().putString(KEY_DB_PASSPHRASE, encoded).commit()
        if (!committed || prefs.getString(KEY_DB_PASSPHRASE, null) != encoded) {
            throw IllegalStateException("Could not durably store the database encryption key. Database creation was refused.")
        }
        return bytes
    }

    fun setApiKey(profileId: String, apiKey: String) {
        runCatching {
            if (!prefs.edit().putString("$KEY_API_PREFIX$profileId", apiKey.trim()).commit()) {
                throw IllegalStateException("Encrypted API key storage did not commit.")
            }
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
            if (!prefs.edit().remove("$KEY_API_PREFIX$profileId").commit()) {
                throw IllegalStateException("Encrypted API key deletion did not commit.")
            }
        }.onFailure { err ->
            CrashReporter.recordWarning("Keystore", "Failed deleting API key", err)
        }
    }

    fun setExtraHeadersJson(profileId: String, headersJson: String) {
        runCatching {
            if (!prefs.edit().putString("$KEY_HEADERS_PREFIX$profileId", headersJson).commit()) {
                throw IllegalStateException("Encrypted request-header storage did not commit.")
            }
        }.onFailure { err ->
            CrashReporter.recordWarning("Keystore", "Failed saving custom headers", err)
        }
    }

    fun getExtraHeadersJson(profileId: String): String {
        return runCatching {
            prefs.getString("$KEY_HEADERS_PREFIX$profileId", "{}") ?: "{}"
        }.getOrDefault("{}")
    }

    companion object {
        private const val FILE_NAME = "lantern_secure_store"
        private const val FALLBACK_FILE_NAME = "lantern_secure_fallback"
        private const val KEY_DB_PASSPHRASE = "db_passphrase_v1"
        private const val KEY_API_PREFIX = "api_key_"
        private const val KEY_HEADERS_PREFIX = "extra_headers_"
    }
}
