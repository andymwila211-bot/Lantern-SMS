package com.lantern.sms.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lantern.sms.LanternApp
import com.lantern.sms.work.AutoReplyScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Ensures pending auto-reply timers are intact after reboot or app upgrade.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val pending = goAsync()
        val app = context.applicationContext as LanternApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = app.preferences.state.value
                if (!prefs.masterAutoReplyEnabled) return@launch
                val pendingConvs = app.database.conversationDao().getPendingAutoReplies()
                val delayMs = prefs.autoReplyDelayMinutes.coerceAtLeast(1) * 60_000L
                val now = System.currentTimeMillis()
                for (conv in pendingConvs) {
                    val since = conv.unansweredSinceMs ?: continue
                    val remainingMin = (((since + delayMs) - now) / 60_000L).toInt().coerceAtLeast(1)
                    AutoReplyScheduler.scheduleIfNotPending(context, conv.threadId, remainingMin)
                }
            } catch (t: Throwable) {
                android.util.Log.e("BootReceiver", "Failed to restore pending auto-replies", t)
            } finally {
                pending.finish()
            }
        }
    }
}
