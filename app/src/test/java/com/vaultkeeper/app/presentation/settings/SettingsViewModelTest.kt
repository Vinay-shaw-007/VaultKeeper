package com.vaultkeeper.app.presentation.settings

import com.vaultkeeper.app.security.LockSettings
import com.vaultkeeper.app.security.LockTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsViewModelTest {

    private val settings = object : LockSettings {
        override var timeout = LockTimeout.FIVE_MINUTES
    }

    @Test
    fun `it shows the stored choice, and stores a new one`() {
        val viewModel = SettingsViewModel(settings)
        assertEquals(LockTimeout.FIVE_MINUTES, viewModel.lockTimeout.value)

        viewModel.onLockTimeoutChosen(LockTimeout.IMMEDIATELY)

        assertEquals(LockTimeout.IMMEDIATELY, viewModel.lockTimeout.value)
        assertEquals(LockTimeout.IMMEDIATELY, settings.timeout)
    }
}
