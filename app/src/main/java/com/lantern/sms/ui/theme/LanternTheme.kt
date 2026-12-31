package com.lantern.sms.ui.theme

import com.lantern.sms.ui.skins.WoodSkin
import com.lantern.sms.ui.lantern.BubbleStyle
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lantern.sms.data.local.ThemeMode

val LocalLanternPalette = staticCompositionLocalOf {
    LanternPalette(
        isLight = false,
        highContrast = false,
        sceneBackground = Color(0xFF09090C),
        vignetteEdge = Color(0xFF030305),
        ambientTint = Color.Transparent,
        surfaceElevated = Color(0xFF17181E),
        surfaceDim = Color(0xFF0E0F14),
        lampAmber = Color(0xFFE5A456),
        lampCore = Color(0xFFFFF0CF),
        sentGlassBase = Color(0xC94F3519),
        sentGlassEdge = Color(0xFFF3C685),
        receivedGlassBase = Color(0xC4202934),
        receivedGlassEdge = Color(0xFF8C9EB2),
        aiGlassBase = Color(0xC921384D),
        aiGlassEdge = Color(0xFFA4CBE8),
        assistantGlassBase = Color(0xC72C2638),
        textPrimary = Color(0xFFF3E9DA),
        textSecondary = Color(0xFFB3ABA0),
        textOnSent = Color(0xFFFAF0E1),
        textOnReceived = Color(0xFFE7EDF4),
        textOnAi = Color(0xFFE8F4FC),
        hairline = Color(0x2AF3E5CE),
        danger = Color(0xFFE07368),
        success = Color(0xFF7EC99A)
    )
}

private val LanternShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private val LanternTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.75).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.55).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.35).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.5.sp,
        lineHeight = 21.sp,
        letterSpacing = (-0.15).sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.5.sp,
        letterSpacing = 0.05.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.5.sp,
        letterSpacing = 0.05.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.25.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.35.sp,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun LanternTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    lockNightScene: Boolean = false,
    highContrast: Boolean = false,
    dynamicColor: Boolean = false,
    bubbleStyle: BubbleStyle = BubbleStyle.JELLY,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val timeOfDay = TimeOfDayPalette.resolve(
        context = context,
        themeMode = themeMode,
        lockNightScene = lockNightScene,
        highContrast = highContrast,
        dynamicColor = dynamicColor
    )
    // a material mode owns the whole app's colours; high contrast always wins
    val palette = if (bubbleStyle == BubbleStyle.WOOD && !highContrast) WoodSkin.palette(timeOfDay) else timeOfDay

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
            onPrimary = Color(0xFF1A1107),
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
            shapes = LanternShapes,
            content = content
        )
    }
}
