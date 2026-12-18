package com.ytmalarm.app.ui.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@Immutable
data class SettingsUiState(
    val permissions: AlarmPermissionsStatus = AlarmPermissionsStatus(),
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val permissionsChecker: AlarmPermissionsChecker,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SettingsUiState(permissions = permissionsChecker.check()),
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    fun refreshPermissions() {
        _uiState.value = SettingsUiState(permissions = permissionsChecker.check())
    }
}
