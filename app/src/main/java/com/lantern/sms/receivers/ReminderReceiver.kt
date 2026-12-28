package com.lantern.sms.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lantern.sms.LanternApp
import com.lantern.sms.work.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_REMINDER_ID, 0L)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Lantern Reminder"
        NotificationHelper.showReminder(context, id.toInt(), title)

        if (id > 0L) {
            val pending = goAsync()
            val app = context.applicationContext as LanternApp
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    app.database.reminderDao().markCompleted(id)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    companion object {
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_TITLE = "extra_title"
    }
}
