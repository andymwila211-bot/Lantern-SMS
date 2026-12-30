package com.lantern.sms.data.mms

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Compact, dependency-free OMA/WAP MMS binary PDU encoder and decoder.
 * Supports building valid `m-send-req` PDUs (multipart/related with SMIL + text + image/attachment)
 * and parsing incoming `m-notification-ind` and `m-retrieve-conf` PDUs.
 */
object MmsPduCodec {
    private const val HEADER_MESSAGE_TYPE = 0x8C
    private const val HEADER_TRANSACTION_ID = 0x98
    private const val HEADER_MMS_VERSION = 0x8D
    private const val HEADER_FROM = 0x89
    private const val HEADER_TO = 0x97
    private const val HEADER_CONTENT_TYPE = 0x84
    private const val HEADER_CONTENT_LOCATION = 0x83
    private const val HEADER_DATE = 0x85

    const val TYPE_SEND_REQ = 0x80
    const val TYPE_NOTIFICATION_IND = 0x82
    const val TYPE_RETRIEVE_CONF = 0x84

    data class ParsedNotification(
        val transactionId: String,
        val contentLocation: String,
        val fromAddress: String?
    )

    data class ParsedPart(
        val contentType: String,
        val data: ByteArray,
        val text: String? = null
    )

    data class ParsedRetrieveConf(
        val fromAddress: String?,
        val parts: List<ParsedPart>
    )

    /** Encodes a real MMS `m-send-req` PDU ready for SmsManager.sendMultimediaMessage. */
    fun encodeSendReq(
        recipients: List<String>,
        text: String?,
        attachmentBytes: ByteArray?,
        attachmentMimeType: String?,
        transactionId: String = "lantern_${System.currentTimeMillis()}"
    ): ByteArray {
        val out = ByteArrayOutputStream(4096)

        // X-Mms-Message-Type: m-send-req
        out.write(HEADER_MESSAGE_TYPE)
        out.write(TYPE_SEND_REQ)

        // X-Mms-Transaction-ID
        out.write(HEADER_TRANSACTION_ID)
        writeTextString(out, transactionId)

        // X-Mms-MMS-Version: 1.2 (0x92 = 0x80 | (1 << 4) | 2)
        out.write(HEADER_MMS_VERSION)
        out.write(0x92)

        // Date (seconds)
        out.write(HEADER_DATE)
        writeLongInteger(out, System.currentTimeMillis() / 1000L)

        // From: insert-address-token (0x81)
        out.write(HEADER_FROM)
        out.write(0x01)
        out.write(0x81)

        // To recipients
        for (addr in recipients) {
            val formatted = if (addr.contains('/')) addr else "$addr/TYPE=PLMN"
            out.write(HEADER_TO)
            writeTextString(out, formatted)
        }

        // Content-Type: application/vnd.wap.multipart.related
        out.write(HEADER_CONTENT_TYPE)
        val ctHeader = "application/vnd.wap.multipart.related"
        writeTextString(out, ctHeader)

        val attachmentExt = if (attachmentBytes != null && !attachmentMimeType.isNullOrBlank()) {
            when {
                attachmentMimeType.contains("png") -> "png"
                attachmentMimeType.contains("gif") -> "gif"
                else -> "jpg"
            }
        } else null
        val parts = ArrayList<Triple<String, String, ByteArray>>()
        val smilBody = buildSmil(hasText = !text.isNullOrBlank(), mediaFileName = attachmentExt?.let { "attachment.$it" })
        parts.add(Triple("smil.xml", "application/smil", smilBody.toByteArray(StandardCharsets.UTF_8)))

        if (!text.isNullOrBlank()) {
            parts.add(Triple("text.txt", "text/plain; charset=utf-8", text.toByteArray(StandardCharsets.UTF_8)))
        }
        if (attachmentBytes != null && !attachmentMimeType.isNullOrBlank() && attachmentExt != null) {
            parts.add(Triple("attachment.$attachmentExt", attachmentMimeType, attachmentBytes))
        }

        // Multipart body (WAP-230-WSP)
        writeUintVar(out, parts.size)
        for ((name, mime, data) in parts) {
            val headersOut = ByteArrayOutputStream()
            writeTextString(headersOut, mime)
            // Content-ID header
            headersOut.write(0xC0)
            writeTextString(headersOut, "<$name>")
            val headerBytes = headersOut.toByteArray()
            writeUintVar(out, headerBytes.size)
            writeUintVar(out, data.size)
            out.write(headerBytes)
            out.write(data)
        }

        return out.toByteArray()
    }

    /** Parses an incoming WAP Push `m-notification-ind` PDU to obtain Content-Location and Transaction-ID. */
    fun parseNotificationInd(pdu: ByteArray): ParsedNotification? {
        if (pdu.isEmpty()) return null
        var idx = 0
        var msgType = -1
        var txId = ""
        var contentLoc = ""
        var fromAddr: String? = null

        while (idx < pdu.size) {
            val field = pdu[idx++].toInt() and 0xFF
            when (field) {
                HEADER_MESSAGE_TYPE -> {
                    if (idx < pdu.size) msgType = pdu[idx++].toInt() and 0xFF
                }
                HEADER_TRANSACTION_ID -> {
                    val (s, next) = readTextString(pdu, idx)
                    txId = s
                    idx = next
                }
                HEADER_CONTENT_LOCATION -> {
                    val (s, next) = readTextString(pdu, idx)
                    contentLoc = s
                    idx = next
                }
                HEADER_FROM -> {
                    val (len, afterLen) = readValueLength(pdu, idx)
                    val end = (afterLen + len).coerceAtMost(pdu.size)
                    if (afterLen < end) {
                        val token = pdu[afterLen].toInt() and 0xFF
                        if (token == 0x80) {
                            val (s, _) = readTextString(pdu, afterLen + 1)
                            fromAddr = s.substringBefore("/TYPE=").trim()
                        }
                    }
                    idx = end
                }
                HEADER_MMS_VERSION -> {
                    idx += 1
                }
                HEADER_DATE, 0x88, 0x8E -> {
                    // Long-integer or value-length fields
                    if (idx < pdu.size) {
                        val nextByte = pdu[idx].toInt() and 0xFF
                        if (nextByte <= 30) {
                            idx += 1 + nextByte
                        } else if (nextByte == 31) {
                            val (vlen, nIdx) = readUintVar(pdu, idx + 1)
                            idx = nIdx + vlen
                        } else {
                            idx += 1
                        }
                    }
                }
                HEADER_CONTENT_TYPE -> break
                else -> {
                    // Best-effort skip unknown header byte
                    if (field >= 0x80) {
                        if (idx < pdu.size) {
                            val v = pdu[idx].toInt() and 0xFF
                            if (v in 0x20..0x7E) {
                                val (_, next) = readTextString(pdu, idx)
                                idx = next
                            } else if (v <= 30) {
                                idx += 1 + v
                            } else {
                                idx += 1
                            }
                        }
                    } else {
                        break
                    }
                }
            }
        }

        if (msgType != TYPE_NOTIFICATION_IND || contentLoc.isBlank()) return null
        return ParsedNotification(txId.ifBlank { "tx_${System.currentTimeMillis()}" }, contentLoc, fromAddr)
    }

    /** Parses a downloaded `m-retrieve-conf` PDU into sender + text/media parts. */
    fun parseRetrieveConf(pdu: ByteArray): ParsedRetrieveConf {
        var idx = 0
        var fromAddr: String? = null
        while (idx < pdu.size) {
            val field = pdu[idx++].toInt() and 0xFF
            when (field) {
                HEADER_FROM -> {
                    val (len, afterLen) = readValueLength(pdu, idx)
                    val end = (afterLen + len).coerceAtMost(pdu.size)
                    if (afterLen < end && (pdu[afterLen].toInt() and 0xFF) == 0x80) {
                        val (s, _) = readTextString(pdu, afterLen + 1)
                        fromAddr = s.substringBefore("/TYPE=").trim()
                    }
                    idx = end
                }
                HEADER_CONTENT_TYPE -> {
                    // Skip content type value to reach multipart payload
                    if (idx < pdu.size) {
                        val first = pdu[idx].toInt() and 0xFF
                        idx = if (first <= 31) {
                            val (len, afterLen) = readValueLength(pdu, idx)
                            (afterLen + len).coerceAtMost(pdu.size)
                        } else if (first >= 0x80) {
                            idx + 1
                        } else {
                            readTextString(pdu, idx).second
                        }
                    }
                    break
                }
                HEADER_TRANSACTION_ID, 0x96 -> {
                    idx = readTextString(pdu, idx).second
                }
                HEADER_MESSAGE_TYPE, HEADER_MMS_VERSION, 0x91, 0x99 -> {
                    idx += 1
                }
                HEADER_DATE -> {
                    if (idx < pdu.size) {
                        val len = pdu[idx].toInt() and 0xFF
                        idx += 1 + len.coerceAtMost(8)
                    }
                }
                else -> {
                    if (idx < pdu.size) {
                        val next = pdu[idx].toInt() and 0xFF
                        if (next in 0x20..0x7E) idx = readTextString(pdu, idx).second
                        else idx += 1
                    }
                }
            }
        }

        val parts = ArrayList<ParsedPart>()
        if (idx < pdu.size) {
            val (partCount, pStart) = readUintVar(pdu, idx)
            var pIdx = pStart
            repeat(partCount.coerceIn(0, 20)) {
                if (pIdx >= pdu.size) return@repeat
                val (hdrLen, a1) = readUintVar(pdu, pIdx)
                val (dataLen, a2) = readUintVar(pdu, a1)
                val hdrEnd = (a2 + hdrLen).coerceAtMost(pdu.size)
                val dataEnd = (hdrEnd + dataLen).coerceAtMost(pdu.size)
                val mime = if (a2 < hdrEnd) {
                    val b = pdu[a2].toInt() and 0xFF
                    if (b in 0x20..0x7E) readTextString(pdu, a2).first else "application/octet-stream"
                } else "application/octet-stream"
                val payload = if (hdrEnd < dataEnd) pdu.copyOfRange(hdrEnd, dataEnd) else ByteArray(0)
                val text = if (mime.startsWith("text/plain")) {
                    String(payload, StandardCharsets.UTF_8)
                } else null
                parts.add(ParsedPart(mime, payload, text))
                pIdx = dataEnd
            }
        }
        return ParsedRetrieveConf(fromAddr, parts)
    }

    private fun buildSmil(hasText: Boolean, mediaFileName: String?): String {
        val body = buildString {
            append("<smil><head><layout><root-layout/>")
            if (mediaFileName != null) append("<region id=\"Image\" fit=\"meet\" top=\"0\" left=\"0\" height=\"80%\" width=\"100%\"/>")
            if (hasText) append("<region id=\"Text\" top=\"80%\" left=\"0\" height=\"20%\" width=\"100%\"/>")
            append("</layout></head><body><par dur=\"5000ms\">")
            if (mediaFileName != null) append("<img src=\"$mediaFileName\" region=\"Image\"/>")
            if (hasText) append("<text src=\"text.txt\" region=\"Text\"/>")
            append("</par></body></smil>")
        }
        return body
    }

    private fun writeTextString(out: ByteArrayOutputStream, text: String) {
        out.write(text.toByteArray(StandardCharsets.US_ASCII))
        out.write(0x00)
    }

    private fun writeLongInteger(out: ByteArrayOutputStream, value: Long) {
        var v = value
        val buf = ArrayList<Int>(8)
        do {
            buf.add((v and 0xFF).toInt())
            v = v ushr 8
        } while (v != 0L)
        out.write(buf.size)
        for (i in buf.indices.reversed()) out.write(buf[i])
    }

    private fun writeUintVar(out: ByteArrayOutputStream, value: Int) {
        var v = value
        val bytes = IntArray(5)
        var count = 0
        do {
            bytes[count++] = v and 0x7F
            v = v ushr 7
        } while (v != 0)
        for (i in count - 1 downTo 0) {
            val b = if (i > 0) bytes[i] or 0x80 else bytes[i]
            out.write(b)
        }
    }

    private fun readTextString(pdu: ByteArray, start: Int): Pair<String, Int> {
        var i = start
        if (i < pdu.size && (pdu[i].toInt() and 0xFF) == 0x7F) i++ // Quote char
        val begin = i
        while (i < pdu.size && pdu[i].toInt() != 0) i++
        val s = String(pdu, begin, (i - begin).coerceAtLeast(0), StandardCharsets.UTF_8)
        return s to (i + 1).coerceAtMost(pdu.size)
    }

    private fun readUintVar(pdu: ByteArray, start: Int): Pair<Int, Int> {
        var result = 0L
        var i = start
        var count = 0
        while (i < pdu.size && count < 5) {
            val b = pdu[i++].toInt() and 0xFF
            result = (result shl 7) or (b and 0x7F).toLong()
            count++
            if ((b and 0x80) == 0) break
        }
        val safe = result.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        return safe to i
    }

    private fun readValueLength(pdu: ByteArray, start: Int): Pair<Int, Int> {
        if (start >= pdu.size) return 0 to start
        val first = pdu[start].toInt() and 0xFF
        return if (first < 31) first to (start + 1)
        else readUintVar(pdu, start + 1)
    }
}
