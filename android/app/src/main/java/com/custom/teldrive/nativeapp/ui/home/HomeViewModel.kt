package com.custom.teldrive.nativeapp.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.custom.teldrive.nativeapp.data.config.WorkspaceProfile
import com.custom.teldrive.nativeapp.data.net.DriveStatisticsResponse
import com.custom.teldrive.nativeapp.data.net.TeldriveApi
import com.custom.teldrive.nativeapp.data.repo.WorkspaceRepository
import com.custom.teldrive.nativeapp.engine.EngineState
import com.custom.teldrive.nativeapp.engine.TeldriveEngineCoordinator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class HomeViewModel(
    private val repository: WorkspaceRepository,
    private val engine: TeldriveEngineCoordinator,
    private val apiFactory: () -> TeldriveApi
) : ViewModel() {

    data class HomeUiState(
        val profiles: List<WorkspaceProfile> = emptyList(),
        val activeProfile: WorkspaceProfile? = null,
        val engineState: EngineState = EngineState.Stopped,
        val statistics: DriveStatisticsResponse? = null,
        val loading: Boolean = true
    )

    private val _ui = MutableStateFlow(HomeUiState())
    val ui: StateFlow<HomeUiState> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeProfiles().collect { profiles ->
                _ui.value = _ui.value.copy(
                    profiles = profiles,
                    activeProfile = profiles.firstOrNull { it.authState.name == "READY" }
                        ?: profiles.firstOrNull(),
                    loading = false
                )
            }
        }
        viewModelScope.launch {
            engine.state.collect { state ->
                _ui.value = _ui.value.copy(engineState = state)
                if (state is EngineState.Ready) refreshStatistics()
            }
        }
    }

    fun refreshStatistics() {
        viewModelScope.launch {
            runCatching { apiFactory().driveStatistics() }
                .onSuccess { _ui.value = _ui.value.copy(statistics = it) }
        }
    }

    companion object {
        /** Formats storage sizes cleanly up to TB/PB for 100 TB+ libraries. */
        fun formatSize(bytes: Long): String {
            if (bytes <= 0) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB", "TB", "PB", "EB")
            var value = bytes.toDouble()
            var unit = 0
            while (value >= 1024 && unit < units.size - 1) {
                value /= 1024
                unit++
            }
            return if (value >= 100 || unit == 0) {
                "${value.toInt()} ${units[unit]}"
            } else {
                val formatted = String.format(java.util.Locale.US, "%.1f", value)
                val trimmed = if (formatted.endsWith(".0")) formatted.dropLast(2) else formatted
                "$trimmed ${units[unit]}"
            }
        }
    }
}
