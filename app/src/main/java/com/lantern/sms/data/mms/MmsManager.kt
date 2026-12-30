package com.lantern.sms.data.mms

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.FileProvider
import com.lantern.sms.receivers.MmsActionReceiver
import java.io.File
import java.io.FileOutputStream

class MmsManager(private val context: Context) {

    private fun smsManager(subscriptionId: Int?): SmsManager {
        require(subscriptionId != null && subscriptionId != android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            "No default SMS SIM is selected. Choose a default SMS subscription before sending MMS."
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requireNotNull(context.getSystemService(SmsManager::class.java)) {
                "Android SMS service is unavailable on this device."
            }.createForSubscriptionId(subscriptionId)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
        }
    }

    private fun pduCacheDir(): File = File(context.cacheDir, "mms").apply { mkdirs() }

    private fun requestCodeFor(key: String): Int = (key.hashCode() and 0x3FFFFFFF) + 1000

    /**
     * Builds an `m-send-req` PDU with downscaled photo/attachment, exposes it via FileProvider,
     * and dispatches it through the system MMS API (`SmsManager.sendMultimediaMessage`).
     */
    fun sendMms(
        recipients: List<String>,
        text: String?,
        attachmentUri: Uri?,
        localMessageId: Long,
        subscriptionId: Int?,
        attemptNumber: Int
    ): Result<String?> = runCatching {
        var attachmentBytes: ByteArray? = null
        var attachmentMime: String? = null
        var savedLocalPath: String? = null

        if (attachmentUri != null) {
            val mime = context.contentResolver.getType(attachmentUri) ?: "image/jpeg"
            if (mime.startsWith("image/")) {
                val compressed = MmsImageProcessor.compressForMmsSend(context, attachmentUri)
                if (compressed != null) {
                    attachmentBytes = compressed.first
                    attachmentMime = compressed.second
                    savedLocalPath = MmsImageProcessor.saveDownscaledAttachment(
                        context, compressed.first, compressed.second
                    ).absolutePath
                }
            } else {
                // Non-image attachments capped at 260 KB for carrier limits
                val raw = context.contentResolver.openInputStream(attachmentUri)?.use { it.readBytes() }
                if (raw != null && raw.size <= 260_000) {
                    attachmentBytes = raw
                    attachmentMime = mime
                    savedLocalPath = MmsImageProcessor.saveDownscaledAttachment(context, raw, mime).absolutePath
                }
            }
        }

        val pdu = MmsPduCodec.encodeSendReq(
            recipients = recipients,
            text = text,
            attachmentBytes = attachmentBytes,
            attachmentMimeType = attachmentMime
        )

        val pduFile = File(pduCacheDir(), "send_${localMessageId}_${System.currentTimeMillis()}.pdu")
        FileOutputStream(pduFile).use { it.write(pdu) }

        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pduFile
        )

        // Grant read permission to system MMS service
        context.grantUriPermission(
            "com.android.mms.service",
            contentUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )

        val sentIntent = PendingIntent.getBroadcast(
            context,
            requestCodeFor("mms_sent_${localMessageId}_$attemptNumber"),
            Intent(context, MmsActionReceiver::class.java).apply {
                action = MmsActionReceiver.ACTION_MMS_SENT
                putExtra(MmsActionReceiver.EXTRA_LOCAL_MSG_ID, localMessageId)
                putExtra(MmsActionReceiver.EXTRA_ATTEMPT_NUMBER, attemptNumber)
                putExtra(MmsActionReceiver.EXTRA_PDU_PATH, pduFile.absolutePath)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        smsManager(subscriptionId).sendMultimediaMessage(
            context,
            contentUri,
            null,
            null,
            sentIntent
        )
        savedLocalPath
    }

    /**
     * Initiates real carrier MMS download through `SmsManager.downloadMultimediaMessage`.
     */
    fun downloadMms(notification: MmsPduCodec.ParsedNotification, subscriptionId: Int?) {
        val targetFile = File(pduCacheDir(), "dl_${System.currentTimeMillis()}.pdu")
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            targetFile
        )
        context.grantUriPermission(
            "com.android.mms.service",
            contentUri,
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        val downloadedIntent = PendingIntent.getBroadcast(
            context,
            requestCodeFor("mms_dl_${notification.transactionId}"),
            Intent(context, MmsActionReceiver::class.java).apply {
                action = MmsActionReceiver.ACTION_MMS_DOWNLOADED
                putExtra(MmsActionReceiver.EXTRA_PDU_PATH, targetFile.absolutePath)
                putExtra(MmsActionReceiver.EXTRA_FALLBACK_FROM, notification.fromAddress.orEmpty())
                putExtra(
                    MmsActionReceiver.EXTRA_DEDUPE_KEY,
                    notification.contentLocation.ifBlank { notification.transactionId }
                )
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        smsManager(subscriptionId).downloadMultimediaMessage(
            context,
            notification.contentLocation,
            contentUri,
            null,
            downloadedIntent
        )
    }
}
