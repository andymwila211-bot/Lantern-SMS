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

    private fun smsManager(): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }
    }

    private fun pduCacheDir(): File = File(context.cacheDir, "mms").apply { mkdirs() }

    /**
     * Builds an `m-send-req` PDU with downscaled photo/attachment, exposes it via FileProvider,
     * and dispatches it through the system MMS API (`SmsManager.sendMultimediaMessage`).
     */
    fun sendMms(
        recipients: List<String>,
        text: String?,
        attachmentUri: Uri?,
        localMessageId: Long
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
            (localMessageId.toInt() * 17) + 3,
            Intent(context, MmsActionReceiver::class.java).apply {
                action = MmsActionReceiver.ACTION_MMS_SENT
                putExtra(MmsActionReceiver.EXTRA_LOCAL_MSG_ID, localMessageId)
                putExtra(MmsActionReceiver.EXTRA_PDU_PATH, pduFile.absolutePath)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        smsManager().sendMultimediaMessage(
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
    fun downloadMms(notification: MmsPduCodec.ParsedNotification) {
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
            notification.transactionId.hashCode(),
            Intent(context, MmsActionReceiver::class.java).apply {
                action = MmsActionReceiver.ACTION_MMS_DOWNLOADED
                putExtra(MmsActionReceiver.EXTRA_PDU_PATH, targetFile.absolutePath)
                putExtra(MmsActionReceiver.EXTRA_FALLBACK_FROM, notification.fromAddress.orEmpty())
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        smsManager().downloadMultimediaMessage(
            context,
            notification.contentLocation,
            contentUri,
            null,
            downloadedIntent
        )
    }
}
