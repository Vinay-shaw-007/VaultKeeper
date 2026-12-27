package com.vaultkeeper.app.presentation.credential.form

import android.util.Patterns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialField
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.model.CredentialInfo
import com.vaultkeeper.app.domain.model.CredentialMatching
import com.vaultkeeper.app.domain.model.DuplicateMatch
import com.vaultkeeper.app.domain.model.StoredCredential
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.usecase.AddCredentialUseCase
import com.vaultkeeper.app.domain.usecase.FindDuplicateCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialGroupsUseCase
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
    /** The group this credential will be filed under; null is ungrouped. */
    val group: CredentialGroup? = null,
    /**
     * The groups that exist to choose from.
     *
     * LEARN: When this is empty the form shows no group control at all -- no field, no label, no
     * helper text. Groups are made on the manage screen, so a picker here with nothing in it could
     * not even be used, and every row a form carries that the user cannot act on is clutter that
     * pushes the fields they came for further down the screen.
     */
    val availableGroups: List<CredentialGroup> = emptyList(),
    val duplicatePrompt: DuplicatePrompt? = null,
    val urlError: String? = null,
    val loading: Boolean = false,
    val editing: Boolean = false,
    /**
     * Whether the stored values are in the fields yet. Only means something when editing: until
     * then the fields are blank, and showing them would look like an entry that had lost its data.
     */
    val stored: Boolean = false,
    /** The entry is here but its password could not be decrypted, so it has to be typed again. */
    val passwordUnreadable: Boolean = false,
) {
    /** The URL is optional; a blank one is valid, a malformed one is not. */
    val canSave: Boolean
        get() = username.isNotBlank() && password.isNotBlank() && urlError == null
}

/**
 * What the duplicate dialog needs to explain itself.
 *
 * Carries the match rather than a pre-rendered message so the screen can phrase it: which criteria
 * fired, what an update would change, and whether updating is even on offer.
 */
data class DuplicatePrompt(
    val primary: DuplicateMatch,
    /** How many further matches were found beyond [primary]; usually zero. */
    val others: Int,
    val changes: Set<CredentialField>,
    val canUpdate: Boolean,
) {
    /** Nothing to write: every field already matches the stored credential. */
    val identical: Boolean
        get() = changes.isEmpty()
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
    private val findDuplicates: FindDuplicateCredentialsUseCase,
    private val updateCredential: UpdateCredentialUseCase,
    private val getCredentialGroups: GetCredentialGroupsUseCase,
    private val passwordGenerator: PasswordGenerator,
) : ViewModel() {

    private val _state = MutableStateFlow(CredentialFormState())
    val state: StateFlow<CredentialFormState> = _state.asStateFlow()

    private val _saved = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** One-shot "the write succeeded, pop back" -- SharedFlow so a rotation cannot re-fire it. */
    val saved: SharedFlow<Unit> = _saved.asSharedFlow()

    private var editingId: Long? = null
    private var createdAt: Long = 0L

    /** Held across the dialog so the three answers act on exactly what was validated. */
    private var pendingCandidate: Credential? = null

    // Collected for the whole life of the form rather than while-subscribed, because the picker
    // needs the list the instant it is opened and this ViewModel dies with the screen anyway.
    // Groups are not secrets -- unlike the list screen's credentials, nothing here holds a
    // decrypted password open.
    //
    // The selection is reconciled on every emission because groups are managed on a *different*
    // screen: a group chosen here can be deleted from under this form while it sits in the
    // backstack, and saving against a deleted group would fail on the foreign key. Falling back to
    // ungrouped is the recovery, and it is visible -- the picker simply reads "No group" again.
    init {
        viewModelScope.launch {
            getCredentialGroups().collect { groups ->
                _state.update { current ->
                    val selected = current.group?.let { chosen ->
                        groups.firstOrNull { it.id == chosen.id }
                    }
                    current.copy(availableGroups = groups, group = selected)
                }
            }
        }
    }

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
            val stored = repository.getById(credentialId)
            if (stored == null) {
                _state.update { it.copy(loading = false, stored = true) }
                return@launch
            }
            // With the password unreadable the field stays empty and Save stays off until there is
            // a new one, so a damaged entry can be repaired here but not saved with no password.
            val existing: CredentialInfo = when (stored) {
                is StoredCredential.Readable -> stored.credential
                is StoredCredential.Damaged -> stored.summary
            }
            createdAt = existing.createdAtEpochMillis
            // copy() rather than a fresh CredentialFormState: the groups collector may already have
            // filled availableGroups, and building a new object from scratch would silently throw
            // that away and leave the picker empty until the next database emission.
            _state.update {
                it.copy(
                    siteName = existing.siteName,
                    siteUrl = existing.siteUrl.orEmpty(),
                    username = existing.username,
                    password = (stored as? StoredCredential.Readable)?.credential?.password.orEmpty(),
                    passwordUnreadable = stored is StoredCredential.Damaged,
                    group = existing.group,
                    urlError = null,
                    loading = false,
                    editing = true,
                    stored = true,
                )
            }
        }
    }

    fun onSiteNameChange(value: String) = _state.update { it.copy(siteName = value) }

    fun onUsernameChange(value: String) = _state.update { it.copy(username = value) }

    fun onPasswordChange(value: String) = _state.update { it.copy(password = value) }

    /** Picks an existing group, or null to leave the credential ungrouped. Never creates one. */
    fun onGroupChange(group: CredentialGroup?) = _state.update { it.copy(group = group) }

    fun onSiteUrlChange(value: String) = _state.update {
        it.copy(siteUrl = value, urlError = validateUrl(value))
    }

    fun onGeneratePassword() = _state.update { it.copy(password = passwordGenerator.generate()) }

    /**
     * Validates, then checks for an existing credential that looks like this one before writing.
     *
     * LEARN: The check runs here, on save, rather than live as the user types. A warning that
     * appears halfway through a username is noise -- the entry is not finished, so it cannot yet be
     * a duplicate of anything -- and it would run a query per keystroke against an encrypted
     * database. Save is also the moment the question is actually being asked.
     */
    fun onSave() {
        val current = _state.value
        if (!current.canSave || current.loading) return

        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val candidate = buildCandidate(current)

            val matches = findDuplicates(candidate)
            if (matches.isEmpty()) {
                persist(candidate)
                return@launch
            }

            // Matching needs no password, but saying what an update would change does, so exactly
            // one is decrypted: the entry the dialog is about to show. Null means it was deleted
            // since the search ran, in which case there is no longer anything to warn about.
            val primary = matches.first()
            val stored = repository.getById(primary.existing.id)
            if (stored == null) {
                persist(candidate)
                return@launch
            }

            pendingCandidate = candidate
            _state.update {
                it.copy(
                    loading = false,
                    duplicatePrompt = DuplicatePrompt(
                        primary = primary,
                        others = matches.size - 1,
                        changes = CredentialMatching.changedFields(candidate, stored),
                        // LEARN: Offered on add, withheld on edit, and the asymmetry is not an
                        // oversight. On add, "update the existing one" is unambiguous: there is one
                        // stored row and the typed values replace it. While editing row A into
                        // something that collides with row B, it would mean writing A's content
                        // over B -- leaving A unchanged and the user's edit unapplied -- or merging
                        // the two, which silently deletes a credential. This app deletes nothing
                        // silently (see the undo window and import's merge), so edit gets the
                        // warning and the choice to proceed, not a destructive shortcut.
                        canUpdate = editingId == null,
                    ),
                )
            }
        }
    }

    /** Write the new credential anyway, duplicate or not -- two similar entries can be legitimate. */
    fun onSaveAnyway() {
        val candidate = pendingCandidate ?: return
        pendingCandidate = null
        _state.update { it.copy(duplicatePrompt = null, loading = true) }

        viewModelScope.launch { persist(candidate) }
    }

    /**
     * Write the typed values onto the credential this one duplicates.
     *
     * The matched row's id and creation date are kept, so this is genuinely an update of that
     * credential rather than a delete and re-add: it stays in place in the list, and "created three
     * years ago" survives. UpdateCredentialUseCase moves updatedAt forward.
     */
    fun onUpdateExisting() {
        val candidate = pendingCandidate ?: return
        val existing = _state.value.duplicatePrompt?.primary?.existing ?: return
        pendingCandidate = null
        _state.update { it.copy(duplicatePrompt = null, loading = true) }

        viewModelScope.launch {
            updateCredential(
                candidate.copy(
                    id = existing.id,
                    createdAtEpochMillis = existing.createdAtEpochMillis,
                ),
            )
            _saved.emit(Unit)
        }
    }

    /** Back to the form with everything still typed in, so nothing is lost by looking. */
    fun onDismissDuplicate() {
        pendingCandidate = null
        _state.update { it.copy(duplicatePrompt = null, loading = false) }
    }

    private suspend fun persist(candidate: Credential) {
        if (editingId == null) addCredential(candidate) else updateCredential(candidate)
        _saved.emit(Unit)
    }

    private fun buildCandidate(current: CredentialFormState) = Credential(
        id = editingId ?: Credential.NO_ID,
        siteName = current.siteName.trim(),
        siteUrl = current.siteUrl.trim().ifBlank { null },
        username = current.username.trim(),
        password = current.password,
        // Whatever was picked, which is always a group that already exists -- this form has no way
        // to invent one, and the mapper writes only its id.
        group = current.group,
        // Preserved rather than restamped -- the use-case refuses to invent a creation date, and
        // losing it would corrupt the "oldest updated" ordering.
        createdAtEpochMillis = createdAt,
    )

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
