package com.lantern.sms.ui.lantern

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.lantern.sms.ui.components.lanternGlassBackdrop
import com.lantern.sms.ui.theme.LocalLanternPalette
import compose.icons.TablerIcons
import compose.icons.tablericons.Microphone
import compose.icons.tablericons.MicrophoneOff
import compose.icons.tablericons.Paperclip
import compose.icons.tablericons.Send
import dev.chrisbanes.haze.HazeState

/**
 * Floating frosted-glass bottom composer powered by Haze backdrop blur and Tabler stroke icons.
 * Brightens smoothly along a specular amber hairline as the owner types.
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
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    val canSend = text.isNotBlank()
    val glowFactor = (text.length / 40f).coerceIn(0f, 1f)
    val borderColor by animateColorAsState(
        targetValue = palette.lampAmber.copy(alpha = 0.22f + glowFactor * 0.48f),
        label = "composerBorder"
    )
    val sendScale by animateFloatAsState(
        targetValue = if (canSend) 1f else 0.90f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = 0.65f),
        label = "composerSendScale"
    )
    val pillShape = RoundedCornerShape(30.dp)
    val fillTint = palette.surfaceElevated

    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .lanternGlassBackdrop(
                hazeState = hazeState,
                shape = pillShape,
                tintColor = fillTint,
                blurRadius = 22.dp
            )
            .background(
                Brush.verticalGradient(
                    listOf(
                        fillTint.copy(alpha = if (palette.highContrast) 1f else 0.42f),
                        fillTint.copy(alpha = if (palette.highContrast) 1f else 0.24f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(borderColor, palette.hairline)
                ),
                shape = pillShape
            )
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showAttachButton && onAttachClick != null) {
            IconButton(
                onClick = onAttachClick,
                modifier = Modifier.size(46.dp)
            ) {
                Icon(
                    imageVector = TablerIcons.Paperclip,
                    contentDescription = "Attach photo for MMS",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        } else {
            Spacer(Modifier.width(12.dp))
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
                    color = palette.textSecondary.copy(alpha = 0.68f)
                )
            }
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.textPrimary),
                cursorBrush = SolidColor(palette.lampAmber),
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = placeholder }
            )
        }

        if (text.length >= 120) {
            Text(
                text = "${text.length}/160",
                style = MaterialTheme.typography.labelSmall,
                color = if (text.length > 160) palette.lampCore else palette.textSecondary.copy(alpha = 0.72f),
                modifier = Modifier.padding(end = 6.dp)
            )
        }

        if (showMicButton && onMicClick != null) {
            IconButton(
                onClick = onMicClick,
                modifier = Modifier.size(46.dp)
            ) {
                Icon(
                    imageVector = if (isListening) TablerIcons.MicrophoneOff else TablerIcons.Microphone,
                    contentDescription = if (isListening) "Stop listening" else "Speak to assistant",
                    tint = if (isListening) palette.lampCore else palette.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        IconButton(
            onClick = onSend,
            enabled = canSend,
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer {
                    scaleX = sendScale
                    scaleY = sendScale
                }
                .clip(CircleShape)
                .background(
                    if (canSend) palette.lampAmber
                    else palette.surfaceDim.copy(alpha = 0.65f)
                )
                .border(
                    width = 1.dp,
                    color = if (canSend) palette.lampCore.copy(alpha = 0.45f) else palette.hairline,
                    shape = CircleShape
                )
        ) {
            Icon(
                imageVector = TablerIcons.Send,
                contentDescription = "Send message",
                tint = if (canSend) {
                    if (palette.isLight) palette.textOnSent else Color(0xFF1A1106)
                } else palette.textSecondary.copy(alpha = 0.45f),
                modifier = Modifier.size(19.dp)
            )
        }
    }
}
