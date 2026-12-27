package com.vaultkeeper.app.presentation.settings

import androidx.lifecycle.ViewModel
import com.vaultkeeper.app.security.LockSettings
import com.vaultkeeper.app.security.LockTimeout
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

// LEARN: Only here so that the screen stays free of Hilt and of preferences. The setting itself is
// read by AutoLock each time the app leaves the screen, straight from LockSettings, so there is
// nothing to notify and no way for the two to hold different values.
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val lockSettings: LockSettings,
) : ViewModel() {

    private val _lockTimeout = MutableStateFlow(lockSettings.timeout)
    val lockTimeout: StateFlow<LockTimeout> = _lockTimeout.asStateFlow()

    fun onLockTimeoutChosen(timeout: LockTimeout) {
        lockSettings.timeout = timeout
        _lockTimeout.value = timeout
    }
}
