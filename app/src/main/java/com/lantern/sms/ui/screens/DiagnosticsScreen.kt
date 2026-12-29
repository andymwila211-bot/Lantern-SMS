package com.lantern.sms.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.lantern.sms.LanternApp
import com.lantern.sms.diagnostics.CrashReporter
import com.lantern.sms.ui.components.GlassIconButton
import com.lantern.sms.ui.components.GlassSectionHeader
import com.lantern.sms.ui.components.GlassSurface
import com.lantern.sms.ui.theme.LocalLanternPalette
import compose.icons.TablerIcons
import compose.icons.tablericons.AlertTriangle
import compose.icons.tablericons.ArrowLeft
import compose.icons.tablericons.Copy
import compose.icons.tablericons.Refresh
import compose.icons.tablericons.ShieldCheck
import compose.icons.tablericons.Trash

@Composable
fun DiagnosticsScreen(
    app: LanternApp,
    onBack: () -> Unit,
    onLogsCleared: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    val context = LocalContext.current
    var refreshKey by remember { mutableIntStateOf(0) }

    val warnings = remember(refreshKey) { CrashReporter.getWarnings(context) }
    val lastCrash = remember(refreshKey) { CrashReporter.readLastCrash(context) }
    val fullReport = remember(refreshKey) { CrashReporter.buildDiagnosticsText(context) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.sceneBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassIconButton(
                icon = TablerIcons.ArrowLeft,
                contentDescription = "Back",
                onClick = onBack,
                size = 42.dp,
                iconSize = 19.dp
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "Diagnostics",
                style = MaterialTheme.typography.headlineMedium,
                color = palette.textPrimary
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Lantern SMS Diagnostics", fullReport))
                        Toast.makeText(context, "Full report copied", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.lampAmber,
                        contentColor = palette.sceneBackground
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(TablerIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy report", style = MaterialTheme.typography.labelLarge)
                }

                OutlinedButton(
                    onClick = {
                        CrashReporter.clearWarnings(context)
                        CrashReporter.clearLastCrash(context)
                        refreshKey++
                        onLogsCleared()
                        Toast.makeText(context, "Logs cleared", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(TablerIcons.Trash, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear logs", style = MaterialTheme.typography.labelLarge)
                }
            }

            OutlinedButton(
                onClick = {
                    val deleted = runCatching { app.securePreferences.resetSecurityCache() }.getOrDefault(false)
                    refreshKey++
                    val msg = if (deleted) "Security cache reset (restart app to retry Keystore)"
                    else "No cached security files found"
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(TablerIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Reset security cache", style = MaterialTheme.typography.labelLarge)
            }

            GlassSectionHeader("Runtime health", icon = TablerIcons.ShieldCheck, modifier = Modifier.padding(top = 6.dp))
            StatusCard("Rust native core", CrashReporter.rustCoreStatus)
            StatusCard("SQLCipher database", CrashReporter.sqlCipherStatus)
            StatusCard("Android Keystore", CrashReporter.keystoreStatus)

            GlassSectionHeader(
                title = "Startup warnings (${warnings.size})",
                accent = if (warnings.isNotEmpty()) palette.danger else palette.lampAmber,
                icon = TablerIcons.AlertTriangle,
                modifier = Modifier.padding(top = 6.dp)
            )
            SelectionContainer {
                GlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (warnings.isEmpty()) {
                            Text(
                                text = "No startup warnings recorded.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textSecondary
                            )
                        } else {
                            warnings.forEach { line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = palette.textPrimary
                                )
                            }
                        }
                    }
                }
            }

            GlassSectionHeader(
                title = "Last crash report",
                accent = if (lastCrash != null) palette.danger else palette.lampAmber,
                modifier = Modifier.padding(top = 6.dp)
            )
            SelectionContainer {
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    accentBorder = if (lastCrash != null) palette.danger else null
                ) {
                    Text(
                        text = lastCrash ?: "No crash recorded.",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (lastCrash != null) palette.danger else palette.textSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StatusCard(title: String, value: String) {
    val palette = LocalLanternPalette.current
    val isFallback = value.contains("Fallback", ignoreCase = true)
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        accentBorder = if (isFallback) palette.danger else palette.success
    ) {
        Column(modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isFallback) palette.danger else palette.success
            )
        }
    }
}
