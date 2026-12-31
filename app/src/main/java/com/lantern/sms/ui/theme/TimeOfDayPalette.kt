package com.lantern.sms.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.lantern.sms.data.local.ThemeMode
import java.util.Calendar

@Immutable
data class LanternPalette(
    val isLight: Boolean,
    val highContrast: Boolean,
    val sceneBackground: Color,
    val vignetteEdge: Color,
    val ambientTint: Color,
    val surfaceElevated: Color,
    val surfaceDim: Color,
    val lampAmber: Color,
    val lampCore: Color,
    val sentGlassBase: Color,
    val sentGlassEdge: Color,
    val receivedGlassBase: Color,
    val receivedGlassEdge: Color,
    val aiGlassBase: Color,
    val aiGlassEdge: Color,
    val assistantGlassBase: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textOnSent: Color,
    val textOnReceived: Color,
    val textOnAi: Color,
    val hairline: Color,
    val danger: Color,
    val success: Color,
    val woodGrain: Boolean = false
)

object TimeOfDayPalette {
    fun resolve(
        context: Context,
        themeMode: ThemeMode,
        lockNightScene: Boolean,
        highContrast: Boolean,
        dynamicColor: Boolean
    ): LanternPalette {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val useLight = when (themeMode) {
            ThemeMode.DARK -> false
            ThemeMode.LIGHT -> true
            ThemeMode.AUTO -> hour in 7..17
        }

        if (highContrast) {
            return if (useLight) {
                LanternPalette(
                    isLight = true,
                    highContrast = true,
                    sceneBackground = Color(0xFFFFFFFF),
                    vignetteEdge = Color(0xFFF2F2F2),
                    ambientTint = Color.Transparent,
                    surfaceElevated = Color(0xFFEAEAEA),
                    surfaceDim = Color(0xFFF5F5F5),
                    lampAmber = Color(0xFF9A5600),
                    lampCore = Color(0xFFFFD180),
                    sentGlassBase = Color(0xFFFFE5B8),
                    sentGlassEdge = Color(0xFF6B3C00),
                    receivedGlassBase = Color(0xFFE3E8EF),
                    receivedGlassEdge = Color(0xFF283546),
                    aiGlassBase = Color(0xFFD5E6F5),
                    aiGlassEdge = Color(0xFF1F4D70),
                    assistantGlassBase = Color(0xFFE8E2F2),
                    textPrimary = Color(0xFF0A0A0C),
                    textSecondary = Color(0xFF33363E),
                    textOnSent = Color(0xFF120C04),
                    textOnReceived = Color(0xFF0D1117),
                    textOnAi = Color(0xFF071A29),
                    hairline = Color(0xFF70757F),
                    danger = Color(0xFFB3261E),
                    success = Color(0xFF1B6E3A)
                )
            } else {
                LanternPalette(
                    isLight = false,
                    highContrast = true,
                    sceneBackground = Color(0xFF000000),
                    vignetteEdge = Color(0xFF000000),
                    ambientTint = Color.Transparent,
                    surfaceElevated = Color(0xFF1B1C22),
                    surfaceDim = Color(0xFF101116),
                    lampAmber = Color(0xFFFFC168),
                    lampCore = Color(0xFFFFF6DE),
                    sentGlassBase = Color(0xFF473015),
                    sentGlassEdge = Color(0xFFFFCE85),
                    receivedGlassBase = Color(0xFF1E2630),
                    receivedGlassEdge = Color(0xFF9FB0C4),
                    aiGlassBase = Color(0xFF1B3042),
                    aiGlassEdge = Color(0xFFAAD2EE),
                    assistantGlassBase = Color(0xFF2A2638),
                    textPrimary = Color(0xFFFFFFFF),
                    textSecondary = Color(0xFFD6DAE2),
                    textOnSent = Color(0xFFFFF4E3),
                    textOnReceived = Color(0xFFF2F6FA),
                    textOnAi = Color(0xFFEAF5FD),
                    hairline = Color(0xFF6B707B),
                    danger = Color(0xFFFF897D),
                    success = Color(0xFF7CE39E)
                )
            }
        }

        val dynamicAccent: Color? = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (useLight) dynamicLightColorScheme(context).primary
            else dynamicDarkColorScheme(context).primary
        } else null

        if (useLight) {
            // Dawn-lit scene keeping identical physical structure
            return LanternPalette(
                isLight = true,
                highContrast = false,
                sceneBackground = Color(0xFFEAE3D8),
                vignetteEdge = Color(0xFFCBBFAF),
                ambientTint = Color(0x28F2C794),
                surfaceElevated = Color(0xFFF5EFE6),
                surfaceDim = Color(0xFFE1D8CA),
                lampAmber = dynamicAccent ?: Color(0xFFCC8032),
                lampCore = Color(0xFFFFF1D0),
                sentGlassBase = Color(0xD8E8C089),
                sentGlassEdge = Color(0xFFFFF0D2),
                receivedGlassBase = Color(0xD6CBD3DC),
                receivedGlassEdge = Color(0xFFF2F5F8),
                aiGlassBase = Color(0xFFFFF8EC),
                aiGlassEdge = Color(0xFF8A5A16),
                assistantGlassBase = Color(0xFFD9D0E2),
                textPrimary = Color(0xFF1D1813),
                textSecondary = Color(0xFF544B41),
                textOnSent = Color(0xFF221608),
                textOnReceived = Color(0xFF182028),
                textOnAi = Color(0xFF1C1814),
                hairline = Color(0x333A2E20),
                danger = Color(0xFFA63226),
                success = Color(0xFF286B3E)
            )
        }

        val ambientTint = if (lockNightScene) {
            Color(0x00000000)
        } else when (hour) {
            in 5..8 -> Color(0x1EE6A88A)   // faint dawn warmth
            in 17..20 -> Color(0x24C47C4A) // soft dusk glow
            else -> Color(0x0A10141E)      // deep night
        }

        val bg = if (lockNightScene) {
            Color(0xFF09090C)
        } else when (hour) {
            in 5..8 -> Color(0xFF110F14)
            in 17..20 -> Color(0xFF120D0C)
            else -> Color(0xFF09090C)
        }

        return LanternPalette(
            isLight = false,
            highContrast = false,
            sceneBackground = bg,
            vignetteEdge = Color(0xFF030305),
            ambientTint = ambientTint,
            surfaceElevated = Color(0xFF23252F),
            surfaceDim = Color(0xFF171820),
            lampAmber = dynamicAccent ?: Color(0xFFE5A456),
            lampCore = Color(0xFFFFF0CF),
            sentGlassBase = Color(0xFF60411D),
            sentGlassEdge = Color(0xFFF3C685),
            receivedGlassBase = Color(0xFF303B4B),
            receivedGlassEdge = Color(0xFF8C9EB2),
            aiGlassBase = Color(0xFF27455F),
            aiGlassEdge = Color(0xFFA4CBE8),
            assistantGlassBase = Color(0xC72C2638),
            textPrimary = Color(0xFFF3E9DA),
            textSecondary = Color(0xFFB3ABA0),
            textOnSent = Color(0xFFFAF0E1),
            textOnReceived = Color(0xFFE7EDF4),
            textOnAi = Color(0xFFE8F4FC),
            hairline = Color(0x40F3E5CE),
            danger = Color(0xFFE07368),
            success = Color(0xFF7EC99A)
        )
    }
}
