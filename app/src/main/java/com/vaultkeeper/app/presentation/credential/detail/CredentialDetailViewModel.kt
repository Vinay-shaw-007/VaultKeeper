package com.vaultkeeper.app.presentation.credential.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.security.SecureClipboard
import com.vaultkeeper.app.domain.repository.CredentialRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

// LEARN: Note what this ViewModel does *not* own: the 30-second clipboard countdown. It used to,
// and that was a bug -- viewModelScope dies when the user navigates back, so pressing back after
// copying silently cancelled the wipe and left the password on the clipboard indefinitely. The
// timer now lives in the application-scoped SecureClipboard, and this class only asks for a copy.
// The general rule it illustrates: a security deadline must outlive the UI that triggered it.
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CredentialDetailViewModel @Inject constructor(
    private val repository: CredentialRepository,
    private val clipboard: SecureClipboard,
) : ViewModel() {

    private val credentialId = MutableStateFlow<Long?>(null)

    // LEARN: Observed, not fetched once. A one-shot load looked fine until an edit was saved and
    // the user pressed back: this screen is still on the back stack, so its ViewModel survives and
    // kept showing the values from before the edit. Reading the row as a Flow means the same
    // Room-emits-on-write mechanism that drives the list also drives this screen, and there is no
    // "reload after editing" call for a future code path to forget.
    val credential: StateFlow<Credential?> = credentialId
        .filterNotNull()
        .flatMapLatest { id -> repository.observeById(id) }
        .stateIn(
            scope = viewModelScope,
            // Same reasoning as the list: this object holds a decrypted password, so the cache is
            // released shortly after the screen stops observing it.
            started = SharingStarted.WhileSubscribed(CACHE_TIMEOUT_MILLIS),
            initialValue = null,
        )

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun load(id: Long?) {
        credentialId.value = id
    }

    fun copyUsername() {
        val username = credential.value?.username ?: return
        clipboard.copyOrdinary(username)
        _message.value = "Username copied"
    }

    fun copyPassword() {
        val password = credential.value?.password ?: return
        clipboard.copySecret(password)
        _message.value = "Password copied. Clipboard clears in 30s."
    }

    fun consumeMessage() {
        _message.value = null
    }

    private companion object {
        const val CACHE_TIMEOUT_MILLIS = 5_000L
    }
}
