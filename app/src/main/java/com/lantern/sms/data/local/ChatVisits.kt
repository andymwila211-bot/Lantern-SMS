package com.lantern.sms.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** When each chat was last opened. Kept outside the database so it needs no migration. */
class ChatVisits(context: Context) {
    private val store = context.getSharedPreferences("chat_visits", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(
        store.all.mapNotNull { (key, value) -> key.toLongOrNull()?.let { it to (value as? Long ?: 0L) } }.toMap()
    )
    val opened: StateFlow<Map<Long, Long>> = state.asStateFlow()

    fun markOpened(threadId: Long, atMs: Long = System.currentTimeMillis()) {
        store.edit().putLong(threadId.toString(), atMs).apply()
        state.value = state.value + (threadId to atMs)
    }
}
