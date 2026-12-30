package com.lantern.sms.services

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.telephony.TelephonyManager
import com.lantern.sms.LanternApp
import com.lantern.sms.data.local.MessageSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Required service for Default SMS App qualification (`RESPOND_VIA_MESSAGE`).
 */
class HeadlessSmsSendService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == TelephonyManager.ACTION_RESPOND_VIA_MESSAGE) {
            val uri = intent.data
            val recipient = uri?.schemeSpecificPart?.substringBefore('?')?.trim().orEmpty()
            val message = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            if (recipient.isNotEmpty() && message.isNotEmpty()) {
                val app = applicationContext as LanternApp
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        app.repository.sendSms(recipient, message, source = MessageSource.MANUAL)
                    } catch (t: Throwable) {
                        android.util.Log.e("HeadlessSmsSend", "Headless SMS send failed", t)
                    } finally {
                        stopSelf(startId)
                    }
                }
                return START_NOT_STICKY
            }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
