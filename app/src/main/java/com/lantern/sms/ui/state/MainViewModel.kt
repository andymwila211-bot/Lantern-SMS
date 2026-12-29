package com.lantern.sms.ui.state

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lantern.sms.LanternApp
import com.lantern.sms.data.local.AllowListEntity
import com.lantern.sms.data.local.AppSettingsState
import com.lantern.sms.data.local.AutoReplyLogEntity
import com.lantern.sms.data.local.ConversationEntity
import com.lantern.sms.data.local.MessageEntity
import com.lantern.sms.data.local.MessageSource
import com.lantern.sms.domain.AnalyticsEngine
import com.lantern.sms.domain.AnalyticsSnapshot
import com.lantern.sms.domain.AutoReplyRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(private val app: LanternApp) : ViewModel() {

    val settings: StateFlow<AppSettingsState> = app.preferences.state

    val conversations: StateFlow<List<ConversationEntity>> = app.database.conversationDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allowList: StateFlow<List<AllowListEntity>> = app.database.allowListDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val autoReplyLogs: StateFlow<List<AutoReplyLogEntity>> = app.database.autoReplyLogDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allowListedThreadIds: StateFlow<Set<Long>> = combine(conversations, allowList) { convs, list ->
        convs.filter { AutoReplyRules.isAllowListed(it.address, list) }
            .map { it.threadId }
            .toSet()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    private val _selectedThreadId = MutableStateFlow<Long?>(null)
    val selectedThreadId: StateFlow<Long?> = _selectedThreadId.asStateFlow()

    val selectedConversation: StateFlow<ConversationEntity?> = _selectedThreadId
        .flatMapLatest { id ->
            if (id == null) flowOf(null)
            else app.database.conversationDao().observeById(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val selectedMessages: StateFlow<List<MessageEntity>> = _selectedThreadId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else app.database.messageDao().observeThread(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _analytics = MutableStateFlow(AnalyticsSnapshot())
    val analytics: StateFlow<AnalyticsSnapshot> = _analytics.asStateFlow()

    private val _analyticsLoading = MutableStateFlow(false)
    val analyticsLoading: StateFlow<Boolean> = _analyticsLoading.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _lampLocked = MutableStateFlow(true)
    val lampLocked: StateFlow<Boolean> = _lampLocked.asStateFlow()

    fun selectConversation(threadId: Long?) {
        _selectedThreadId.value = threadId
        if (threadId != null) {
            viewModelScope.launch {
                app.repository.markConversationRead(threadId)
            }
        }
    }

    fun startNewConversation(address: String, body: String) {
        viewModelScope.launch {
            val res = app.repository.sendSms(address, body, source = MessageSource.MANUAL)
            if (res.isSuccess) {
                _selectedThreadId.value = res.getOrThrow()
            } else {
                _statusMessage.value = res.exceptionOrNull()?.message ?: "Failed to send SMS."
            }
        }
    }

    fun sendReply(address: String, body: String) {
        viewModelScope.launch {
            val res = app.repository.sendSms(address, body, source = MessageSource.MANUAL)
            if (res.isFailure) {
                _statusMessage.value = res.exceptionOrNull()?.message ?: "Failed to send SMS."
            }
        }
    }

    fun sendMms(address: String, text: String?, uri: Uri) {
        viewModelScope.launch {
            val res = app.repository.sendMms(address, text, uri)
            if (res.isFailure) {
                _statusMessage.value = res.exceptionOrNull()?.message ?: "Failed to send MMS."
            }
        }
    }

    fun toggleConversationPaused(threadId: Long, paused: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            app.database.conversationDao().setPaused(threadId, paused)
            if (paused) {
                com.lantern.sms.work.AutoReplyScheduler.cancel(app, threadId)
                app.database.conversationDao().setPendingWorkId(threadId, null)
            }
        }
    }

    fun setConversationLampColor(threadId: Long, colorArgb: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            app.database.conversationDao().setLampColor(threadId, colorArgb)
        }
    }

    fun setConversationAssistantTrusted(threadId: Long, trusted: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            app.database.conversationDao().setAssistantTrusted(threadId, trusted)
        }
    }

    fun toggleLampLock() {
        val next = !_lampLocked.value
        _lampLocked.value = next
        app.feedback.playLatchClick(next)
    }

    fun importExistingHistoryIfNeeded() {
        viewModelScope.launch {
            app.historyImporter.removeDuplicates()
            if (!app.preferences.state.value.historyImported) {
                val count = app.historyImporter.importIfPermitted()
                app.preferences.update { it.copy(historyImported = true) }
                if (count > 0) {
                    _statusMessage.value = "Imported $count existing messages."
                }
            }
        }
    }

    fun refreshAnalytics() {
        viewModelScope.launch {
            _analyticsLoading.value = true
            val snapshot = withContext(Dispatchers.IO) {
                val msgs = app.database.messageDao().getRecentAll(1000)
                val convs = app.database.conversationDao().getAll().associateBy { it.threadId }
                val allow = app.database.allowListDao().getAll()
                val delay = app.preferences.state.value.autoReplyDelayMinutes
                AnalyticsEngine.computeReport(msgs, convs, allow, delay)
            }
            _analytics.value = snapshot
            _analyticsLoading.value = false
        }
    }

    fun addAllowListFromRecommendation(name: String, number: String) {
        viewModelScope.launch {
            app.repository.addToAllowList(name, number)
            _statusMessage.value = "Added $name to allow-list."
            refreshAnalytics()
        }
    }

    fun applyRecommendedDelay(minutes: Int) {
        app.preferences.update { it.copy(autoReplyDelayMinutes = minutes.coerceIn(1, 1440)) }
        _statusMessage.value = "Auto-reply delay updated to $minutes minutes."
        refreshAnalytics()
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    class Factory(private val app: LanternApp) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(app) as T
        }
    }
}
