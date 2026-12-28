package com.lantern.sms.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lantern.sms.domain.PendingToolConfirmation
import com.lantern.sms.ui.theme.LocalLanternPalette

@Composable
fun ToolConfirmationDialog(
    pending: PendingToolConfirmation,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val palette = LocalLanternPalette.current
    val confirmLabel = if (pending.toolName == "send_sms") "Send" else "Confirm"

    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = palette.surfaceElevated,
        title = {
            Text(text = pending.title, color = palette.textPrimary)
        },
        text = {
            Column {
                Text(
                    text = "To: ${pending.targetDisplay}",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.lampAmber
                )
                if (!pending.bodyText.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = pending.bodyText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.textPrimary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.lampAmber,
                    contentColor = Color(0xFF1A1106)
                )
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text("Cancel", color = palette.textSecondary)
            }
        }
    )
}
