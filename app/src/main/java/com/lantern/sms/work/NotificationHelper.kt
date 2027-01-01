package com.lantern.sms.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.lantern.sms.MainActivity
import com.lantern.sms.R
import com.lantern.sms.receivers.NotificationReplyReceiver

object NotificationHelper {
    const val CHANNEL_MESSAGES = "lantern_messages"
    const val CHANNEL_AI_REPLIES = "lantern_ai_replies"
    const val CHANNEL_REMINDERS = "lantern_reminders"
    const val KEY_INLINE_REPLY = "key_inline_reply"

    fun notificationIdForThread(threadId: Long): Int {
        return ((threadId xor (threadId ushr 32)).toInt() and 0x00FFFFFF) + 100
    }

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_MESSAGES,
                context.getString(R.string.channel_messages),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_messages_desc)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AI_REPLIES,
                context.getString(R.string.channel_ai_replies),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.channel_ai_replies_desc)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_REMINDERS,
                context.getString(R.string.channel_reminders),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_reminders_desc)
            }
        )
    }

    private fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun showWaiting(context: Context, count: Int, names: String) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context, 7, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (count == 1) "Someone is waiting for a reply" else "$count people are waiting for a reply"
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(title)
            .setContentText(names)
            .setStyle(NotificationCompat.BigTextStyle().bigText(names))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(7, notification) }
    }

    fun showIncomingMessage(
        context: Context,
        threadId: Long,
        contactName: String,
        address: String,
        body: String
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_THREAD_ID, threadId)
        }
        val baseId = notificationIdForThread(threadId)
        val openPending = PendingIntent.getActivity(
            context,
            baseId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val remoteInput = RemoteInput.Builder(KEY_INLINE_REPLY)
            .setLabel("Reply to $contactName")
            .build()

        val replyIntent = Intent(context, NotificationReplyReceiver::class.java).apply {
            action = NotificationReplyReceiver.ACTION_INLINE_REPLY
            putExtra(NotificationReplyReceiver.EXTRA_THREAD_ID, threadId)
            putExtra(NotificationReplyReceiver.EXTRA_ADDRESS, address)
        }
        val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val replyPending = PendingIntent.getBroadcast(
            context,
            baseId + 0x01000000,
            replyIntent,
            replyFlags
        )

        val markReadIntent = Intent(context, NotificationReplyReceiver::class.java).apply {
            action = NotificationReplyReceiver.ACTION_MARK_READ
            putExtra(NotificationReplyReceiver.EXTRA_THREAD_ID, threadId)
        }
        val markReadPending = PendingIntent.getBroadcast(
            context,
            baseId + 0x02000000,
            markReadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification_lantern)
            .setContentTitle(contactName)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(
                NotificationCompat.Action.Builder(
                    0,
                    context.getString(R.string.reply_action_label),
                    replyPending
                ).addRemoteInput(remoteInput).build()
            )
            .addAction(0, context.getString(R.string.mark_read_label), markReadPending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(baseId, notification)
        }
    }

    fun showAiAutoReplyQueued(
        context: Context,
        threadId: Long,
        contactName: String,
        replyText: String
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val preview = replyText.take(60)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_THREAD_ID, threadId)
        }
        val aiNotifId = notificationIdForThread(threadId) + 0x03000000
        val openPending = PendingIntent.getActivity(
            context,
            aiNotifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_AI_REPLIES)
            .setSmallIcon(R.drawable.ic_notification_lantern)
            .setContentTitle("AI reply queued for $contactName")
            .setContentText("Undo is available briefly · $preview")
            .setStyle(NotificationCompat.BigTextStyle().bigText("AI reply queued for $contactName: $replyText"))
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(aiNotifId, notification)
        }
    }

    fun showReminder(context: Context, id: Int, title: String) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java)
        val reminderNotifId = (id and 0x00FFFFFF) + 0x04000000
        val openPending = PendingIntent.getActivity(
            context,
            reminderNotifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_lantern)
            .setContentTitle("Lantern Reminder")
            .setContentText(title)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(reminderNotifId, notification)
        }
    }
}
