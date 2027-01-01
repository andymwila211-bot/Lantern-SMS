package com.lantern.sms.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lantern.sms.LanternApp
import com.lantern.sms.domain.ChatHealth
import java.util.concurrent.TimeUnit

/** Says so when a person has been left waiting more than a day. Each wait is mentioned once. */
class WaitingNudgeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as LanternApp
        val now = System.currentTimeMillis()
        val written = app.database.messageDao().getThreadIdsOwnerWroteIn().toSet()
        val overdue = app.database.conversationDao().getUnansweredConversations().filter {
            val waiting = ChatHealth.waitingMs(it, ChatHealth.isService(it, it.threadId in written), now)
            // older than a month is history, not something to nag about
            waiting != null && waiting in DAY..30 * DAY
        }
        val store = applicationContext.getSharedPreferences("waiting_nudges", Context.MODE_PRIVATE)
        val keys = overdue.map { "${it.threadId}:${it.unansweredSinceMs}" }.toSet()
        val fresh = keys - store.getStringSet("told", emptySet()).orEmpty()
        if (fresh.isNotEmpty()) {
            val names = overdue.sortedBy { it.unansweredSinceMs }.joinToString(", ") {
                "${it.displayName} (${ChatHealth.age(now - (it.unansweredSinceMs ?: now))})"
            }
            NotificationHelper.showWaiting(applicationContext, overdue.size, names)
        }
        store.edit().putStringSet("told", keys).apply()
        return Result.success()
    }

    companion object {
        private const val DAY = 86_400_000L

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "waiting_nudge",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<WaitingNudgeWorker>(6, TimeUnit.HOURS).build()
            )
        }
    }
}
