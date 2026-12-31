package com.lantern.sms.ui.screens

import com.lantern.sms.ui.skins.screenBackground
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.lantern.sms.data.local.AutoReplyLogEntity
import com.lantern.sms.ui.theme.LocalLanternPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ActivityLogScreen(
    logs: List<AutoReplyLogEntity>,
    onBack: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    var searchQuery by remember { mutableStateOf("") }
    val filteredLogs = remember(logs, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) logs else logs.filter {
            listOf(it.contactName, it.address, it.status, it.reason, it.incomingSnippet, it.replyText)
                .any { value -> value.contains(q, ignoreCase = true) }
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
            Text(
                text = "Auto-reply activity log",
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onClear, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.DeleteOutline, "Clear log", tint = palette.textSecondary)
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            singleLine = true,
            label = { Text("Search activity", color = palette.textSecondary) },
            placeholder = { Text("Contact, number, sent, failed or message text") },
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

        if (logs.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("No AI auto-reply events yet", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Sent, skipped, and failed auto-replies will appear here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filteredLogs.isEmpty()) {
                    item {
                        Text(
                            if (searchQuery.isBlank()) "No activity has been recorded yet."
                            else "No activity matches “$searchQuery”.",
                            color = palette.textSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().padding(24.dp)
                        )
                    }
                }
                items(filteredLogs, key = { it.id }) { log ->
                    val statusColor = when (log.status) {
                        "SENT" -> palette.success
                        "FAILED" -> palette.danger
                        else -> palette.lampAmber
                    }
                    val ts = remember(log.timestampMs) {
                        SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()).format(Date(log.timestampMs))
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.surfaceElevated)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(log.contactName, style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                            Text(log.status, style = MaterialTheme.typography.labelSmall, color = statusColor)
                        }
                        Text(ts, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        if (log.incomingSnippet.isNotBlank()) {
                            Text(
                                text = "In: ${log.incomingSnippet}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textSecondary
                            )
                        }
                        if (log.replyText.isNotBlank()) {
                            Text(
                                text = "Reply: ${log.replyText}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textOnAi
                            )
                        }
                        Text(
                            text = log.reason,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor
                        )
                    }
                }
            }
        }
    }
}
