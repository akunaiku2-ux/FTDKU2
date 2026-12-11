package com.custom.teldrive.nativeapp.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.custom.teldrive.nativeapp.data.config.WorkspaceProfile
import com.custom.teldrive.nativeapp.data.prefs.AppPreferences
import com.custom.teldrive.nativeapp.data.repo.WorkspaceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Settings: teldrive tuning + Android app preferences (grouped M3 cards). */
class SettingsViewModel(
    private val repository: WorkspaceRepository,
    private val preferences: AppPreferences
) : ViewModel() {

    data class SettingsUiState(
        val biometricLock: Boolean = false,
        val flagSecure: Boolean = false,
        val lanSharing: Boolean = false,
        val uploadThreads: Int = 8,
        val downloadReadParallel: Int = 4,
        val autoBackupEnabled: Boolean = true,
        val activeProfile: WorkspaceProfile? = null
    )

    private val _ui = MutableStateFlow(SettingsUiState())
    val ui: StateFlow<SettingsUiState> = _ui.asStateFlow()

    init {
        // Durable app preferences: biometric lock / FLAG_SECURE survive restarts.
        viewModelScope.launch {
            preferences.flow.collect { prefs ->
                _ui.value = _ui.value.copy(
                    biometricLock = prefs.biometricLock,
                    flagSecure = prefs.flagSecure,
                    autoBackupEnabled = prefs.autoBackup
                )
            }
        }
        viewModelScope.launch {
            repository.observeProfiles().collect { profiles ->
                val active = profiles.firstOrNull()
                _ui.value = _ui.value.copy(
                    activeProfile = active,
                    lanSharing = active?.lanSharing ?: false,
                    uploadThreads = active?.uploadThreads ?: 8,
                    downloadReadParallel = active?.downloadReadParallel ?: 4
                )
            }
        }
    }

    fun setBiometricLock(enabled: Boolean) {
        _ui.value = _ui.value.copy(biometricLock = enabled)
        viewModelScope.launch { preferences.setBiometricLock(enabled) }
    }

    fun setFlagSecure(enabled: Boolean) {
        _ui.value = _ui.value.copy(flagSecure = enabled)
        viewModelScope.launch { preferences.setFlagSecure(enabled) }
    }

    fun setLanSharing(enabled: Boolean) {
        _ui.value = _ui.value.copy(lanSharing = enabled)
        persistProfile { it.copy(lanSharing = enabled) }
    }

    fun setUploadThreads(value: Int) {
        _ui.value = _ui.value.copy(uploadThreads = value)
        persistProfile { it.copy(uploadThreads = value.coerceIn(1, 32)) }
    }

    fun setDownloadReadParallel(value: Int) {
        _ui.value = _ui.value.copy(downloadReadParallel = value)
        persistProfile { it.copy(downloadReadParallel = value.coerceIn(1, 32)) }
    }

    fun setAutoBackup(enabled: Boolean) {
        _ui.value = _ui.value.copy(autoBackupEnabled = enabled)
        viewModelScope.launch { preferences.setAutoBackup(enabled) }
    }

    private fun persistProfile(transform: (WorkspaceProfile) -> WorkspaceProfile) {
        val active = _ui.value.activeProfile ?: return
        viewModelScope.launch {
            repository.save(transform(active))
        }
    }
}
