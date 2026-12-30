package com.lantern.sms.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.lantern.sms.LanternApp
import com.lantern.sms.data.local.MessageSource
import com.lantern.sms.work.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val threadId = intent.getLongExtra(EXTRA_THREAD_ID, -1L)
        if (threadId <= 0L) return

        val pending = goAsync()
        val app = context.applicationContext as LanternApp

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_INLINE_REPLY -> {
                        val replyText = RemoteInput.getResultsFromIntent(intent)
                            ?.getCharSequence(NotificationHelper.KEY_INLINE_REPLY)
                            ?.toString()
                            ?.trim()
                            .orEmpty()
                        val address = intent.getStringExtra(EXTRA_ADDRESS).orEmpty()
                        if (replyText.isNotEmpty() && address.isNotEmpty()) {
                            app.repository.sendSms(address, replyText, source = MessageSource.MANUAL)
                            NotificationManagerCompat.from(context).cancel(
                                NotificationHelper.notificationIdForThread(threadId)
                            )
                        }
                    }

                    ACTION_MARK_READ -> {
                        app.repository.markConversationRead(threadId)
                        NotificationManagerCompat.from(context).cancel(
                            NotificationHelper.notificationIdForThread(threadId)
                        )
                    }
                }
            } catch (t: Throwable) {
                android.util.Log.e("NotificationReply", "Notification action failed", t)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_INLINE_REPLY = "com.lantern.sms.ACTION_INLINE_REPLY"
        const val ACTION_MARK_READ = "com.lantern.sms.ACTION_MARK_READ"
        const val EXTRA_THREAD_ID = "extra_thread_id"
        const val EXTRA_ADDRESS = "extra_address"
    }
}
