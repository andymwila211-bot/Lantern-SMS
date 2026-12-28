package com.lantern.sms.ui.lantern

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import com.lantern.sms.ui.theme.LocalLanternPalette

/**
 * Compact rounded bottom composer shaped like a dim lantern slot that
 * brightens warmly as the owner types. Send button is a bright spark.
 * Properly handles keyboard IME insets and navigation bar padding.
 */
@Composable
fun LanternComposer(
    text: String,
    placeholder: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    showAttachButton: Boolean = false,
    onAttachClick: (() -> Unit)? = null,
    showMicButton: Boolean = false,
    isListening: Boolean = false,
    onMicClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    val glowFactor = (text.length / 40f).coerceIn(0f, 1f)
    val borderColor = palette.lampAmber.copy(alpha = 0.20f + glowFactor * 0.55f)
    val slotFill = palette.surfaceElevated.copy(alpha = if (palette.highContrast) 1f else 0.88f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(slotFill)
            .border(1.dp, borderColor, RoundedCornerShape(28.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showAttachButton && onAttachClick != null) {
            IconButton(
                onClick = onAttachClick,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AttachFile,
                    contentDescription = "Attach photo for MMS",
                    tint = palette.textSecondary
                )
            }
        } else {
            Spacer(Modifier.width(10.dp))
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 40.dp)
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (text.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textSecondary.copy(alpha = 0.72f)
                )
            }
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.textPrimary),
                cursorBrush = SolidColor(palette.lampAmber),
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (showMicButton && onMicClick != null) {
            IconButton(
                onClick = onMicClick,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = if (isListening) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    contentDescription = if (isListening) "Stop listening" else "Speak to assistant",
                    tint = if (isListening) palette.lampCore else palette.textSecondary
                )
            }
        }

        val canSend = text.isNotBlank()
        IconButton(
            onClick = onSend,
            enabled = canSend,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(
                    if (canSend) palette.lampAmber else palette.surfaceDim
                )
        ) {
            Icon(
                imageVector = Icons.Rounded.Send,
                contentDescription = "Send message",
                tint = if (canSend) {
                    if (palette.isLight) palette.textOnSent else androidx.compose.ui.graphics.Color(0xFF1A1106)
                } else palette.textSecondary.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
