package com.lantern.sms.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lantern.sms.ui.theme.LocalLanternPalette
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * Shared specular hairline border gradient simulating light catching the top edge
 * of beveled frosted glass.
 */
@Composable
fun specularGlassBorder(
    accent: Color? = null,
    strong: Boolean = false
): Brush {
    val palette = LocalLanternPalette.current
    val topColor = when {
        accent != null -> accent.copy(alpha = if (strong) 0.72f else 0.42f)
        palette.isLight -> Color.White.copy(alpha = if (strong) 0.90f else 0.65f)
        else -> Color(0xFFFFF4E2).copy(alpha = if (strong) 0.30f else 0.16f)
    }
    val midColor = if (palette.isLight) {
        Color.Black.copy(alpha = 0.08f)
    } else {
        Color.White.copy(alpha = 0.05f)
    }
    val bottomColor = accent?.copy(alpha = 0.10f) ?: Color.Transparent
    return Brush.verticalGradient(listOf(topColor, midColor, bottomColor))
}

/**
 * Haze frosted-glass modifier with automatic high-contrast solid fallback.
 * On Android 12+ (API 31+), Haze uses hardware RenderEffect blur; on Android 11
 * (such as Galaxy Tab A SM-T295) it gracefully renders a lean tinted frosted scrim
 * with zero render-thread stalls or OOM risk.
 */
@Composable
fun Modifier.lanternGlassBackdrop(
    hazeState: HazeState?,
    shape: Shape,
    tintColor: Color? = null,
    blurRadius: Dp = 18.dp
): Modifier {
    val palette = LocalLanternPalette.current
    val base = tintColor ?: palette.surfaceElevated
    if (palette.highContrast || hazeState == null) {
        return this
            .clip(shape)
            .background(if (palette.highContrast) base else base.copy(alpha = 0.84f))
    }
    val style = remember(base, blurRadius, palette.isLight) {
        HazeStyle(
            backgroundColor = base,
            blurRadius = blurRadius,
            tint = HazeTint(base.copy(alpha = if (palette.isLight) 0.72f else 0.62f)),
            noiseFactor = 0.04f
        )
    }
    return this
        .clip(shape)
        .hazeEffect(state = hazeState, style = style)
}

/**
 * Elevated frosted glass container with beveled top specular hairline border.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    hazeState: HazeState? = null,
    tintColor: Color? = null,
    accentBorder: Color? = null,
    strongBorder: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalLanternPalette.current
    val fill = tintColor ?: palette.surfaceElevated
    val bgBrush = if (hazeState != null && !palette.highContrast) {
        Brush.verticalGradient(
            listOf(
                fill.copy(alpha = 0.34f),
                fill.copy(alpha = 0.16f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                fill.copy(alpha = if (palette.highContrast) 1f else 0.90f),
                fill.copy(alpha = if (palette.highContrast) 1f else 0.78f)
            )
        )
    }

    Box(
        modifier = modifier
            .lanternGlassBackdrop(hazeState = hazeState, shape = shape, tintColor = fill)
            .background(bgBrush)
            .border(
                width = 1.dp,
                brush = specularGlassBorder(accent = accentBorder, strong = strongBorder),
                shape = shape
            ),
        content = content
    )
}

/**
 * Tactile circular glass icon button with subtle spring press compression.
 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalLanternPalette.current.textPrimary,
    accentTint: Color? = null,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    hazeState: HazeState? = null
) {
    val palette = LocalLanternPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = 0.6f),
        label = "glassBtnScale"
    )
    val fill = accentTint?.copy(alpha = if (palette.isLight) 0.16f else 0.18f)
        ?: palette.surfaceElevated.copy(alpha = if (palette.highContrast) 1f else 0.78f)

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .lanternGlassBackdrop(hazeState = hazeState, shape = CircleShape, tintColor = fill, blurRadius = 14.dp)
            .background(fill)
            .border(
                width = 1.dp,
                brush = specularGlassBorder(accent = accentTint),
                shape = CircleShape
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Quiet uppercase section label with refined tracking and optional leading icon.
 */
@Composable
fun GlassSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    accent: Color = LocalLanternPalette.current.lampAmber,
    icon: ImageVector? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
            color = accent
        )
    }
}

/**
 * Refined empty state card with icon halo and balanced hierarchy.
 */
@Composable
fun EditorialEmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            palette.lampAmber.copy(alpha = 0.24f),
                            palette.lampAmber.copy(alpha = 0.04f)
                        )
                    )
                )
                .border(1.dp, specularGlassBorder(accent = palette.lampAmber), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.lampAmber,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = palette.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center
        )
    }
}
