package com.lantern.sms.ui.screens

import com.lantern.sms.ui.skins.screenBackground
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lantern.sms.data.local.AllowListEntity
import com.lantern.sms.data.provider.SimpleContact
import com.lantern.sms.domain.PhoneNormalizer
import com.lantern.sms.ui.theme.LocalLanternPalette

@Composable
fun AllowListScreen(
    entries: List<AllowListEntity>,
    contacts: List<SimpleContact>,
    onBack: () -> Unit,
    onLoadContacts: () -> Unit,
    onAddContact: (String, String) -> Unit,
    onToggleEntry: (AllowListEntity, Boolean) -> Unit,
    onDeleteEntry: (AllowListEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    var showAddDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val filteredEntries = remember(entries, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) entries else entries.filter {
            it.displayName.contains(q, true) || it.normalizedNumber.contains(q, true)
        }
    }
    var showPickerDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { onLoadContacts() }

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
                text = "Auto-reply allow-list",
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { showPickerDialog = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.PersonAdd, "Pick from contacts", tint = palette.lampAmber)
            }
        }

        Text(
            text = "Only contacts enabled below can trigger an AI auto-reply. Everyone else's messages stay strictly on this tablet and are never sent to any AI API.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { showAddDialog = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.lampAmber,
                    contentColor = Color(0xFF1A1106)
                )
            ) {
                Text("Add number")
            }
            TextButton(onClick = { showPickerDialog = true }) {
                Text("Pick from contacts", color = palette.lampAmber)
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            singleLine = true,
            label = { Text("Search allowed contacts", color = palette.textSecondary) },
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

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (filteredEntries.isEmpty()) {
                item {
                    Text(
                        if (searchQuery.isBlank()) "No allowed contacts yet. Add a number or choose someone from contacts."
                        else "No allowed contacts match “$searchQuery”.",
                        color = palette.textSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(24.dp)
                    )
                }
            }
            items(filteredEntries, key = { it.id }) { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceElevated)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary
                        )
                        Text(
                            text = entry.normalizedNumber,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                    Switch(
                        checked = entry.enabled,
                        onCheckedChange = { onToggleEntry(entry, it) }
                    )
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = { onDeleteEntry(entry) }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Delete, "Remove ${entry.displayName}", tint = palette.danger)
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var number by remember { mutableStateOf("") }
        var errorText by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = palette.surfaceElevated,
            title = { Text("Add allowed contact", color = palette.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = number,
                        onValueChange = {
                            number = it
                            errorText = null
                        },
                        label = { Text("Phone number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (number.isNotBlank()) {
                        Text(
                            text = "Normalized: ${PhoneNormalizer.normalize(number)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                    errorText?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = palette.danger)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when {
                            number.isBlank() -> errorText = "Enter a valid phone number."
                            PhoneNormalizer.isShortCodeOrAlpha(number) ->
                                errorText = "Short codes and alphanumeric senders cannot be auto-replied."
                            else -> {
                                onAddContact(name, number)
                                showAddDialog = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.lampAmber,
                        contentColor = Color(0xFF1A1106)
                    )
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }

    if (showPickerDialog) {
        var search by remember { mutableStateOf("") }
        val filtered = remember(contacts, search) {
            if (search.isBlank()) contacts
            else contacts.filter {
                it.name.contains(search, ignoreCase = true) || it.number.contains(search)
            }
        }
        AlertDialog(
            onDismissRequest = { showPickerDialog = false },
            containerColor = palette.surfaceElevated,
            title = { Text("Pick a contact", color = palette.textPrimary) },
            text = {
                Column(modifier = Modifier.height(340.dp)) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        label = { Text("Search contacts") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    if (filtered.isEmpty()) {
                        Text(
                            "No contacts found. Ensure Contacts permission is granted.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(filtered) { c ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onAddContact(c.name, c.number)
                                            showPickerDialog = false
                                        }
                                        .padding(10.dp)
                                ) {
                                    Text(c.name, color = palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                                    Text(c.number, color = palette.textSecondary, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPickerDialog = false }) {
                    Text("Close", color = palette.lampAmber)
                }
            }
        )
    }
}
