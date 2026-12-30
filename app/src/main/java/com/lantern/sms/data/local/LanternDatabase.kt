package com.lantern.sms.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.lantern.sms.diagnostics.CrashReporter
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        ConversationDraftEntity::class,
        SmsSendPartEntity::class,
        AllowListEntity::class,
        AutoReplyLogEntity::class,
        ProviderProfileEntity::class,
        AssistantMessageEntity::class,
        ReminderEntity::class,
        ContactGroupEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class LanternDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun smsSendPartDao(): SmsSendPartDao
    abstract fun conversationDraftDao(): ConversationDraftDao
    abstract fun allowListDao(): AllowListDao
    abstract fun autoReplyLogDao(): AutoReplyLogDao
    abstract fun providerProfileDao(): ProviderProfileDao
    abstract fun assistantMessageDao(): AssistantMessageDao
    abstract fun reminderDao(): ReminderDao
    abstract fun contactGroupDao(): ContactGroupDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE messages ADD COLUMN dispatchState INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE messages ADD COLUMN dispatchAttemptAtMs INTEGER")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS sms_send_parts (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "messageId INTEGER NOT NULL, partIndex INTEGER NOT NULL, " +
                        "sentState INTEGER NOT NULL, deliveredState INTEGER NOT NULL, errorDetail TEXT)"
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_sms_send_parts_messageId_partIndex " +
                        "ON sms_send_parts(messageId, partIndex)"
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS conversation_drafts (" +
                        "threadId INTEGER NOT NULL PRIMARY KEY, body TEXT NOT NULL, updatedAtMs INTEGER NOT NULL)"
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE messages ADD COLUMN smsSubscriptionId INTEGER")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE messages ADD COLUMN dedupeKey TEXT")
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_messages_dedupeKey ON messages(dedupeKey)")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE messages ADD COLUMN dispatchAttemptNumber INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE messages ADD COLUMN retryNotBeforeMs INTEGER")
            }
        }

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
            val prefs = securePreferences ?: SecurePreferences(context)
            val cipherFactory = try {
                System.loadLibrary("sqlcipher")
                val passphraseBytes = prefs.getOrCreateDatabasePassphrase()
                SupportOpenHelperFactory(passphraseBytes)
            } catch (err: Throwable) {
                val reason = "${err::class.java.simpleName}: ${err.message ?: "initialization failed"}"
                CrashReporter.sqlCipherStatus = "Unavailable (database locked)"
                CrashReporter.recordWarning(
                    "SQLCipher",
                    "Encrypted database could not be initialized. Plaintext fallback is disabled.",
                    err
                )
                throw IllegalStateException(
                    "Lantern cannot safely open its encrypted database. No unencrypted fallback was opened. " +
                        "Resolve the encryption/key problem before using the app. ($reason)",
                    err
                )
            }

            return try {
                Room.databaseBuilder(
                    context,
                    LanternDatabase::class.java,
                    "lantern_sms_enc.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                    .openHelperFactory(cipherFactory)
                    .build()
                    .also { candidate ->
                        // Force native open now so a wrong key or missing native library is
                        // surfaced at startup, never deferred until an arbitrary first query.
                        candidate.openHelper.writableDatabase.version
                        CrashReporter.sqlCipherStatus = "Enabled (SQLCipher)"
                    }
            } catch (err: Throwable) {
                val reason = "${err::class.java.simpleName}: ${err.message ?: "open failed"}"
                CrashReporter.sqlCipherStatus = "Unavailable (database locked)"
                CrashReporter.recordWarning(
                    "SQLCipher",
                    "Encrypted database failed to open. Plaintext fallback is disabled.",
                    err
                )
                throw IllegalStateException(
                    "Lantern's encrypted database could not be opened. The app has refused to downgrade to plaintext storage. " +
                        "Restore the correct encryption key or use the documented recovery process. ($reason)",
                    err
                )
            }
        }

        /**
         * Seeded IDs were checked against Google's published Gemini model lifecycle list
         * on 2026-12-29. Account, region, endpoint and billing access still require a live test.
         */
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
