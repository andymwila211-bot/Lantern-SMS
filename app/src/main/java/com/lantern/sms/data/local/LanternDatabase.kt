package com.lantern.sms.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.lantern.sms.diagnostics.CrashReporter
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        AllowListEntity::class,
        AutoReplyLogEntity::class,
        ProviderProfileEntity::class,
        AssistantMessageEntity::class,
        ReminderEntity::class,
        ContactGroupEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class LanternDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun allowListDao(): AllowListDao
    abstract fun autoReplyLogDao(): AutoReplyLogDao
    abstract fun providerProfileDao(): ProviderProfileDao
    abstract fun assistantMessageDao(): AssistantMessageDao
    abstract fun reminderDao(): ReminderDao
    abstract fun contactGroupDao(): ContactGroupDao

    companion object {
        @Volatile
        private var INSTANCE: LanternDatabase? = null

        fun getInstance(
            context: Context,
            securePreferences: SecurePreferences? = null
        ): LanternDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(
                    context.applicationContext,
                    securePreferences
                ).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(
            context: Context,
            securePreferences: SecurePreferences?
        ): LanternDatabase {
            val cipherFactory = runCatching {
                System.loadLibrary("sqlcipher")
                val prefs = securePreferences ?: SecurePreferences(context)
                val passphraseBytes = prefs.getOrCreateDatabasePassphrase()
                SupportOpenHelperFactory(passphraseBytes)
            }.onFailure { err ->
                val reason = "${err::class.java.simpleName}: ${err.message ?: "load failed"}"
                CrashReporter.sqlCipherStatus = "Fallback (standard SQLite): $reason"
                CrashReporter.recordWarning(
                    "SQLCipher",
                    "Could not initialize encrypted database; falling back to standard SQLite",
                    err
                )
            }.getOrNull()

            if (cipherFactory != null) {
                val encryptedDb = runCatching {
                    Room.databaseBuilder(
                        context,
                        LanternDatabase::class.java,
                        "lantern_sms_enc.db"
                    )
                        .openHelperFactory(cipherFactory)
                        .fallbackToDestructiveMigrationOnDowngrade()
                        .build()
                        .also { candidate ->
                            // Force open right now so SQLCipher native errors are caught and
                            // reported cleanly instead of crashing later on the first query.
                            candidate.openHelper.writableDatabase.version
                        }
                }.onFailure { err ->
                    val reason = "${err::class.java.simpleName}: ${err.message ?: "open failed"}"
                    CrashReporter.sqlCipherStatus = "Fallback (standard SQLite): $reason"
                    CrashReporter.recordWarning(
                        "SQLCipher",
                        "Encrypted database failed to open; falling back to standard SQLite",
                        err
                    )
                }.getOrNull()

                if (encryptedDb != null) {
                    CrashReporter.sqlCipherStatus = "Enabled (SQLCipher)"
                    return encryptedDb
                }
            }

            return Room.databaseBuilder(
                context,
                LanternDatabase::class.java,
                "lantern_sms_fallback.db"
            )
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
        }

        suspend fun ensureDefaultProfilesSeeded(db: LanternDatabase) {
            if (db.providerProfileDao().getAll().isNotEmpty()) return
            db.providerProfileDao().upsert(
                ProviderProfileEntity(
                    id = "gemini-helium-default",
                    name = "Gemini Helium (General)",
                    baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
                    modelName = "gemini-helium",
                    temperature = 0.4f,
                    maxOutputTokens = 300,
                    timeoutSeconds = 25,
                    contextMessageCount = 10,
                    supportsToolCalling = true,
                    isActive = true,
                    isFallback = false
                )
            )
            db.providerProfileDao().upsert(
                ProviderProfileEntity(
                    id = "gemini-flash-lite-fast",
                    name = "Gemini 3.5 Flash Lite (Fast)",
                    baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
                    modelName = "gemini-3.5-flash-lite",
                    temperature = 0.3f,
                    maxOutputTokens = 256,
                    timeoutSeconds = 20,
                    contextMessageCount = 10,
                    supportsToolCalling = true,
                    isActive = false,
                    isFallback = true
                )
            )
            db.providerProfileDao().upsert(
                ProviderProfileEntity(
                    id = "gemini-carbon-deep",
                    name = "Gemini 4 Carbon (Deep Thinking)",
                    baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
                    modelName = "gemini-4-carbon",
                    temperature = 0.4f,
                    maxOutputTokens = 1024,
                    timeoutSeconds = 60,
                    contextMessageCount = 16,
                    supportsToolCalling = true,
                    isActive = false,
                    isFallback = false
                )
            )
            db.providerProfileDao().upsert(
                ProviderProfileEntity(
                    id = "gemini-neon-complex",
                    name = "Gemini 4 Neon (Complex Interactive)",
                    baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
                    modelName = "gemini-4-neon",
                    temperature = 0.4f,
                    maxOutputTokens = 512,
                    timeoutSeconds = 40,
                    contextMessageCount = 14,
                    supportsToolCalling = true,
                    isActive = false,
                    isFallback = false
                )
            )
        }
    }
}
