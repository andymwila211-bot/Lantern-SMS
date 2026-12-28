package com.lantern.sms.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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

        fun getInstance(context: Context): LanternDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): LanternDatabase {
            // Load SQLCipher native library and use a Keystore-backed passphrase.
            System.loadLibrary("sqlcipher")
            val securePrefs = SecurePreferences(context)
            val passphraseBytes = securePrefs.getOrCreateDatabasePassphrase()
            val factory = SupportOpenHelperFactory(passphraseBytes)

            lateinit var db: LanternDatabase
            db = Room.databaseBuilder(context, LanternDatabase::class.java, "lantern_sms_enc.db")
                .openHelperFactory(factory)
                .addCallback(object : Callback() {
                    override fun onCreate(sqliteDb: SupportSQLiteDatabase) {
                        super.onCreate(sqliteDb)
                        CoroutineScope(Dispatchers.IO).launch {
                            seedDefaultProfiles(db)
                        }
                    }
                })
                .build()
            return db
        }

        private suspend fun seedDefaultProfiles(db: LanternDatabase) {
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
