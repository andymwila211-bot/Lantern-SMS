package com.lantern.sms.work

import android.content.Context
import android.provider.Telephony
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lantern.sms.LanternApp
import com.lantern.sms.data.local.MessageStatus
import java.util.concurrent.TimeUnit

/** Repairs missing SMS Provider mirrors from the encrypted local source of truth. */
class SmsProviderReconciliationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as LanternApp
        return try {
            app.database.messageDao().getIncomingSmsMissingProviderIds().forEach { message ->
                val providerId = app.smsBridge.insertIncomingSms(message.address, message.body, message.timestampMs)
                if (providerId != null) app.database.messageDao().updateProviderMessageId(message.id, providerId)
            }
            app.database.messageDao().getOutgoingSmsMissingProviderIds().forEach { message ->
                val providerId = app.smsBridge.insertOutgoingSms(message.address, message.body, message.timestampMs)
                app.database.messageDao().updateProviderMessageId(message.id, providerId)
                val providerType = when (message.status) {
                    MessageStatus.SENT, MessageStatus.DELIVERED, MessageStatus.DELIVERY_FAILED -> Telephony.Sms.MESSAGE_TYPE_SENT
                    MessageStatus.FAILED -> Telephony.Sms.MESSAGE_TYPE_FAILED
                    else -> Telephony.Sms.MESSAGE_TYPE_OUTBOX
                }
                app.smsBridge.updateOutgoingSmsType(providerId, providerType)
            }
            Result.success()
        } catch (error: SecurityException) {
            // Missing default-SMS/provider permission is not a transient carrier error.
            Result.failure()
        } catch (_: Throwable) {
            Result.retry()
        }
    }
}

object SmsProviderReconciliationScheduler {
    private const val NAME = "sms-provider-reconciliation"
    fun ensureScheduled(context: Context) {
        val request = PeriodicWorkRequestBuilder<SmsProviderReconciliationWorker>(6, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
