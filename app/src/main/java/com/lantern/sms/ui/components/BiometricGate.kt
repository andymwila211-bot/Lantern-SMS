package com.lantern.sms.ui.components

import com.lantern.sms.ui.skins.screenBackground
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.lantern.sms.ui.theme.LocalLanternPalette

@Composable
fun BiometricGate(
    activity: FragmentActivity,
    onUnlocked: () -> Unit,
    onFallbackUnlock: (String) -> Unit
) {
    val palette = LocalLanternPalette.current

    fun promptAuth() {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val manager = BiometricManager.from(activity)
        if (manager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            onFallbackUnlock("No screen lock or biometric enrolled on device.")
            return
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onUnlocked()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Lantern SMS")
            .setSubtitle("Verify your identity to view messages")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    LaunchedEffect(Unit) { promptAuth() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Lantern SMS is locked",
            style = MaterialTheme.typography.headlineMedium,
            color = palette.textPrimary
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Use fingerprint, face, or device PIN to unlock.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { promptAuth() },
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.lampAmber,
                contentColor = Color(0xFF1A1106)
            )
        ) {
            Text("Unlock")
        }
    }
}
