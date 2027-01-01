package com.lantern.sms.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lantern.sms.ui.skins.woodBeam
import com.lantern.sms.ui.theme.LocalLanternPalette
import compose.icons.TablerIcons
import compose.icons.tablericons.Stars
import compose.icons.tablericons.User

/** A wooden disc with a brass rim; contacts carry their initial on it. */
@Composable
fun WoodAvatar(name: String, size: Dp, modifier: Modifier = Modifier) {
    val palette = LocalLanternPalette.current
    val first = name.trim().firstOrNull()
    WoodDisc(size, 40 + (name.hashCode() and 7), modifier) {
        if (first != null && first.isLetter()) {
            Text(first.uppercase(), style = MaterialTheme.typography.titleLarge, color = palette.textPrimary)
        } else {
            Icon(TablerIcons.User, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(size * 0.44f))
        }
    }
}

@Composable
fun AssistantAvatar(size: Dp, modifier: Modifier = Modifier) {
    val palette = LocalLanternPalette.current
    WoodDisc(size, 91, modifier) {
        Icon(TablerIcons.Stars, contentDescription = null, tint = palette.lampAmber, modifier = Modifier.size(size * 0.48f))
    }
}

@Composable
private fun WoodDisc(size: Dp, seed: Int, modifier: Modifier, content: @Composable () -> Unit) {
    val palette = LocalLanternPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(palette.surfaceElevated)
            .woodBeam(seed)
            .border(1.5.dp, palette.lampAmber.copy(alpha = 0.7f), CircleShape)
    ) { content() }
}

/** The inbox's whole header: the assistant, in the middle. */
@Composable
fun InboxHeader(autoReplyOn: Boolean, delayMinutes: Int, onClick: () -> Unit) {
    val palette = LocalLanternPalette.current
    var pressed by remember { mutableStateOf(false) }
    val status = if (autoReplyOn) "Auto-reply on, after $delayMinutes minutes" else "Auto-reply off"
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = if (pressed) 0.94f else 1f
                    scaleY = scaleX
                }
                .pointerInput(onClick) {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            tryAwaitRelease()
                            pressed = false
                        },
                        onTap = { onClick() }
                    )
                }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "Open assistant. $status"
                    onClick { onClick(); true }
                }
        ) {
            AssistantAvatar(size = 60.dp)
            // lit while the app is answering for you
            if (autoReplyOn) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(13.dp)
                        .clip(CircleShape)
                        .background(palette.lampAmber)
                        .border(2.dp, palette.sceneBackground, CircleShape)
                )
            }
        }
    }
}
