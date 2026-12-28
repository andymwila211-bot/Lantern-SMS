package com.lantern.sms

import android.app.Application
import com.lantern.sms.audio.LanternFeedback
import com.lantern.sms.data.local.AppPreferences
import com.lantern.sms.data.local.LanternDatabase
import com.lantern.sms.data.local.SecurePreferences
import com.lantern.sms.data.mms.MmsManager
import com.lantern.sms.data.provider.ContactResolver
import com.lantern.sms.data.provider.SmsHistoryImporter
import com.lantern.sms.data.provider.SmsProviderBridge
import com.lantern.sms.data.repository.MessagingRepository
import com.lantern.sms.domain.AssistantToolExecutor
import com.lantern.sms.domain.ReminderManager
import com.lantern.sms.network.LlmClient
import com.lantern.sms.work.NotificationHelper

class LanternApp : Application() {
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

    override fun onCreate() {
        super.onCreate()
        securePreferences = SecurePreferences(this)
        preferences = AppPreferences(this)
        database = LanternDatabase.getInstance(this)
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
        NotificationHelper.ensureChannels(this)
    }
}
