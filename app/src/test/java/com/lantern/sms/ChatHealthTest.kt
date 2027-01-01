package com.lantern.sms

import com.lantern.sms.data.local.ConversationEntity
import com.lantern.sms.domain.ChatHealth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatHealthTest {
    private val day = 86_400_000L
    private fun chat(address: String, name: String = address, text: String = "are you coming?") =
        ConversationEntity(
            threadId = 1, address = address, normalizedAddress = address, displayName = name,
            snippet = text, lastTimestampMs = 0, lastMessageIsIncoming = true, unansweredSinceMs = 0
        )

    @Test
    fun tellsServicesFromPeople() {
        assertTrue(ChatHealth.isService(chat("MTN"), false))
        assertTrue(ChatHealth.isService(chat("5555"), false))
        assertTrue(ChatHealth.isService(chat("+260971234567", text = "Your verification code is 4411"), false))
        assertFalse(ChatHealth.isService(chat("+260971234567"), false))
        assertFalse(ChatHealth.isService(chat("+260971234567", "Mary", "do not reply to him"), false))
        assertFalse(ChatHealth.isService(chat("+260971234567", text = "do not reply yet"), true))
    }

    @Test
    fun servicesNeverWait() {
        assertNull(ChatHealth.waitingMs(chat("MTN"), true, day))
        assertEquals(day, ChatHealth.waitingMs(chat("+260971234567"), false, day))
    }

    @Test
    fun decayGrowsWithTimeAndOpeningClearsIt() {
        assertEquals(listOf(0, 1, 2, 3, 4), listOf(1, 3, 10, 20, 40).map { ChatHealth.decayStage(it * day) })
        assertEquals(0L, ChatHealth.unopenedMs(chat("+260971234567"), 40 * day, 40 * day))
        val unread = chat("+260971234567").copy(unreadCount = 1)
        assertEquals(40 * day, ChatHealth.unopenedMs(unread, 40 * day, 40 * day))
    }
}
