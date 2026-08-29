package com.vaultkeeper.app.presentation.credential.form

import android.util.Patterns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.usecase.AddCredentialUseCase
import com.vaultkeeper.app.domain.usecase.UpdateCredentialUseCase
import com.vaultkeeper.app.security.PasswordGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Everything the form renders. One immutable object, so a partial update cannot desynchronise. */
data class CredentialFormState(
    val siteName: String = "",
    val siteUrl: String = "",
    val username: String = "",
    val password: String = "",
    val urlError: String? = null,
    val loading: Boolean = false,
    val editing: Boolean = false,
) {
    /** The URL is optional; a blank one is valid, a malformed one is not. */
    val canSave: Boolean
        get() = username.isNotBlank() && password.isNotBlank() && urlError == null
}

// LEARN: One ViewModel serving both add and edit, distinguished only by whether it was given an id.
// The form state lives here rather than in the composable because it must survive a rotation and
// because loading an existing credential is asynchronous -- but note that means this object holds
// a plaintext password for as long as the form is open. That is bounded by the ViewModel being
// scoped to this navigation entry: popping back to the list clears it. It is never written
// anywhere in this form; the repository encrypts on the way to storage.
@HiltViewModel
class CredentialFormViewModel @Inject constructor(
    private val repository: CredentialRepository,
    private val addCredential: AddCredentialUseCase,
    private val updateCredential: UpdateCredentialUseCase,
    private val passwordGenerator: PasswordGenerator,
) : ViewModel() {

    private val _state = MutableStateFlow(CredentialFormState())
    val state: StateFlow<CredentialFormState> = _state.asStateFlow()

    private val _saved = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** One-shot "the write succeeded, pop back" -- SharedFlow so a rotation cannot re-fire it. */
    val saved: SharedFlow<Unit> = _saved.asSharedFlow()

    private var editingId: Long? = null
    private var createdAt: Long = 0L

    /**
     * Loads an existing credential, or does nothing for the add case.
     *
     * Guarded against running twice so a recomposition cannot discard the user's edits by
     * reloading the stored values on top of them.
     */
    fun load(credentialId: Long?) {
        if (credentialId == null || editingId != null) return
        editingId = credentialId

        viewModelScope.launch {
            _state.update { it.copy(loading = true, editing = true) }
            val existing = repository.getById(credentialId)
            if (existing == null) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            createdAt = existing.createdAtEpochMillis
            _state.value = CredentialFormState(
                siteName = existing.siteName,
                siteUrl = existing.siteUrl.orEmpty(),
                username = existing.username,
                password = existing.password,
                editing = true,
            )
        }
    }

    fun onSiteNameChange(value: String) = _state.update { it.copy(siteName = value) }

    fun onUsernameChange(value: String) = _state.update { it.copy(username = value) }

    fun onPasswordChange(value: String) = _state.update { it.copy(password = value) }

    fun onSiteUrlChange(value: String) = _state.update {
        it.copy(siteUrl = value, urlError = validateUrl(value))
    }

    fun onGeneratePassword() = _state.update { it.copy(password = passwordGenerator.generate()) }

    fun onSave() {
        val current = _state.value
        if (!current.canSave || current.loading) return

        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val credential = Credential(
                id = editingId ?: Credential.NO_ID,
                siteName = current.siteName.trim(),
                siteUrl = current.siteUrl.trim().ifBlank { null },
                username = current.username.trim(),
                password = current.password,
                // Preserved rather than restamped -- the use-case refuses to invent a creation
                // date, and losing it would corrupt the "oldest updated" ordering.
                createdAtEpochMillis = createdAt,
            )

            if (editingId == null) addCredential(credential) else updateCredential(credential)
            _saved.emit(Unit)
        }
    }

    /**
     * Patterns.WEB_URL is the platform's own web-address matcher, so the app agrees with what
     * Android itself treats as a link rather than inventing a private regex that will disagree
     * with the browser at the edges.
     */
    private fun validateUrl(value: String): String? = when {
        value.isBlank() -> null
        Patterns.WEB_URL.matcher(value).matches() -> null
        else -> "Not a valid URL"
    }
}
