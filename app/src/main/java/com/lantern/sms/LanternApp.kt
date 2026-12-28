package com.lantern.sms

import android.app.Application
import android.os.Build
import android.os.Process
import com.lantern.sms.audio.LanternFeedback
import com.lantern.sms.data.local.AppPreferences
import com.lantern.sms.data.local.LanternDatabase
import com.lantern.sms.data.local.SecurePreferences
import com.lantern.sms.data.mms.MmsManager
import com.lantern.sms.data.provider.ContactResolver
import com.lantern.sms.data.provider.SmsHistoryImporter
import com.lantern.sms.data.provider.SmsProviderBridge
import com.lantern.sms.data.repository.MessagingRepository
import com.lantern.sms.diagnostics.CrashReporter
import com.lantern.sms.domain.AssistantToolExecutor
import com.lantern.sms.domain.ReminderManager
import com.lantern.sms.nativebridge.LanternNative
import com.lantern.sms.network.LlmClient
import com.lantern.sms.work.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class LanternApp : Application() {
    @Volatile
    var startupFailure: Throwable? = null
        private set

    lateinit var securePreferences: SecurePreferences
        private set
    lateinit var preferences: AppPreferences
        private set
    lateinit var database: LanternDatabase
        private set
    lateinit var contactResolver: ContactResolver
        private set
    lateinit var smsBridge: SmsProviderBridge
        private set
    lateinit var mmsManager: MmsManager
        private set
    lateinit var historyImporter: SmsHistoryImporter
        private set
    lateinit var llmClient: LlmClient
        private set
    lateinit var feedback: LanternFeedback
        private set
    lateinit var reminderManager: ReminderManager
        private set
    lateinit var repository: MessagingRepository
        private set
    lateinit var toolExecutor: AssistantToolExecutor
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Never run app initialization inside the isolated `:crash` diagnostic process,
        // otherwise a broken startup step would crash the crash reporter screen itself.
        if (isCrashProcess()) return

        CrashReporter.install(this)

        // Probe Rust native bridge status early so it always appears in reports.
        val rustActive = runCatching { LanternNative.isRustActive }.getOrDefault(false)
        CrashReporter.rustCoreStatus = if (rustActive) {
            "Loaded (Rust native liblantern_core.so)"
        } else {
            val err = runCatching { LanternNative.loadError }.getOrNull() ?: "library unavailable"
            CrashReporter.recordWarning("RustCore", "Using Kotlin fallback: $err")
            "Fallback (Kotlin): $err"
        }

        try {
            securePreferences = SecurePreferences(this)
            preferences = AppPreferences(this)
            database = LanternDatabase.getInstance(this, securePreferences)
            contactResolver = ContactResolver(this)
            smsBridge = SmsProviderBridge(this)
            mmsManager = MmsManager(this)
            historyImporter = SmsHistoryImporter(this, database, contactResolver)
            llmClient = LlmClient(securePreferences)
            feedback = LanternFeedback(this, preferences)
            reminderManager = ReminderManager(this, database)
            repository = MessagingRepository(
                context = this,
                db = database,
                preferences = preferences,
                smsBridge = smsBridge,
                mmsManager = mmsManager,
                contacts = contactResolver,
                feedback = feedback
            )
            toolExecutor = AssistantToolExecutor(database, repository, reminderManager)

            runCatching {
                NotificationHelper.ensureChannels(this)
            }.onFailure { err ->
                CrashReporter.recordWarning("Notifications", "Could not create notification channels", err)
            }

            // Seed default LLM provider profiles off the main thread after DB instance exists.
            appScope.launch {
                runCatching {
                    LanternDatabase.ensureDefaultProfilesSeeded(database)
                }.onFailure { err ->
                    CrashReporter.recordWarning("Database", "Could not seed default AI profiles", err)
                }
            }
        } catch (t: Throwable) {
            startupFailure = t
            CrashReporter.recordWarning("Startup", "Fatal error during Application.onCreate", t)
            CrashReporter.showFatalError(this, t)
        }
    }

    private fun isCrashProcess(): Boolean {
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { getProcessName() }.getOrNull()
        } else {
            runCatching {
                File("/proc/${Process.myPid()}/cmdline").readText().trim('\u0000', ' ', '\n')
            }.getOrNull()
        }
        return name?.endsWith(":crash") == true
    }
}
