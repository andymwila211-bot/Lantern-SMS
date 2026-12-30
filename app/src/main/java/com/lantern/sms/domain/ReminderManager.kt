package com.lantern.sms.domain

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.lantern.sms.data.local.LanternDatabase
import com.lantern.sms.data.local.ReminderEntity
import com.lantern.sms.receivers.ReminderReceiver

class ReminderManager(
    private val context: Context,
    private val db: LanternDatabase
) {
    suspend fun scheduleReminder(title: String, minutesFromNow: Int, threadId: Long? = null): Long {
        val triggerAt = System.currentTimeMillis() + minutesFromNow.coerceIn(1, 43_200) * 60_000L
        val id = db.reminderDao().insert(
            ReminderEntity(
                title = title.trim(),
                threadId = threadId,
                triggerAtMs = triggerAt
            )
        )

        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_REMINDER_ID, id)
            putExtra(ReminderReceiver.EXTRA_TITLE, title.trim())
        }
        val requestCode = ((id xor (id ushr 32)).toInt() and 0x00FFFFFF) + 0x04000000
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        runCatching {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
        return triggerAt
    }
}
