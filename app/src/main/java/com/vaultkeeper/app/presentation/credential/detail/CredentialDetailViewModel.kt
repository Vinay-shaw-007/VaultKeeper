package com.vaultkeeper.app.presentation.credential.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.model.CredentialExtras
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.repository.AutofillLinkRepository
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.usecase.RevealPasswordUseCase
import com.vaultkeeper.app.security.SecureClipboard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

// LEARN: Note what this ViewModel does *not* own: the 30-second clipboard countdown. It used to,
// and that was a bug -- viewModelScope dies when the user navigates back, so pressing back after
// copying silently cancelled the wipe and left the password on the clipboard indefinitely. The
// timer now lives in the application-scoped SecureClipboard, and this class only asks for a copy.
// The general rule it illustrates: a security deadline must outlive the UI that triggered it.
//
// It does not hold the password either. The screen used to receive it along with everything else,
// so opening an entry to check its username put a decrypted password in memory for as long as the
// screen was up. Now it is decrypted when someone taps the eye or the copy button, and not before.
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CredentialDetailViewModel @Inject constructor(
    private val repository: CredentialRepository,
    private val revealPassword: RevealPasswordUseCase,
    private val clipboard: SecureClipboard,
    private val linkRepository: AutofillLinkRepository,
) : ViewModel() {

    private val credentialId = MutableStateFlow<Long?>(null)

    private val _loaded = MutableStateFlow(false)

    /** Whether [credential] has been read, so "not found" is never shown for "not read yet". */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    // LEARN: Observed, not fetched once. A one-shot load looked fine until an edit was saved and
    // the user pressed back: this screen is still on the back stack, so its ViewModel survives and
    // kept showing the values from before the edit. Reading the row as a Flow means the same
    // Room-emits-on-write mechanism that drives the list also drives this screen, and there is no
    // "reload after editing" call for a future code path to forget.
    val credential: StateFlow<CredentialSummary?> = credentialId
        .filterNotNull()
        .flatMapLatest { id -> repository.observeById(id) }
        .onEach { _loaded.value = true }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(CACHE_TIMEOUT_MILLIS),
            initialValue = null,
        )

    /** The apps and websites this login is remembered for. */
    val links: StateFlow<List<AutofillLink>> = credentialId
        .filterNotNull()
        .flatMapLatest(linkRepository::observe)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(CACHE_TIMEOUT_MILLIS),
            initialValue = emptyList(),
        )

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun load(id: Long?) {
        credentialId.value = id
    }

    /** No question first: picking the login there once more puts it back. */
    fun forgetLink(link: AutofillLink) {
        val id = credentialId.value ?: return
        viewModelScope.launch {
            linkRepository.remove(id, link)
            _message.value = "No longer suggested in ${link.label}"
        }
    }

    fun copyUsername() {
        val username = credential.value?.username ?: return
        clipboard.copyOrdinary(username)
        _message.value = "Username copied"
    }

    fun copyPassword() {
        viewModelScope.launch {
            val password = readPassword() ?: return@launch
            clipboard.copySecret(password)
            _message.value = "Password copied. Clipboard clears in 30s."
        }
    }

    /**
     * The password, for the caller to show or copy and then drop. Null, with a message for the
     * user, when it cannot be read.
     */
    suspend fun readPassword(): String? {
        val id = credentialId.value ?: return null
        return revealPassword(id).also { password ->
            if (password == null) _message.value = "This password could not be read."
        }
    }

    /** The notes and the one-time code key, for the caller to show and then drop. */
    suspend fun readExtras(): CredentialExtras? = credentialId.value?.let { repository.getExtras(it) }

    fun copyCode(code: String) {
        clipboard.copySecret(code)
        _message.value = "Code copied"
    }

    fun copyNotes(notes: String) {
        clipboard.copySecret(notes)
        _message.value = "Notes copied. Clipboard clears in 30s."
    }

    fun consumeMessage() {
        _message.value = null
    }

    private companion object {
        const val CACHE_TIMEOUT_MILLIS = 5_000L
    }
}
