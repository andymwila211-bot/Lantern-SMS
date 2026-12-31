package com.lantern.sms.ui.screens

import com.lantern.sms.ui.skins.screenBackground
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.lantern.sms.data.local.AppSettingsState
import com.lantern.sms.data.local.ProviderProfileEntity
import com.lantern.sms.network.LlmValidation
import com.lantern.sms.ui.theme.LocalLanternPalette
import java.util.UUID

@Composable
fun AiSettingsScreen(
    settings: AppSettingsState,
    profiles: List<ProviderProfileEntity>,
    testResult: String?,
    testing: Boolean,
    getApiKey: (String) -> String,
    getExtraHeadersJson: (String) -> String,
    defaultSystemPrompt: () -> String,
    defaultDisclosure: (String) -> String,
    exportJson: () -> String,
    importJson: (String, (String) -> Unit) -> Unit,
    onSaveProfile: (ProviderProfileEntity, String?, String?) -> Unit,
    onSetActiveProfile: (String) -> Unit,
    onSetFallbackProfile: (String) -> Unit,
    onDeleteProfile: (ProviderProfileEntity) -> Unit,
    onTestConnection: (ProviderProfileEntity) -> Unit,
    onUpdateSettings: ((AppSettingsState) -> AppSettingsState) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    val query = searchQuery.trim()

    var selectedId by remember(profiles) {
        mutableStateOf(
            profiles.firstOrNull { it.isActive }?.id ?: profiles.firstOrNull()?.id ?: ""
        )
    }
    val selectedProfile = profiles.firstOrNull { it.id == selectedId }

    var name by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var modelName by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var temperature by remember { mutableStateOf("0.4") }
    var maxTokens by remember { mutableStateOf("256") }
    var timeoutSec by remember { mutableStateOf("25") }
    var contextCount by remember { mutableStateOf("10") }
    var extraHeaders by remember { mutableStateOf("{}") }
    var supportsTools by remember { mutableStateOf(true) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var transferStatus by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selectedProfile?.id) {
        if (selectedProfile != null) {
            name = selectedProfile.name
            baseUrl = selectedProfile.baseUrl
            modelName = selectedProfile.modelName
            apiKey = getApiKey(selectedProfile.id)
            temperature = selectedProfile.temperature.toString()
            maxTokens = selectedProfile.maxOutputTokens.toString()
            timeoutSec = selectedProfile.timeoutSeconds.toString()
            contextCount = selectedProfile.contextMessageCount.toString()
            extraHeaders = getExtraHeadersJson(selectedProfile.id)
            supportsTools = selectedProfile.supportsToolCalling
            validationError = null
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(exportJson().toByteArray(Charsets.UTF_8))
                }
                transferStatus = "Exported AI settings (API keys excluded)."
            }.onFailure {
                transferStatus = "Export failed: ${it.message}"
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.use {
                    it.bufferedReader().readText()
                }.orEmpty()
                importJson(raw) { msg -> transferStatus = msg }
            }.onFailure {
                transferStatus = "Import failed: ${it.message}"
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = palette.textPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "AI assistant",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary
                )
                Text(
                    text = "Providers, behaviour and data controls",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }
            IconButton(
                onClick = {
                    val newId = "profile_${UUID.randomUUID().toString().take(8)}"
                    val created = ProviderProfileEntity(
                        id = newId,
                        name = "New Provider",
                        baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
                        modelName = "gemini-helium",
                        isActive = profiles.isEmpty()
                    )
                    onSaveProfile(created, "", "{}")
                    selectedId = newId
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Rounded.Add, "Add provider profile", tint = palette.lampAmber)
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            singleLine = true,
            label = { Text("Search AI settings", color = palette.textSecondary) },
            placeholder = { Text("Try “API key”, “model”, “timeout” or “prompt”") },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = palette.textPrimary,
                unfocusedTextColor = palette.textPrimary,
                focusedBorderColor = palette.lampAmber,
                unfocusedBorderColor = palette.hairline,
                focusedLabelColor = palette.lampAmber,
                unfocusedLabelColor = palette.textSecondary,
                cursorColor = palette.lampAmber
            )
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Provider profile switcher
            if (query.isEmpty() || query.split(Regex("\\s+")).all { token -> listOf("provider", "profile", "api", "key", "model", "temperature", "token", "timeout", "context", "header", "connection", "tool", "name", "max", "base", "url", "calling", "msgs", "extra", "tag", "json").any { it.contains(token, true) } } || query.contains("provider", true)) {
            Text("Saved provider profiles", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
            profiles.forEach { p ->
                val isSelected = p.id == selectedId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceElevated)
                        .border(
                            1.dp,
                            if (isSelected) palette.lampAmber else palette.hairline,
                            RoundedCornerShape(14.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                        Text(
                            buildString {
                                append(p.modelName)
                                if (p.isActive) append(" • Active")
                                if (p.isFallback) append(" • Fallback")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (p.isActive) palette.lampAmber else palette.textSecondary
                        )
                    }
                    TextButton(onClick = { selectedId = p.id }) { Text("Edit") }
                    if (!p.isActive) {
                        TextButton(onClick = { onSetActiveProfile(p.id) }) { Text("Use") }
                    }
                    if (!p.isFallback) {
                        TextButton(onClick = { onSetFallbackProfile(p.id) }) { Text("Fallback") }
                    }
                    if (profiles.size > 1) {
                        IconButton(onClick = { onDeleteProfile(p) }) {
                            Icon(Icons.Rounded.Delete, "Delete profile", tint = palette.danger)
                        }
                    }
                }
            }

            if (selectedProfile != null) {
                Text("Edit profile", style = MaterialTheme.typography.titleMedium, color = palette.lampAmber)

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("API base URL (HTTPS OpenAI-compatible)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = modelName,
                    onValueChange = { modelName = it },
                    label = { Text("Model name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API key (stored encrypted in Keystore)") },
                    singleLine = true,
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                if (showApiKey) "Hide key" else "Reveal key"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = temperature,
                        onValueChange = { temperature = it },
                        label = { Text("Temp (0–2)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = maxTokens,
                        onValueChange = { maxTokens = it },
                        label = { Text("Max tokens") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = timeoutSec,
                        onValueChange = { timeoutSec = it },
                        label = { Text("Timeout (s)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = contextCount,
                        onValueChange = { contextCount = it },
                        label = { Text("Context msgs") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = extraHeaders,
                    onValueChange = { extraHeaders = it },
                    label = { Text("Extra headers JSON (optional, e.g. {\"X-Title\":\"Lantern\"})") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Provider supports tool calling", color = palette.textPrimary)
                    Switch(checked = supportsTools, onCheckedChange = { supportsTools = it })
                }

                validationError?.let {
                    Text(it, color = palette.danger, style = MaterialTheme.typography.bodyMedium)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            val err = LlmValidation.validateProfileInput(
                                name, baseUrl, modelName, temperature, maxTokens, timeoutSec, contextCount
                            )
                            if (err != null) {
                                validationError = err
                                return@Button
                            }
                            validationError = null
                            val updated = selectedProfile.copy(
                                name = name.trim(),
                                baseUrl = baseUrl.trim(),
                                modelName = modelName.trim(),
                                temperature = temperature.toFloatOrNull()?.coerceIn(0f, 2f) ?: 0.4f,
                                maxOutputTokens = maxTokens.toIntOrNull()?.coerceIn(16, 16384) ?: 256,
                                timeoutSeconds = timeoutSec.toIntOrNull()?.coerceIn(5, 180) ?: 25,
                                contextMessageCount = contextCount.toIntOrNull()?.coerceIn(1, 50) ?: 10,
                                supportsToolCalling = supportsTools
                            )
                            onSaveProfile(updated, apiKey.trim(), extraHeaders.trim().ifEmpty { "{}" })
                            transferStatus = "Profile saved securely."
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.lampAmber,
                            contentColor = Color(0xFF1A1106)
                        )
                    ) {
                        Text("Save profile")
                    }

                    TextButton(
                        enabled = !testing,
                        onClick = {
                            val err = LlmValidation.validateProfileInput(
                                name, baseUrl, modelName, temperature, maxTokens, timeoutSec, contextCount
                            )
                            if (err != null) {
                                validationError = err
                                return@TextButton
                            }
                            validationError = null
                            val candidate = selectedProfile.copy(
                                name = name.trim(),
                                baseUrl = baseUrl.trim(),
                                modelName = modelName.trim(),
                                temperature = temperature.toFloatOrNull()?.coerceIn(0f, 2f) ?: 0.4f,
                                maxOutputTokens = maxTokens.toIntOrNull()?.coerceIn(16, 16384) ?: 256,
                                timeoutSeconds = timeoutSec.toIntOrNull()?.coerceIn(5, 180) ?: 25,
                                contextMessageCount = contextCount.toIntOrNull()?.coerceIn(1, 50) ?: 10,
                                supportsToolCalling = supportsTools
                            )
                            onSaveProfile(candidate, apiKey.trim(), extraHeaders.trim().ifEmpty { "{}" })
                            onTestConnection(candidate)
                        }
                    ) {
                        if (testing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Test connection", color = palette.aiGlassEdge)
                        }
                    }
                }

                testResult?.let { res ->
                    Text(
                        text = res,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (res.startsWith("Error")) palette.danger else palette.success,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surfaceElevated)
                            .padding(12.dp)
                    )
                }
            }

            }
            if (query.isEmpty() || query.split(Regex("\\s+")).all { token -> listOf("auto-reply", "disclosure", "owner", "prompt", "instructions", "style", "name", "system").any { it.contains(token, true) } } || query.contains("reply", true)) {
            Spacer(Modifier.height(8.dp))
            Text("Auto-reply behaviour & disclosure", style = MaterialTheme.typography.titleMedium, color = palette.lampAmber)
            Text(
                "Auto-replies use a restricted single-response workflow. This text sets tone and context; it cannot grant tools or override safety checks.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )

            OutlinedTextField(
                value = settings.ownerName,
                onValueChange = { owner -> onUpdateSettings { it.copy(ownerName = owner) } },
                label = { Text("Owner name (for disclosure)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = settings.disclosureTemplate,
                onValueChange = { tag ->
                    if (tag.isNotBlank()) onUpdateSettings { it.copy(disclosureTemplate = tag) }
                },
                label = { Text("Disclosure tag (required, cannot be emptied)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                onClick = {
                    onUpdateSettings { it.copy(disclosureTemplate = defaultDisclosure(it.ownerName)) }
                }
            ) {
                Text("Reset disclosure to default", color = palette.textSecondary)
            }

            OutlinedTextField(
                value = settings.systemPrompt,
                onValueChange = { p -> onUpdateSettings { it.copy(systemPrompt = p.take(6000)) } },
                label = { Text("Auto-reply style and instructions") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                onClick = {
                    onUpdateSettings { it.copy(systemPrompt = defaultSystemPrompt()) }
                }
            ) {
                Text("Reset system prompt to default", color = palette.textSecondary)
            }

            }
            if (query.isEmpty() || query.split(Regex("\\s+")).all { token -> listOf("export", "import", "json", "backup", "settings file", "settings", "name", "max", "system", "base", "url", "calling", "msgs", "extra", "tag", "json").any { it.contains(token, true) } }) {
            Spacer(Modifier.height(6.dp))
            Text("Export / Import settings (JSON, keys excluded)", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(onClick = { exportLauncher.launch("lantern-ai-settings.json") }) {
                    Text("Export JSON", color = palette.lampAmber)
                }
                TextButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/*")) }) {
                    Text("Import JSON", color = palette.aiGlassEdge)
                }
            }
            transferStatus?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = palette.success)
            }
            }
            if (query.isNotEmpty() &&
                !query.split(Regex("\\s+")).all { token ->
                    listOf("provider", "profile", "api", "key", "model", "temperature", "token", "timeout", "context", "header", "connection", "tool", "auto-reply", "disclosure", "owner", "prompt", "instructions", "style", "reply", "export", "import", "json", "backup", "settings file", "settings", "name", "max", "system", "base", "url", "calling", "msgs", "extra", "tag", "json").any { it.contains(token, true) }
                }) {
                Text("No AI settings match “$query”. Try provider, model, timeout, prompt or export.",
                    color = palette.textSecondary, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth().padding(16.dp))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
