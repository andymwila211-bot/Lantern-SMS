package com.lantern.sms.ui.state

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lantern.sms.LanternApp
import com.lantern.sms.data.local.AllowListEntity
import com.lantern.sms.data.local.AppSettingsState
import com.lantern.sms.data.local.AutoReplyLogEntity
import com.lantern.sms.data.local.ConversationEntity
import com.lantern.sms.data.local.ConversationDraftEntity
import com.lantern.sms.data.local.MessageEntity
import com.lantern.sms.work.SmsDispatchScheduler
import com.lantern.sms.work.AutoReplyScheduler
import com.lantern.sms.data.local.MessageSource
import com.lantern.sms.domain.AnalyticsEngine
import com.lantern.sms.domain.AnalyticsSnapshot
import com.lantern.sms.domain.AutoReplyRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    val drafts: StateFlow<Map<Long, String>> = app.database.conversationDraftDao()
        .observeAll()
        .map { rows -> rows.associate { it.threadId to it.body } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val draftSaveJobs = mutableMapOf<Long, Job>()
    private val autoReplyScheduleMutex = Mutex()

    fun saveDraft(threadId: Long, body: String) {
        draftSaveJobs[threadId]?.cancel()
        draftSaveJobs[threadId] = viewModelScope.launch {
            delay(350)
            withContext(Dispatchers.IO) {
                if (body.isBlank()) app.database.conversationDraftDao().delete(threadId)
                else app.database.conversationDraftDao().upsert(
                    ConversationDraftEntity(threadId = threadId, body = body)
                )
            }
        }
    }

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

    private val olderPages = MutableStateFlow<Map<Long, List<MessageEntity>>>(emptyMap())
    private val exhaustedHistory = mutableSetOf<Long>()
    private val historyLoadMutex = Mutex()

    val selectedMessages: StateFlow<List<MessageEntity>> = _selectedThreadId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else combine(app.database.messageDao().observeThread(id), olderPages) { recent, older ->
                (older[id].orEmpty() + recent).distinctBy { it.id }.sortedWith(
                    compareBy<MessageEntity> { it.timestampMs }.thenBy { it.id }
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Loads an older keyset page when the reader reaches the top of the current window. */
    fun loadOlderMessages() {
        val threadId = _selectedThreadId.value ?: return
        if (threadId in exhaustedHistory) return
        viewModelScope.launch(Dispatchers.IO) {
            historyLoadMutex.withLock {
                if (threadId in exhaustedHistory || _selectedThreadId.value != threadId) return@withLock
                val current = selectedMessages.value
                val oldest = current.firstOrNull() ?: return@withLock
                val page = app.database.messageDao().getOlderPage(
                    threadId = threadId, beforeTimestamp = oldest.timestampMs, beforeId = oldest.id, limit = 100
                ).asReversed()
                if (page.isEmpty()) exhaustedHistory += threadId
                else olderPages.value = olderPages.value + (threadId to (page + olderPages.value[threadId].orEmpty()).distinctBy { it.id })
            }
        }
    }

    private val _analytics = MutableStateFlow(AnalyticsSnapshot())
    val analytics: StateFlow<AnalyticsSnapshot> = _analytics.asStateFlow()

    private val _analyticsLoading = MutableStateFlow(false)
    val analyticsLoading: StateFlow<Boolean> = _analyticsLoading.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _lampLocked = MutableStateFlow(true)
    val lampLocked: StateFlow<Boolean> = _lampLocked.asStateFlow()

    val openedAt: StateFlow<Map<Long, Long>> get() = app.chatVisits.opened

    val writtenThreadIds: StateFlow<Set<Long>> by lazy {
        app.database.messageDao().observeThreadIdsOwnerWroteIn().map { it.toSet() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    }

    fun selectConversation(threadId: Long?) {
        // stamp both the chat being opened and the one being left
        _selectedThreadId.value?.let { app.chatVisits.markOpened(it) }
        threadId?.let { app.chatVisits.markOpened(it) }
        _selectedThreadId.value = threadId
        if (threadId != null) {
            viewModelScope.launch {
                app.repository.markConversationRead(threadId)
            }
        }
    }

    fun startNewConversation(address: String, body: String) {
        viewModelScope.launch {
            val res = runCatching {
                app.repository.sendSms(address, body, source = MessageSource.MANUAL)
            }.getOrElse { Result.failure(it) }
            val threadId = res.getOrNull()
            if (threadId != null) {
                _selectedThreadId.value = threadId
            } else {
                _statusMessage.value = res.exceptionOrNull()?.message ?: "Failed to send SMS."
            }
        }
    }

    fun sendReply(address: String, body: String, onQueued: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val res = runCatching {
                app.repository.sendSms(address, body, source = MessageSource.MANUAL)
            }.getOrElse { Result.failure(it) }
            if (res.isFailure) {
                _statusMessage.value = res.exceptionOrNull()?.message ?: "Could not queue SMS. Your draft was kept."
                onQueued(false)
            } else {
                onQueued(true)
            }
        }
    }

    fun retryFailedMessage(message: MessageEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            if (message.isMms) {
                val claimed = app.database.messageDao().claimFailedMmsForRetry(message.id)
                if (claimed == 0) return@launch
                runCatching { com.lantern.sms.work.MmsDispatchScheduler.enqueue(app, message.id) }
                    .onFailure { error ->
                        app.database.messageDao().updateStatus(message.id, com.lantern.sms.data.local.MessageStatus.FAILED, error.message ?: "Could not schedule MMS retry")
                        _statusMessage.value = error.message ?: "Could not schedule MMS retry."
                    }
                return@launch
            }
            // Atomic claim prevents two rapid Retry taps from dispatching the same SMS twice.
            val now = System.currentTimeMillis()
            val freshMessage = app.database.messageDao().getById(message.id) ?: return@launch
            if (freshMessage.retryNotBeforeMs != null && freshMessage.retryNotBeforeMs > now) {
                val waitSeconds = ((freshMessage.retryNotBeforeMs - now + 999L) / 1000L).coerceAtLeast(1L)
                _statusMessage.value = "Carrier rate limit: wait about $waitSeconds seconds before retrying."
                return@launch
            }
            val claimed = app.database.messageDao().claimFailedMessageForRetry(message.id, now)
            if (claimed == 0) return@launch
            app.smsBridge.updateOutgoingSmsType(
                message.providerMessageId,
                android.provider.Telephony.Sms.MESSAGE_TYPE_OUTBOX
            )
            runCatching { SmsDispatchScheduler.enqueue(app, message.id) }
                .onFailure { error ->
                    app.database.messageDao().updateStatus(
                        message.id,
                        com.lantern.sms.data.local.MessageStatus.FAILED,
                        error.message ?: "Could not schedule retry"
                    )
                    _statusMessage.value = error.message ?: "Could not schedule retry."
                }
        }
    }

    /** Returns true only when cancellation won the race before SmsManager dispatch. */
    fun undoPendingSms(messageId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val message = app.database.messageDao().getById(messageId)
            val changed = if (message?.isMms == true) app.database.messageDao().cancelQueuedMmsDispatch(messageId)
                else app.database.messageDao().cancelQueuedDispatch(messageId)
            if (changed > 0) {
                if (message?.isMms == true) com.lantern.sms.work.MmsDispatchScheduler.cancel(app, messageId)
                else SmsDispatchScheduler.cancel(app, messageId)
                app.database.messageDao().getById(messageId)?.let { msg ->
                    app.smsBridge.deleteOutgoingSmsRow(msg.providerMessageId)
                }
                _statusMessage.value = "Message cancelled before carrier dispatch."
            } else {
                _statusMessage.value = "Too late to undo: carrier dispatch has started or the message is no longer queued."
            }
        }
    }

    fun sendMms(address: String, text: String?, uri: Uri, onQueued: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val res = runCatching {
                app.repository.sendMms(address, text, uri)
            }.getOrElse { Result.failure(it) }
            if (res.isFailure) {
                _statusMessage.value = res.exceptionOrNull()?.message ?: "Could not queue MMS. Your draft was kept."
                onQueued(false)
            } else {
                onQueued(true)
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
                val hasReadSms = ContextCompat.checkSelfPermission(
                    app,
                    Manifest.permission.READ_SMS
                ) == PackageManager.PERMISSION_GRANTED
                if (!hasReadSms) return@launch
                runCatching {
                    app.historyImporter.importIfPermitted()
                }.onSuccess { count ->
                    app.preferences.update { it.copy(historyImported = true) }
                    if (count > 0) {
                        _statusMessage.value = "Imported $count existing messages."
                    }
                }.onFailure { err ->
                    _statusMessage.value = err.message ?: "Failed to import existing messages."
                }
            }
        }
    }

    fun refreshAnalytics() {
        viewModelScope.launch {
            _analyticsLoading.value = true
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    val msgs = app.database.messageDao().getRecentAll(1000)
                    val convs = app.database.conversationDao().getAll().associateBy { it.threadId }
                    val allow = app.database.allowListDao().getAll()
                    val delay = app.preferences.state.value.autoReplyDelayMinutes
                    AnalyticsEngine.computeReport(msgs, convs, allow, delay)
                }
                _analytics.value = snapshot
            } catch (t: Throwable) {
                _statusMessage.value = t.message ?: "Failed to compute analytics."
            } finally {
                _analyticsLoading.value = false
            }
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

    /** Turning auto-reply off cancels pending jobs; turning it on starts fresh timers. */
    fun onMasterAutoReplyChanged(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            autoReplyScheduleMutex.withLock {
            val conversations = app.database.conversationDao().getUnansweredConversations()
            if (!enabled) {
                conversations.forEach { conversation ->
                    AutoReplyScheduler.cancel(app, conversation.threadId)
                    app.database.conversationDao().setPendingWorkId(conversation.threadId, null)
                }
                return@withLock
            }
            val prefs = app.preferences.state.value
            val allowList = app.database.allowListDao().getAll()
            conversations.forEach { conversation ->
                val eligibility = AutoReplyRules.evaluateEligibility(
                    masterEnabled = true,
                    address = conversation.address,
                    conversation = conversation,
                    allowList = allowList,
                    delayMinutes = prefs.autoReplyDelayMinutes
                )
                if (eligibility.eligible) {
                    val workId = AutoReplyScheduler.rescheduleAfterNewIncoming(
                        app, conversation.threadId, prefs.autoReplyDelayMinutes
                    )
                    if (workId.isNotBlank()) {
                        app.database.conversationDao().setPendingWorkId(conversation.threadId, workId)
                    }
                }
            }
            }
        }
    }

    /** A delay edit resets all currently unanswered timers from the edit time. */
    fun rescheduleUnansweredRepliesForDelayChange(minutes: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            autoReplyScheduleMutex.withLock {
            val prefs = app.preferences.state.value
            if (!prefs.masterAutoReplyEnabled) return@withLock
            val allowList = app.database.allowListDao().getAll()
            val conversations = app.database.conversationDao().getUnansweredConversations()
            conversations.forEach { conversation ->
                val eligibility = AutoReplyRules.evaluateEligibility(
                    masterEnabled = prefs.masterAutoReplyEnabled,
                    address = conversation.address,
                    conversation = conversation,
                    allowList = allowList,
                    delayMinutes = minutes
                )
                if (eligibility.eligible) {
                    val workId = AutoReplyScheduler.rescheduleAfterNewIncoming(
                        app, conversation.threadId, minutes
                    )
                    if (workId.isNotBlank()) {
                        app.database.conversationDao().setPendingWorkId(conversation.threadId, workId)
                    }
                }
            }
            }
        }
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
