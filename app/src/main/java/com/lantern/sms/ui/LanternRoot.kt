package com.lantern.sms.ui

import com.lantern.sms.ui.skins.screenBackground
import androidx.compose.foundation.layout.systemBarsPadding
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.lantern.sms.LanternApp
import com.lantern.sms.data.local.LayoutMode
import com.lantern.sms.diagnostics.CrashReporter
import com.lantern.sms.ui.components.BiometricGate
import com.lantern.sms.ui.components.PermissionBanner
import com.lantern.sms.ui.lantern.VerticalLampRail
import com.lantern.sms.ui.screens.ActivityLogScreen
import com.lantern.sms.ui.screens.AiSettingsScreen
import com.lantern.sms.ui.screens.AllowListScreen
import com.lantern.sms.ui.screens.AnalyticsScreen
import com.lantern.sms.ui.screens.AppSettingsScreen
import com.lantern.sms.ui.screens.AssistantScreen
import com.lantern.sms.ui.screens.ConversationListScreen
import com.lantern.sms.ui.screens.ConversationScreen
import com.lantern.sms.ui.screens.DiagnosticsScreen
import com.lantern.sms.ui.state.AssistantViewModel
import com.lantern.sms.ui.state.MainViewModel
import com.lantern.sms.ui.state.SettingsViewModel
import com.lantern.sms.ui.theme.LanternTheme
import com.lantern.sms.ui.theme.LocalLanternPalette

enum class LanternRoute {
    HOME,
    ASSISTANT,
    SETTINGS,
    ALLOW_LIST,
    AI_SETTINGS,
    ACTIVITY_LOG,
    ANALYTICS,
    DIAGNOSTICS
}

@Composable
fun LanternRoot(
    activity: FragmentActivity,
    app: LanternApp,
    windowSizeClass: WindowSizeClass,
    mainVm: MainViewModel,
    assistantVm: AssistantViewModel,
    settingsVm: SettingsViewModel,
    isDefaultSmsApp: Boolean,
    hasSmsPermissions: Boolean,
    onRequestDefaultSmsRole: () -> Unit,
    onRequestPermissions: () -> Unit
) {
    val settings by mainVm.settings.collectAsState()
    var previousMasterAutoReply by remember { mutableStateOf(settings.masterAutoReplyEnabled) }
    LaunchedEffect(settings.masterAutoReplyEnabled) {
        if (previousMasterAutoReply != settings.masterAutoReplyEnabled) {
            previousMasterAutoReply = settings.masterAutoReplyEnabled
            mainVm.onMasterAutoReplyChanged(settings.masterAutoReplyEnabled)
        }
    }
    var previousAutoReplyDelay by remember { mutableIntStateOf(settings.autoReplyDelayMinutes) }
    LaunchedEffect(settings.autoReplyDelayMinutes) {
        if (previousAutoReplyDelay != settings.autoReplyDelayMinutes) {
            previousAutoReplyDelay = settings.autoReplyDelayMinutes
            mainVm.rescheduleUnansweredRepliesForDelayChange(settings.autoReplyDelayMinutes)
        }
    }
    val conversations by mainVm.conversations.collectAsState()
    val allowListedIds by mainVm.allowListedThreadIds.collectAsState()
    val selectedThreadId by mainVm.selectedThreadId.collectAsState()
    val selectedConv by mainVm.selectedConversation.collectAsState()
    val selectedMsgs by mainVm.selectedMessages.collectAsState()
    val lampLocked by mainVm.lampLocked.collectAsState()
    val statusMessage by mainVm.statusMessage.collectAsState()
    val analytics by mainVm.analytics.collectAsState()
    val analyticsLoading by mainVm.analyticsLoading.collectAsState()

    val assistantHistory by assistantVm.history.collectAsState()
    val assistantPhase by assistantVm.phase.collectAsState()
    val pendingConfirmation by assistantVm.pendingConfirmation.collectAsState()
    val spokenEvent by assistantVm.spokenOutputEvent.collectAsState()

    val profiles by settingsVm.profiles.collectAsState()
    val allowList by settingsVm.allowList.collectAsState()
    val logs by mainVm.autoReplyLogs.collectAsState()
    val drafts by mainVm.drafts.collectAsState()
    val testResult by settingsVm.testResult.collectAsState()
    val testing by settingsVm.testing.collectAsState()
    val contacts by settingsVm.contacts.collectAsState()

    var unlocked by remember(settings.appLockEnabled) { mutableStateOf(!settings.appLockEnabled) }
    var route by remember { mutableStateOf(LanternRoute.HOME) }
    var diagRefreshKey by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val recordedWarnings = remember(diagRefreshKey) { CrashReporter.getWarnings(activity) }
    val lastCrashReport = remember(diagRefreshKey) { CrashReporter.readLastCrash(activity) }

    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            mainVm.clearStatusMessage()
        }
    }

    LaunchedEffect(hasSmsPermissions) {
        if (hasSmsPermissions) mainVm.importExistingHistoryIfNeeded()
    }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val useSplitView = when (settings.layoutMode) {
        LayoutMode.SINGLE_PANE -> false
        LayoutMode.SPLIT_VIEW -> true
        LayoutMode.AUTO -> windowSizeClass.widthSizeClass == WindowWidthSizeClass.Expanded ||
            (isLandscape && windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact)
    }

    LanternTheme(
        themeMode = settings.themeMode,
        lockNightScene = settings.lockNightScene,
        highContrast = settings.highContrastMode,
        dynamicColor = settings.dynamicColorEnabled,
        bubbleStyle = settings.bubbleStyle
    ) {
        val palette = LocalLanternPalette.current

        if (!unlocked && settings.appLockEnabled) {
            BiometricGate(
                activity = activity,
                onUnlocked = { unlocked = true },
                onFallbackUnlock = { unlocked = true }
            )
            return@LanternTheme
        }

        val insetModifier =
            if (route == LanternRoute.HOME || route == LanternRoute.ASSISTANT) Modifier
            else Modifier.systemBarsPadding()
        Box(modifier = Modifier.fillMaxSize().screenBackground().then(insetModifier)) {
            when (route) {
                LanternRoute.ASSISTANT -> AssistantScreen(
                    history = assistantHistory,
                    phase = assistantPhase,
                    pendingConfirmation = pendingConfirmation,
                    spokenOutputEvent = spokenEvent,
                    settings = settings,
                    lampLocked = lampLocked,
                    onBack = { route = LanternRoute.HOME },
                    onToggleLampLock = { mainVm.toggleLampLock() },
                    onSendCommand = { assistantVm.sendOwnerCommand(it) },
                    onClearHistory = { assistantVm.clearHistory() },
                    onPhaseChanged = { assistantVm.setPhase(it) },
                    onClearSpokenEvent = { assistantVm.clearSpokenEvent() },
                    onConfirmTool = { assistantVm.confirmPendingAction() },
                    onCancelTool = { assistantVm.cancelPendingAction() },
                    onUpdateModelOverride = { m -> settingsVm.updateSettings { it.copy(assistantModelOverride = m) } },
                    onToggleHighThinking = { h -> settingsVm.updateSettings { it.copy(assistantHighThinking = h) } }
                )

                LanternRoute.SETTINGS -> AppSettingsScreen(
                    settings = settings,
                    onUpdateSettings = { settingsVm.updateSettings(it) },
                    onOpenAllowList = { route = LanternRoute.ALLOW_LIST },
                    onOpenAiSettings = { route = LanternRoute.AI_SETTINGS },
                    onOpenActivityLog = { route = LanternRoute.ACTIVITY_LOG },
                    onOpenAnalytics = { route = LanternRoute.ANALYTICS },
                    onOpenDiagnostics = { route = LanternRoute.DIAGNOSTICS },
                    onBack = { route = LanternRoute.HOME }
                )

                LanternRoute.ALLOW_LIST -> AllowListScreen(
                    entries = allowList,
                    contacts = contacts,
                    onBack = { route = LanternRoute.SETTINGS },
                    onLoadContacts = { settingsVm.loadContacts() },
                    onAddContact = { name, num -> settingsVm.addAllowListContact(name, num) },
                    onToggleEntry = { entry, enabled -> settingsVm.toggleAllowListEntry(entry, enabled) },
                    onDeleteEntry = { settingsVm.removeAllowListEntry(it) }
                )

                LanternRoute.AI_SETTINGS -> AiSettingsScreen(
                    settings = settings,
                    profiles = profiles,
                    testResult = testResult,
                    testing = testing,
                    getApiKey = { settingsVm.getApiKey(it) },
                    getExtraHeadersJson = { settingsVm.getExtraHeadersJson(it) },
                    defaultSystemPrompt = { settingsVm.defaultSystemPrompt() },
                    defaultDisclosure = { settingsVm.defaultDisclosure(it) },
                    exportJson = { settingsVm.exportSettingsJson() },
                    importJson = { json, cb -> settingsVm.importSettingsJson(json, cb) },
                    onSaveProfile = { p, key, hdrs -> settingsVm.saveProfile(p, key, hdrs) },
                    onSetActiveProfile = { settingsVm.setActiveProfile(it) },
                    onSetFallbackProfile = { settingsVm.setFallbackProfile(it) },
                    onDeleteProfile = { settingsVm.deleteProfile(it) },
                    onTestConnection = { settingsVm.testConnection(it) },
                    onUpdateSettings = { settingsVm.updateSettings(it) },
                    onBack = { route = LanternRoute.SETTINGS }
                )

                LanternRoute.ACTIVITY_LOG -> ActivityLogScreen(
                    logs = logs,
                    onBack = { route = LanternRoute.HOME },
                    onClear = { settingsVm.clearAutoReplyLogs() }
                )

                LanternRoute.ANALYTICS -> AnalyticsScreen(
                    snapshot = analytics,
                    loading = analyticsLoading,
                    configuredDelayMinutes = settings.autoReplyDelayMinutes,
                    onRefresh = { mainVm.refreshAnalytics() },
                    onAddAllowList = { name, num -> mainVm.addAllowListFromRecommendation(name, num) },
                    onApplyRecommendedDelay = { mainVm.applyRecommendedDelay(it) },
                    onBack = { route = LanternRoute.HOME }
                )

                LanternRoute.DIAGNOSTICS -> DiagnosticsScreen(
                    app = app,
                    onBack = { route = LanternRoute.SETTINGS },
                    onLogsCleared = { diagRefreshKey++ }
                )

                LanternRoute.HOME -> {
                    val banners: @Composable () -> Unit = {
                        Column {
                            if (lastCrashReport != null) {
                                PermissionBanner(
                                    title = "Previous crash recorded",
                                    message = "Lantern saved the last error report so you can copy and share it.",
                                    buttonLabel = "View log",
                                    onAction = { route = LanternRoute.DIAGNOSTICS }
                                )
                            } else if (recordedWarnings.isNotEmpty()) {
                                PermissionBanner(
                                    title = "Startup warning (${recordedWarnings.size})",
                                    message = "A component is running in safe fallback mode. Open diagnostics for details.",
                                    buttonLabel = "Details",
                                    onAction = { route = LanternRoute.DIAGNOSTICS }
                                )
                            }
                            if (!isDefaultSmsApp) {
                                PermissionBanner(
                                    title = "Set as default SMS app",
                                    message = "Required by Android to receive and store incoming SMS & MMS.",
                                    buttonLabel = "Set default",
                                    onAction = onRequestDefaultSmsRole
                                )
                            } else if (!hasSmsPermissions) {
                                PermissionBanner(
                                    title = "Grant permissions",
                                    message = "Allow SMS, Contacts, and Notifications to enable messaging and inline reply.",
                                    buttonLabel = "Allow",
                                    onAction = onRequestPermissions
                                )
                            }
                        }
                    }

                    if (useSplitView) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            VerticalLampRail(
                                conversations = conversations,
                                allowListedSet = allowListedIds,
                                selectedThreadId = selectedThreadId,
                                delayMinutes = settings.autoReplyDelayMinutes,
                                cobwebsEnabled = settings.cobwebsEnabled,
                                masterAutoReplyOn = settings.masterAutoReplyEnabled,
                                onSelectConversation = { mainVm.selectConversation(it) },
                                bubbleStyle = settings.bubbleStyle,
                                onOpenAssistant = { route = LanternRoute.ASSISTANT },
                                onOpenAnalytics = { route = LanternRoute.ANALYTICS },
                                onOpenSettings = { route = LanternRoute.SETTINGS }
                            )

                            if (selectedConv == null) {
                                ConversationListScreen(
                                    conversations = conversations,
                                    allowListedIds = allowListedIds,
                                    selectedThreadId = selectedThreadId,
                                    settings = settings,
                                    showCompactToolbar = false,
                                    topBanner = banners,
                                    onSelectConversation = { mainVm.selectConversation(it) },
                                    onStartNewMessage = { addr, body -> mainVm.startNewConversation(addr, body) },
                                    onOpenAssistant = { route = LanternRoute.ASSISTANT },
                                    onOpenAnalytics = { route = LanternRoute.ANALYTICS },
                                    onOpenActivityLog = { route = LanternRoute.ACTIVITY_LOG },
                                    onOpenSettings = { route = LanternRoute.SETTINGS },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                ConversationListScreen(
                                    conversations = conversations,
                                    allowListedIds = allowListedIds,
                                    selectedThreadId = selectedThreadId,
                                    settings = settings,
                                    showCompactToolbar = false,
                                    topBanner = banners,
                                    onSelectConversation = { mainVm.selectConversation(it) },
                                    onStartNewMessage = { addr, body -> mainVm.startNewConversation(addr, body) },
                                    onOpenAssistant = { route = LanternRoute.ASSISTANT },
                                    onOpenAnalytics = { route = LanternRoute.ANALYTICS },
                                    onOpenActivityLog = { route = LanternRoute.ACTIVITY_LOG },
                                    onOpenSettings = { route = LanternRoute.SETTINGS },
                                    modifier = Modifier.weight(0.42f)
                                )
                                selectedConv?.let { activeSplitConv ->
                                    ConversationScreen(
                                        conversation = activeSplitConv,
                                        messages = selectedMsgs,
                                        initialDraft = drafts[activeSplitConv.threadId].orEmpty(),
                                        onDraftChanged = { mainVm.saveDraft(activeSplitConv.threadId, it) },
                                        settings = settings,
                                        isAllowListed = activeSplitConv.threadId in allowListedIds,
                                        lampLocked = lampLocked,
                                        showBackButton = false,
                                        onBack = { mainVm.selectConversation(null) },
                                        onSendSms = { body, done -> mainVm.sendReply(activeSplitConv.address, body, done) },
                                        onSendMms = { text, uri, done -> mainVm.sendMms(activeSplitConv.address, text, uri, done) },
                                        onTogglePause = {
                                            mainVm.toggleConversationPaused(
                                                activeSplitConv.threadId,
                                                !activeSplitConv.autoReplyPaused
                                            )
                                        },
                                        onToggleLampLock = { mainVm.toggleLampLock() },
                                        onLampColorPicked = { mainVm.setConversationLampColor(activeSplitConv.threadId, it) },
                                        onToggleAssistantTrusted = { mainVm.setConversationAssistantTrusted(activeSplitConv.threadId, it) },
                                        onDragSpeedChanged = { spd, active -> app.feedback.updateDragHum(spd, active) },
                                        onSnapBack = { app.feedback.hapticSnap() },
                                        onBubbleStylePicked = { style -> settingsVm.updateSettings { it.copy(bubbleStyle = style) } },
                                        onRetryFailed = { failedMsg -> mainVm.retryFailedMessage(failedMsg) },
                                        onUndoPending = { pendingMsg -> mainVm.undoPendingSms(pendingMsg.id) },
                                        onLoadOlderMessages = { mainVm.loadOlderMessages() },
                                        modifier = Modifier.weight(0.58f)
                                    )
                                }
                            }
                        }
                    } else {
                        val activeConv = selectedConv
                        if (activeConv != null) {
                            ConversationScreen(
                                conversation = activeConv,
                                messages = selectedMsgs,
                                initialDraft = drafts[activeConv.threadId].orEmpty(),
                                onDraftChanged = { mainVm.saveDraft(activeConv.threadId, it) },
                                settings = settings,
                                isAllowListed = activeConv.threadId in allowListedIds,
                                lampLocked = lampLocked,
                                showBackButton = true,
                                onBack = { mainVm.selectConversation(null) },
                                onSendSms = { body, done -> mainVm.sendReply(activeConv.address, body, done) },
                                onSendMms = { text, uri, done -> mainVm.sendMms(activeConv.address, text, uri, done) },
                                onTogglePause = {
                                    mainVm.toggleConversationPaused(
                                        activeConv.threadId,
                                        !activeConv.autoReplyPaused
                                    )
                                },
                                onToggleLampLock = { mainVm.toggleLampLock() },
                                onLampColorPicked = { mainVm.setConversationLampColor(activeConv.threadId, it) },
                                onToggleAssistantTrusted = { mainVm.setConversationAssistantTrusted(activeConv.threadId, it) },
                                onDragSpeedChanged = { spd, active -> app.feedback.updateDragHum(spd, active) },
                                onSnapBack = { app.feedback.hapticSnap() },
                                onBubbleStylePicked = { style -> settingsVm.updateSettings { it.copy(bubbleStyle = style) } },
                                onRetryFailed = { failedMsg -> mainVm.retryFailedMessage(failedMsg) },
                                onUndoPending = { pendingMsg -> mainVm.undoPendingSms(pendingMsg.id) },
                                onLoadOlderMessages = { mainVm.loadOlderMessages() }
                            )
                        } else {
                            ConversationListScreen(
                                conversations = conversations,
                                allowListedIds = allowListedIds,
                                selectedThreadId = selectedThreadId,
                                settings = settings,
                                showCompactToolbar = true,
                                topBanner = banners,
                                onSelectConversation = { mainVm.selectConversation(it) },
                                onStartNewMessage = { addr, body -> mainVm.startNewConversation(addr, body) },
                                onOpenAssistant = { route = LanternRoute.ASSISTANT },
                                onOpenAnalytics = { route = LanternRoute.ANALYTICS },
                                onOpenActivityLog = { route = LanternRoute.ACTIVITY_LOG },
                                onOpenSettings = { route = LanternRoute.SETTINGS }
                            )
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 72.dp)
            )
        }
    }
}
