package com.lantern.sms.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.lantern.sms.LanternApp
import com.lantern.sms.data.mms.MmsPduCodec

class WapPushDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        val mime = intent.type ?: return
        if (!mime.equals("application/vnd.wap.mms-message", ignoreCase = true)) return

        val pduData = intent.getByteArrayExtra("data") ?: return
        val notification = MmsPduCodec.parseNotificationInd(pduData) ?: return

        val app = context.applicationContext as LanternApp
        runCatching {
            app.mmsManager.downloadMms(notification)
        }
    }
}
