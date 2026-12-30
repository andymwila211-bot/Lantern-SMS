package com.lantern.sms.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lantern.sms.LanternApp
import com.lantern.sms.data.local.AllowListEntity
import com.lantern.sms.data.local.AppSettingsState
import com.lantern.sms.data.local.ProviderProfileEntity
import com.lantern.sms.data.provider.SimpleContact
import com.lantern.sms.network.SettingsExportImport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(private val app: LanternApp) : ViewModel() {

    val settings: StateFlow<AppSettingsState> = app.preferences.state

    val profiles: StateFlow<List<ProviderProfileEntity>> = app.database.providerProfileDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allowList: StateFlow<List<AllowListEntity>> = app.database.allowListDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _testResult = MutableStateFlow<String?>(null)
    val testResult: StateFlow<String?> = _testResult.asStateFlow()

    private val _testing = MutableStateFlow(false)
    val testing: StateFlow<Boolean> = _testing.asStateFlow()

    private val _contacts = MutableStateFlow<List<SimpleContact>>(emptyList())
    val contacts: StateFlow<List<SimpleContact>> = _contacts.asStateFlow()

    fun updateSettings(block: (AppSettingsState) -> AppSettingsState) {
        app.preferences.update(block)
    }

    fun defaultSystemPrompt(): String = app.preferences.defaultSystemPromptText()
    fun defaultDisclosure(ownerName: String): String = app.preferences.defaultDisclosureFor(ownerName)

    fun saveProfile(
        profile: ProviderProfileEntity,
        apiKey: String?,
        extraHeadersJson: String?
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            app.database.providerProfileDao().upsert(profile)
            if (apiKey != null) {
                app.securePreferences.setApiKey(profile.id, apiKey)
            }
            if (extraHeadersJson != null) {
                app.securePreferences.setExtraHeadersJson(profile.id, extraHeadersJson)
            }
            if (profile.isActive) {
                app.database.providerProfileDao().clearActiveFlags()
                app.database.providerProfileDao().markActive(profile.id)
            }
            if (profile.isFallback) {
                app.database.providerProfileDao().clearFallbackFlags()
                app.database.providerProfileDao().markFallback(profile.id)
            }
        }
    }

    fun setActiveProfile(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            app.database.providerProfileDao().clearActiveFlags()
            app.database.providerProfileDao().markActive(id)
        }
    }

    fun setFallbackProfile(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            app.database.providerProfileDao().clearFallbackFlags()
            app.database.providerProfileDao().markFallback(id)
        }
    }

    fun deleteProfile(profile: ProviderProfileEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            app.securePreferences.deleteApiKey(profile.id)
            app.database.providerProfileDao().delete(profile)
        }
    }

    fun getApiKey(profileId: String): String = app.securePreferences.getApiKey(profileId)
    fun getExtraHeadersJson(profileId: String): String = app.securePreferences.getExtraHeadersJson(profileId)

    fun testConnection(profile: ProviderProfileEntity) {
        viewModelScope.launch {
            _testing.value = true
            _testResult.value = null
            try {
                val res = app.llmClient.testConnection(profile)
                _testResult.value = res.fold(
                    onSuccess = { it },
                    onFailure = { "Error: ${it.message ?: "Connection failed"}" }
                )
            } catch (t: Throwable) {
                _testResult.value = "Error: ${t.message ?: "Connection failed"}"
            } finally {
                _testing.value = false
            }
        }
    }

    fun clearTestResult() {
        _testResult.value = null
    }

    fun exportSettingsJson(): String {
        return SettingsExportImport.exportToJson(
            settings = app.preferences.state.value,
            profiles = profiles.value
        )
    }

    fun importSettingsJson(json: String, onDone: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val res = SettingsExportImport.importFromJson(json)
                val bundle = res.getOrNull()
                if (bundle == null) {
                    onDone("Import failed: ${res.exceptionOrNull()?.message ?: "Invalid settings JSON"}")
                    return@launch
                }
                app.preferences.update(bundle.settingsPatch)
                withContext(Dispatchers.IO) {
                    bundle.profiles.forEach { app.database.providerProfileDao().upsert(it) }
                }
                onDone("Imported settings and ${bundle.profiles.size} profile(s). Add API keys manually.")
            } catch (t: Throwable) {
                onDone("Import failed: ${t.message ?: "Unexpected error"}")
            }
        }
    }

    fun loadContacts() {
        viewModelScope.launch(Dispatchers.IO) {
            _contacts.value = app.contactResolver.loadDeviceContacts()
        }
    }

    fun addAllowListContact(name: String, number: String, groupName: String? = null) {
        viewModelScope.launch {
            app.repository.addToAllowList(name, number, groupName)
        }
    }

    fun toggleAllowListEntry(entry: AllowListEntity, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            app.database.allowListDao().setEnabled(entry.id, enabled)
        }
    }

    fun removeAllowListEntry(entry: AllowListEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            app.database.allowListDao().delete(entry)
        }
    }

    fun clearAutoReplyLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            app.database.autoReplyLogDao().clearAll()
        }
    }

    class Factory(private val app: LanternApp) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(app) as T
        }
    }
}
