package com.lantern.sms.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lantern.sms.ui.lantern.RealLamp
import kotlinx.coroutines.delay

/** Start-up screen: the lamp is lit, the name appears, then it gets out of the way. Tap skips it. */
@Composable
fun SplashOverlay(reducedMotion: Boolean) {
    var visible by rememberSaveable { mutableStateOf(true) }
    var leaving by remember { mutableStateOf(false) }
    if (!visible) return

    val light = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) light.animateTo(1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessVeryLow))
    }
    LaunchedEffect(Unit) {
        delay(1400)
        leaving = true
    }
    LaunchedEffect(leaving) {
        if (leaving) {
            fade.animateTo(0f, tween(260))
            visible = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(Color(0xFF0A0A0D))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { leaving = true },
        contentAlignment = Alignment.Center
    ) {
        // same size and place as the window background, so there is no jump when this appears
        RealLamp(flameColor = Color(0xFFFFA63D), modifier = Modifier.size(150.dp, 225.dp), flame = light.value)
        Text(
            text = "Lantern",
            style = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp),
            color = Color(0xFFF3E9DA),
            modifier = Modifier.offset(y = 150.dp).graphicsLayer { alpha = light.value }
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp)
        ) {
            Text("Powered by", style = TextStyle(fontSize = 12.sp, letterSpacing = 0.4.sp), color = Color(0xFF9D948A))
            Text(
                "SOFTCLICKS TECH",
                style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp),
                color = Color(0xFFE5A456)
            )
        }
    }
}
