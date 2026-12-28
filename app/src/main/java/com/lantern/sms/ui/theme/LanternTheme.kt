package com.lantern.sms.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lantern.sms.data.local.ThemeMode

val LocalLanternPalette = staticCompositionLocalOf {
    LanternPalette(
        isLight = false,
        highContrast = false,
        sceneBackground = androidx.compose.ui.graphics.Color(0xFF09090C),
        vignetteEdge = androidx.compose.ui.graphics.Color(0xFF030305),
        ambientTint = androidx.compose.ui.graphics.Color.Transparent,
        surfaceElevated = androidx.compose.ui.graphics.Color(0xFF17181E),
        surfaceDim = androidx.compose.ui.graphics.Color(0xFF0E0F14),
        lampAmber = androidx.compose.ui.graphics.Color(0xFFE5A456),
        lampCore = androidx.compose.ui.graphics.Color(0xFFFFF0CF),
        sentGlassBase = androidx.compose.ui.graphics.Color(0xC94F3519),
        sentGlassEdge = androidx.compose.ui.graphics.Color(0xFFF3C685),
        receivedGlassBase = androidx.compose.ui.graphics.Color(0xC4202934),
        receivedGlassEdge = androidx.compose.ui.graphics.Color(0xFF8C9EB2),
        aiGlassBase = androidx.compose.ui.graphics.Color(0xC921384D),
        aiGlassEdge = androidx.compose.ui.graphics.Color(0xFFA4CBE8),
        assistantGlassBase = androidx.compose.ui.graphics.Color(0xC72C2638),
        textPrimary = androidx.compose.ui.graphics.Color(0xFFF3E9DA),
        textSecondary = androidx.compose.ui.graphics.Color(0xFFB3ABA0),
        textOnSent = androidx.compose.ui.graphics.Color(0xFFFAF0E1),
        textOnReceived = androidx.compose.ui.graphics.Color(0xFFE7EDF4),
        textOnAi = androidx.compose.ui.graphics.Color(0xFFE8F4FC),
        hairline = androidx.compose.ui.graphics.Color(0x2AF3E5CE),
        danger = androidx.compose.ui.graphics.Color(0xFFE07368),
        success = androidx.compose.ui.graphics.Color(0xFF7EC99A)
    )
}

private val LanternTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.25).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.25.sp
    )
)

@Composable
fun LanternTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    lockNightScene: Boolean = false,
    highContrast: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val palette = TimeOfDayPalette.resolve(
        context = context,
        themeMode = themeMode,
        lockNightScene = lockNightScene,
        highContrast = highContrast,
        dynamicColor = dynamicColor
    )

    val colorScheme = if (palette.isLight) {
        lightColorScheme(
            primary = palette.lampAmber,
            onPrimary = palette.textOnSent,
            background = palette.sceneBackground,
            onBackground = palette.textPrimary,
            surface = palette.surfaceElevated,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceDim,
            onSurfaceVariant = palette.textSecondary,
            error = palette.danger,
            outline = palette.hairline
        )
    } else {
        darkColorScheme(
            primary = palette.lampAmber,
            onPrimary = androidx.compose.ui.graphics.Color(0xFF1A1107),
            background = palette.sceneBackground,
            onBackground = palette.textPrimary,
            surface = palette.surfaceElevated,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceDim,
            onSurfaceVariant = palette.textSecondary,
            error = palette.danger,
            outline = palette.hairline
        )
    }

    CompositionLocalProvider(LocalLanternPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LanternTypography,
            content = content
        )
    }
}
