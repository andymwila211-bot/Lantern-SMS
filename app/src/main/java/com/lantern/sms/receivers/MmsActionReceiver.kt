package com.lantern.sms.receivers

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lantern.sms.LanternApp
import com.lantern.sms.data.local.MessageStatus
import com.lantern.sms.data.mms.MmsImageProcessor
import com.lantern.sms.data.mms.MmsPduCodec
import com.lantern.sms.domain.PhoneNormalizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class MmsActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val app = context.applicationContext as LanternApp

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_MMS_SENT -> {
                        val localMsgId = intent.getLongExtra(EXTRA_LOCAL_MSG_ID, -1L)
                        val pduPath = intent.getStringExtra(EXTRA_PDU_PATH)
                        val attemptNumber = intent.getIntExtra(EXTRA_ATTEMPT_NUMBER, -1)
                        if (localMsgId > 0L) {
                            val current = app.database.messageDao().getById(localMsgId)
                            if (current == null || attemptNumber != current.dispatchAttemptNumber) {
                                if (!pduPath.isNullOrBlank()) runCatching { File(pduPath).delete() }
                                return@launch
                            }
                            if (resultCode == Activity.RESULT_OK) {
                                app.database.messageDao().markSentIfSending(localMsgId)
                                app.database.messageDao().getById(localMsgId)?.let { sent ->
                                    app.smsBridge.updateOutgoingSmsType(sent.providerMessageId, android.provider.Telephony.Sms.MESSAGE_TYPE_SENT)
                                }
                            } else {
                                app.database.messageDao().markMmsFailedForRetry(
                                    localMsgId,
                                    "MMS carrier service reported failure (code $resultCode). Check carrier/APN settings."
                                )
                            }
                        }
                        if (!pduPath.isNullOrBlank()) {
                            runCatching { File(pduPath).delete() }
                        }
                    }

                    ACTION_MMS_DOWNLOADED -> {
                        val pduPath = intent.getStringExtra(EXTRA_PDU_PATH) ?: return@launch
                        val fallbackFrom = intent.getStringExtra(EXTRA_FALLBACK_FROM).orEmpty()
                        val dedupeKey = intent.getStringExtra(EXTRA_DEDUPE_KEY)
                        val file = File(pduPath)
                        if (resultCode == Activity.RESULT_OK && file.exists()) {
                            val bytes = file.readBytes()
                            val parsed = MmsPduCodec.parseRetrieveConf(bytes)
                            val from = parsed.fromAddress?.takeIf { it.isNotBlank() }
                                ?: fallbackFrom.ifBlank { "Unknown" }

                            val text = parsed.parts
                                .filter { it.text != null }
                                .mapNotNull { it.text?.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
                                .trim()

                            val mediaPart = parsed.parts.firstOrNull {
                                it.contentType.startsWith("image/") ||
                                    (!it.contentType.startsWith("text/") &&
                                        !it.contentType.contains("smil"))
                            }

                            val savedPath = mediaPart?.let {
                                MmsImageProcessor.saveDownscaledAttachment(context, it.data, it.contentType).absolutePath
                            }

                            app.repository.handleIncomingMms(
                                address = from,
                                body = text,
                                attachmentPath = savedPath,
                                mimeType = mediaPart?.contentType,
                                timestampMs = System.currentTimeMillis(),
                                dedupeKey = dedupeKey?.let { "${PhoneNormalizer.normalize(from)}|$it" }
                            )
                        }
                        runCatching { file.delete() }
                    }
                }
            } catch (t: Throwable) {
                android.util.Log.e("MmsActionReceiver", "MMS broadcast handling failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_MMS_SENT = "com.lantern.sms.ACTION_MMS_SENT"
        const val ACTION_MMS_DOWNLOADED = "com.lantern.sms.ACTION_MMS_DOWNLOADED"
        const val EXTRA_LOCAL_MSG_ID = "extra_local_msg_id"
        const val EXTRA_ATTEMPT_NUMBER = "extra_attempt_number"
        const val EXTRA_PDU_PATH = "extra_pdu_path"
        const val EXTRA_FALLBACK_FROM = "extra_fallback_from"
        const val EXTRA_DEDUPE_KEY = "extra_dedupe_key"
    }
}
