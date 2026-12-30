package com.lantern.sms.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.lantern.sms.LanternApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        // Concatenate multipart SMS bodies sharing the same sender.
        val grouped = LinkedHashMap<String, Pair<StringBuilder, Long>>()
        for (sms in messages) {
            val sender = sms.originatingAddress?.trim().orEmpty()
            if (sender.isEmpty()) continue
            val ts = sms.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
            val entry = grouped.getOrPut(sender) { StringBuilder() to ts }
            entry.first.append(sms.messageBody.orEmpty())
        }
        if (grouped.isEmpty()) return

        val pendingResult = goAsync()
        val app = context.applicationContext as LanternApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                for ((sender, pair) in grouped) {
                    app.repository.handleIncomingSms(
                        address = sender,
                        body = pair.first.toString(),
                        timestampMs = pair.second
                    )
                }
            } catch (t: Throwable) {
                android.util.Log.e("SmsDeliverReceiver", "Failed to handle incoming SMS", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
