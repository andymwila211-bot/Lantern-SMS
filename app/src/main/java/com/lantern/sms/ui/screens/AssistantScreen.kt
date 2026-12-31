package com.lantern.sms.ui.screens

import com.lantern.sms.ui.skins.woodBeam
import com.lantern.sms.ui.lantern.AssistantFlame
import com.lantern.sms.ui.lantern.RealLamp
import compose.icons.tablericons.ArrowLeft
import compose.icons.TablerIcons
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.MarkChatUnread
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.statusBarsPadding
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.lantern.sms.data.local.AppSettingsState
import com.lantern.sms.data.local.AssistantMessageEntity
import com.lantern.sms.domain.PendingToolConfirmation
import com.lantern.sms.ui.components.ToolConfirmationDialog
import com.lantern.sms.ui.lantern.LanternComposer
import com.lantern.sms.ui.lantern.LanternScene
import com.lantern.sms.ui.state.AssistantPhase
import com.lantern.sms.ui.theme.LocalLanternPalette
import java.util.Locale

private val MODEL_TIERS = listOf(
    "" to "Auto (profile)",
    "gemini-3.5-flash-lite" to "Flash Lite",
    "gemini-helium" to "Helium",
    "gemini-4-neon" to "Neon",
    "gemini-4-carbon" to "Carbon"
)

@Composable
fun AssistantScreen(
    history: List<AssistantMessageEntity>,
    phase: AssistantPhase,
    pendingConfirmation: PendingToolConfirmation?,
    spokenOutputEvent: String?,
    settings: AppSettingsState,
    lampLocked: Boolean,
    onBack: () -> Unit,
    onToggleLampLock: () -> Unit,
    onSendCommand: (String) -> Unit,
    onClearHistory: () -> Unit,
    onPhaseChanged: (AssistantPhase) -> Unit,
    onClearSpokenEvent: () -> Unit,
    onConfirmTool: () -> Unit,
    onCancelTool: () -> Unit,
    onUpdateModelOverride: (String) -> Unit,
    onToggleHighThinking: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    val context = LocalContext.current

    var draft by remember { mutableStateOf("") }
    var showModels by remember { mutableStateOf(false) }
    var sttStatusMessage by remember { mutableStateOf<String?>(null) }
    val lampHeight = with(LocalDensity.current) { 220.dp.toPx() }
    var sceneWidth by remember { mutableStateOf(600f) }

    val sttAvailable = remember(context) {
        SpeechRecognizer.isRecognitionAvailable(context)
    }

    // Text-to-speech lifecycle
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context) {
        val instance = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
            }
        }
        tts = instance
        onDispose {
            instance.stop()
            instance.shutdown()
        }
    }

    LaunchedEffect(spokenOutputEvent) {
        if (!spokenOutputEvent.isNullOrBlank() && settings.assistantTtsEnabled) {
            tts?.speak(spokenOutputEvent, TextToSpeech.QUEUE_FLUSH, null, "lantern_tts")
            onClearSpokenEvent()
            onPhaseChanged(AssistantPhase.IDLE)
        }
    }

    // SpeechRecognizer setup
    val recognizer = remember(context, sttAvailable) {
        if (!sttAvailable) null else SpeechRecognizer.createSpeechRecognizer(context)
    }
    DisposableEffect(recognizer) {
        if (recognizer != null) {
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    onPhaseChanged(AssistantPhase.LISTENING)
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    if (phase == AssistantPhase.LISTENING) onPhaseChanged(AssistantPhase.IDLE)
                }
                override fun onError(error: Int) {
                    onPhaseChanged(AssistantPhase.IDLE)
                    sttStatusMessage = "Speech recognition ended (code $error)."
                }
                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!text.isNullOrBlank()) {
                        draft = text
                        onSendCommand(text)
                        draft = ""
                    }
                    onPhaseChanged(AssistantPhase.IDLE)
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!text.isNullOrBlank()) draft = text
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        onDispose { recognizer?.destroy() }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && recognizer != null) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            }
            recognizer.startListening(intent)
        } else {
            sttStatusMessage = "Microphone permission is needed for voice input."
        }
    }

    // Pulse light when listening, thinking, or speaking
    val infinite = rememberInfiniteTransition(label = "assistantLight")
    val pulse by infinite.animateFloat(
        initialValue = 0.0f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val assistantPulse = if (phase == AssistantPhase.IDLE) 0f else pulse

    val phaseLabel = when (phase) {
        AssistantPhase.IDLE -> "Ready"
        AssistantPhase.LISTENING -> "Listening…"
        AssistantPhase.THINKING -> if (settings.assistantHighThinking) "Deep thinking (HIGH)…" else "Thinking…"
        AssistantPhase.SPEAKING -> "Speaking…"
    }

    val listState = rememberLazyListState()
    LaunchedEffect(history.size) {
        if (history.isNotEmpty()) listState.animateScrollToItem(history.lastIndex)
    }

    LanternScene(
        lampPosition = Offset(sceneWidth * 0.5f, lampHeight),
        lampColor = if (phase == AssistantPhase.IDLE) palette.lampAmber else AssistantFlame,
        flameIntensity = 1f,
        dustMotesEnabled = settings.dustMotesEnabled,
        flickerEnabled = settings.flickerEnabled,
        reducedMotion = settings.reducedMotion,
        assistantPulse = assistantPulse,
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                sceneWidth = coords.size.width.toFloat()
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // top bar: the lamp shrinks in here once a conversation starts
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().woodBeam(83).statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(TablerIcons.ArrowLeft, contentDescription = "Back", tint = palette.textPrimary)
                }
                if (history.isNotEmpty()) {
                    RealLamp(AssistantFlame, Modifier.size(32.dp, 48.dp), flame = 0.7f + assistantPulse * 0.5f)
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                    Text("Lantern AI", style = MaterialTheme.typography.titleLarge, color = palette.textPrimary)
                    Text(
                        phaseLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (phase == AssistantPhase.IDLE) palette.textSecondary else AssistantFlame
                    )
                }
                IconButton(onClick = { showModels = !showModels }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = if (showModels) "Hide model options" else "Model options",
                        tint = if (showModels) AssistantFlame else palette.textSecondary
                    )
                }
                if (history.isNotEmpty()) IconButton(onClick = onClearHistory, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear assistant history", tint = palette.textSecondary)
                }
            }

            if (showModels) {
                // Gemini model tier & High Thinking controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MODEL_TIERS.forEach { (modelId, label) ->
                        FilterChip(
                            selected = settings.assistantModelOverride == modelId && !settings.assistantHighThinking,
                            onClick = {
                                onToggleHighThinking(false)
                                onUpdateModelOverride(modelId)
                            },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Deep thinking (gemini-4-carbon, HIGH)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.assistantHighThinking) palette.aiGlassEdge else palette.textSecondary
                    )
                    Switch(
                        checked = settings.assistantHighThinking,
                        onCheckedChange = onToggleHighThinking
                    )
                }
            }

            if (showModels && !sttAvailable && settings.assistantSpeechInputEnabled) {
                Text(
                    text = "Voice input unavailable: no SpeechRecognizer service is installed on this tablet.",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                )
            }
            sttStatusMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.danger,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                )
            }

            if (history.isEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    RealLamp(AssistantFlame, Modifier.size(150.dp, 225.dp), flame = 0.8f + assistantPulse * 0.4f)
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = "What should I look into?",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.textPrimary
                    )
                    Spacer(Modifier.height(20.dp))
                    listOf(
                        Icons.Rounded.MarkChatUnread to "Summarize my unread messages",
                        Icons.Rounded.Schedule to "Who am I still owing a reply?",
                        Icons.Rounded.Edit to "Draft a reply saying I will call tonight"
                    ).forEach { (icon, suggestion) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .widthIn(max = 460.dp)
                                .fillMaxWidth()
                                .clickable { draft = suggestion }
                                .padding(vertical = 15.dp)
                        ) {
                            Icon(icon, contentDescription = null, tint = AssistantFlame, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(14.dp))
                            Text(suggestion, style = MaterialTheme.typography.bodyLarge, color = palette.textPrimary)
                        }
                        Box(Modifier.widthIn(max = 460.dp).fillMaxWidth().height(1.dp).background(palette.hairline))
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(history, key = { it.id }) { item ->
                        val isUser = item.role == "user"
                        val isErr = item.role == "error"
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
                        ) {
                            // your words sit in a quiet pill; answers read straight off the page
                            Column(
                                modifier = if (isUser) Modifier
                                    .widthIn(max = 420.dp)
                                    .clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                                    .background(palette.surfaceElevated)
                                    .padding(horizontal = 16.dp, vertical = 11.dp)
                                else Modifier.widthIn(max = 520.dp)
                            ) {
                                if (!item.toolSummary.isNullOrBlank()) {
                                    Text(
                                        text = item.toolSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AssistantFlame
                                    )
                                    Spacer(Modifier.height(5.dp))
                                }
                                Text(
                                    text = boldMarkdown(item.content),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isErr) palette.danger else palette.textPrimary
                                )
                                if (showModels && item.modelUsed.isNotBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = buildString {
                                            append(item.modelUsed)
                                            if (item.thinkingLevel.isNotBlank()) append(" • Thinking: ${item.thinkingLevel}")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            LanternComposer(
                modifier = Modifier.woodBeam(73),
                text = draft,
                placeholder = "Ask Lantern Assistant…",
                onTextChange = { draft = it },
                onSend = {
                    val out = draft.trim()
                    if (out.isNotEmpty()) {
                        onSendCommand(out)
                        draft = ""
                    }
                },
                showMicButton = sttAvailable && settings.assistantSpeechInputEnabled,
                isListening = phase == AssistantPhase.LISTENING,
                onMicClick = {
                    if (phase == AssistantPhase.LISTENING) {
                        recognizer?.stopListening()
                        onPhaseChanged(AssistantPhase.IDLE)
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        }
                        recognizer?.startListening(intent)
                    } else {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            )
        }
    }

    if (pendingConfirmation != null) {
        ToolConfirmationDialog(
            pending = pendingConfirmation,
            onConfirm = onConfirmTool,
            onCancel = onCancelTool
        )
    }
}

private fun boldMarkdown(source: String): AnnotatedString = buildAnnotatedString {
    source.split("**").forEachIndexed { index, part ->
        if (index % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) }
        else append(part)
    }
}
