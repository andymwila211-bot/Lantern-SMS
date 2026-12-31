package com.lantern.sms

import com.lantern.sms.ui.components.SplashOverlay
import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.lantern.sms.diagnostics.CrashReporter
import com.lantern.sms.ui.LanternRoot
import com.lantern.sms.ui.state.AssistantViewModel
import com.lantern.sms.ui.state.MainViewModel
import com.lantern.sms.ui.state.SettingsViewModel

class MainActivity : FragmentActivity() {
    private val app by lazy { application as LanternApp }
    private val mainVm by viewModels<MainViewModel> { MainViewModel.Factory(app) }
    private val assistantVm by viewModels<AssistantViewModel> { AssistantViewModel.Factory(app) }
    private val settingsVm by viewModels<SettingsViewModel> { SettingsViewModel.Factory(app) }

    private val isDefaultSmsState = mutableStateOf(false)
    private val hasSmsPermissionsState = mutableStateOf(false)

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshRoleAndPermissions()
        if (hasSmsPermissionsState.value) {
            runCatching { mainVm.importExistingHistoryIfNeeded() }
                .onFailure { CrashReporter.recordWarning("History", "SMS import failed", it) }
        }
    }

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshRoleAndPermissions()
        if (hasSmsPermissionsState.value) {
            runCatching { mainVm.importExistingHistoryIfNeeded() }
                .onFailure { CrashReporter.recordWarning("History", "SMS import failed", it) }
        }
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Ensure handler is active even if Android restored this activity directly.
        CrashReporter.install(this)

        // If Application.onCreate failed, show the readable diagnostic report instead of crashing.
        app.startupFailure?.let { failure ->
            CrashReporter.showFatalError(this, failure)
            finish()
            return
        }

        runCatching { enableEdgeToEdge() }
            .onFailure { CrashReporter.recordWarning("UI", "enableEdgeToEdge failed", it) }

        refreshRoleAndPermissions()
        runCatching { handleIncomingIntent(intent) }
            .onFailure { CrashReporter.recordWarning("Intent", "Could not process launch intent", it) }

        val fromLauncher = intent?.action == Intent.ACTION_MAIN && intent?.extras == null

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            LanternRoot(
                activity = this,
                app = app,
                windowSizeClass = windowSizeClass,
                mainVm = mainVm,
                assistantVm = assistantVm,
                settingsVm = settingsVm,
                isDefaultSmsApp = isDefaultSmsState.value,
                hasSmsPermissions = hasSmsPermissionsState.value,
                onRequestDefaultSmsRole = { requestDefaultSmsRole() },
                onRequestPermissions = { requestRuntimePermissions() }
            )
            if (fromLauncher) SplashOverlay(reducedMotion = mainVm.settings.value.reducedMotion)
        }

        // Defer system role / permission dialogs until after the first UI frame draws so
        // launch never stalls or crashes before the user sees the app.
        window.decorView.post {
            if (isFinishing || isDestroyed) return@post
            if (!isDefaultSmsState.value) {
                requestDefaultSmsRole()
            } else if (!hasSmsPermissionsState.value) {
                requestRuntimePermissions()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (app.startupFailure != null) return
        runCatching { handleIncomingIntent(intent) }
            .onFailure { CrashReporter.recordWarning("Intent", "Could not process new intent", it) }
    }

    override fun onResume() {
        super.onResume()
        if (app.startupFailure != null) return
        refreshRoleAndPermissions()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val threadId = intent.getLongExtra(EXTRA_OPEN_THREAD_ID, -1L)
        if (threadId > 0L) {
            mainVm.selectConversation(threadId)
            return
        }
        val action = intent.action
        if (action == Intent.ACTION_SENDTO || action == Intent.ACTION_SEND) {
            val scheme = intent.data?.scheme?.lowercase()
            if (scheme in setOf("sms", "smsto", "mms", "mmsto")) {
                val number = intent.data?.schemeSpecificPart?.substringBefore('?')?.trim().orEmpty()
                val body = intent.getStringExtra("sms_body")
                    ?: intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                if (number.isNotEmpty() && body.isNotEmpty()) {
                    mainVm.startNewConversation(number, body)
                }
            }
        }
    }

    private fun refreshRoleAndPermissions() {
        isDefaultSmsState.value = runCatching { checkIsDefaultSmsApp() }
            .onFailure { CrashReporter.recordWarning("Role", "Could not check default SMS role", it) }
            .getOrDefault(false)
        val required = arrayOf(
            Manifest.permission.READ_SMS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_CONTACTS
        )
        hasSmsPermissionsState.value = runCatching {
            required.all {
                ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
            }
        }.getOrDefault(false)
    }

    private fun checkIsDefaultSmsApp(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            rm?.isRoleHeld(RoleManager.ROLE_SMS) == true
        } else {
            Telephony.Sms.getDefaultSmsPackage(this) == packageName
        }
    }

    private fun requestDefaultSmsRole() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS) && !rm.isRoleHeld(RoleManager.ROLE_SMS)) {
                    roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_SMS))
                } else if (rm == null || !rm.isRoleAvailable(RoleManager.ROLE_SMS)) {
                    CrashReporter.recordWarning("Role", "ROLE_SMS is unavailable on this device")
                }
            } else {
                val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).apply {
                    putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, packageName)
                }
                roleLauncher.launch(intent)
            }
        }.onFailure { err ->
            CrashReporter.recordWarning("Role", "Could not open default SMS role prompt", err)
        }
    }

    private fun requestRuntimePermissions() {
        runCatching {
            val perms = mutableListOf(
                Manifest.permission.READ_SMS,
                Manifest.permission.SEND_SMS,
                Manifest.permission.RECEIVE_SMS,
                Manifest.permission.RECEIVE_MMS,
                Manifest.permission.RECEIVE_WAP_PUSH,
                Manifest.permission.READ_CONTACTS
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            permissionsLauncher.launch(perms.toTypedArray())
        }.onFailure { err ->
            CrashReporter.recordWarning("Permissions", "Could not request runtime permissions", err)
        }
    }

    companion object {
        const val EXTRA_OPEN_THREAD_ID = "extra_open_thread_id"
    }
}
