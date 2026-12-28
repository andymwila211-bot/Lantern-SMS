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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.lantern.sms.LanternApp
import com.lantern.sms.diagnostics.CrashReporter
import com.lantern.sms.ui.theme.LocalLanternPalette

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
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = palette.textPrimary)
            }
            Text(
                text = "Diagnostics & error log",
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Lantern SMS Diagnostics", fullReport))
                        Toast.makeText(context, "Full report copied", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.lampAmber,
                        contentColor = palette.sceneBackground
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Copy full report")
                }

                OutlinedButton(
                    onClick = {
                        CrashReporter.clearWarnings(context)
                        CrashReporter.clearLastCrash(context)
                        refreshKey++
                        onLogsCleared()
                        Toast.makeText(context, "Logs cleared", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Clear logs")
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
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reset security cache")
            }

            StatusCard("Rust native core", CrashReporter.rustCoreStatus)
            StatusCard("SQLCipher database", CrashReporter.sqlCipherStatus)
            StatusCard("Android Keystore", CrashReporter.keystoreStatus)

            Text(
                text = "Startup warnings (${warnings.size})",
                style = MaterialTheme.typography.titleMedium,
                color = if (warnings.isNotEmpty()) palette.danger else palette.lampAmber
            )
            SelectionContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceElevated)
                        .padding(14.dp),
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

            Text(
                text = "Last crash report",
                style = MaterialTheme.typography.titleMedium,
                color = if (lastCrash != null) palette.danger else palette.lampAmber
            )
            SelectionContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceElevated)
                        .padding(14.dp)
                ) {
                    Text(
                        text = lastCrash ?: "No crash recorded.",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (lastCrash != null) palette.danger else palette.textSecondary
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceElevated)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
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
