package com.vaultkeeper.app.presentation.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.security.BiometricHelper
import com.vaultkeeper.app.security.PinManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

// LEARN: Only the seam that gives the lock screen's gate a lifetime. The gate has to survive a
// rotation, or turning the phone would forget that a PIN was being checked, and it needs a scope
// that ends with the screen. Everything it does is in UnlockGate, which the export prompt shares.
@HiltViewModel
class LockViewModel @Inject constructor(
    pinManager: PinManager,
    biometricHelper: BiometricHelper,
) : ViewModel() {

    val gate = UnlockGate(pinManager, biometricHelper, viewModelScope)
}
