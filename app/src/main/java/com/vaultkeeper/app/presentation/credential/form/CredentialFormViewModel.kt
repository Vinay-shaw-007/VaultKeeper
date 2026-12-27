package com.vaultkeeper.app.presentation.credential.form

import android.util.Patterns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialExtras
import com.vaultkeeper.app.domain.model.CredentialField
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.model.CredentialInfo
import com.vaultkeeper.app.domain.model.CredentialMatching
import com.vaultkeeper.app.domain.model.DuplicateMatch
import com.vaultkeeper.app.domain.model.StoredCredential
import com.vaultkeeper.app.domain.password.PasswordRecipe
import com.vaultkeeper.app.domain.repository.AutofillLinkRepository
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.totp.TotpKey
import com.vaultkeeper.app.domain.usecase.AddCredentialUseCase
import com.vaultkeeper.app.domain.usecase.FindAutofillCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.FindDuplicateCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialGroupsUseCase
import com.vaultkeeper.app.domain.usecase.UpdateCredentialUseCase
import com.vaultkeeper.app.security.GeneratorSettings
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
    val notes: String = "",
    /** The one-time code key as it was typed or pasted. */
    val totp: String = "",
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
     * Whether what the form starts from is in the fields yet: the stored entry when editing, or the
     * login that arrived from another app. Until then they are blank, and showing them would look
     * like an entry that had lost its data. Means nothing for a new entry.
     */
    val stored: Boolean = false,
    /** The entry is here but its password could not be decrypted, so it has to be typed again. */
    val passwordUnreadable: Boolean = false,
    /** Notes or a one-time code key that are stored and could not be decrypted. */
    val unreadableExtras: Set<CredentialField> = emptySet(),
) {
    /** What the one-time codes will be made from, or null if nothing usable has been typed. */
    val totpKey: TotpKey? by lazy(LazyThreadSafetyMode.NONE) { TotpKey.parse(totp) }

    val totpError: Boolean get() = totp.isNotBlank() && totpKey == null

    /** The URL is optional; a blank one is valid, a malformed one is not. The same goes for the key. */
    val canSave: Boolean
        get() = username.isNotBlank() && password.isNotBlank() && urlError == null && !totpError

    /**
     * What an edit must leave as it is stored: whatever could not be read and has not been typed
     * again. Saving the empty box over it would destroy notes that may open again tomorrow.
     */
    val keep: Set<CredentialField>
        get() = buildSet {
            if (CredentialField.NOTES in unreadableExtras && notes.isBlank()) add(CredentialField.NOTES)
            if (CredentialField.ONE_TIME_CODE in unreadableExtras && totp.isBlank()) {
                add(CredentialField.ONE_TIME_CODE)
            }
        }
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
//
// It also serves a login that was just typed into another app (CredentialDraft). That is an add with
// two differences. It is complete when it arrives, so the check for an entry like it runs at once
// and not when Save is tapped. And updating that entry changes its password and nothing else: the
// name in the draft is whatever the other app is called, and must not replace the one its owner
// chose, or take it out of its group.
@HiltViewModel
class CredentialFormViewModel @Inject constructor(
    private val repository: CredentialRepository,
    private val addCredential: AddCredentialUseCase,
    private val findDuplicates: FindDuplicateCredentialsUseCase,
    private val findForAutofill: FindAutofillCredentialsUseCase,
    private val links: AutofillLinkRepository,
    private val updateCredential: UpdateCredentialUseCase,
    private val getCredentialGroups: GetCredentialGroupsUseCase,
    private val passwordGenerator: PasswordGenerator,
    private val generatorSettings: GeneratorSettings,
) : ViewModel() {

    private val _state = MutableStateFlow(CredentialFormState())
    val state: StateFlow<CredentialFormState> = _state.asStateFlow()

    private val _saved = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** One-shot "the write succeeded, pop back" -- SharedFlow so a rotation cannot re-fire it. */
    val saved: SharedFlow<Unit> = _saved.asSharedFlow()

    private var editingId: Long? = null
    private var createdAt: Long = 0L

    private var draft: CredentialDraft? = null

    /** Held across the dialog so the three answers act on exactly what was validated. */
    private var pendingCandidate: Credential? = null

    /** What the existing entry would become if the answer is Update. */
    private var pendingUpdate: Update? = null

    /** [credential] over the stored entry with its id, leaving the fields in [keep] alone. */
    private class Update(val credential: Credential, val keep: Set<CredentialField>)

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
            val extras = when (stored) {
                is StoredCredential.Readable ->
                    CredentialExtras(stored.credential.notes, stored.credential.totp, stored.unreadable)
                is StoredCredential.Damaged -> stored.extras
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
                    notes = extras.notes,
                    totp = extras.totp?.toText().orEmpty(),
                    unreadableExtras = extras.unreadable,
                    group = existing.group,
                    urlError = null,
                    loading = false,
                    editing = true,
                    stored = true,
                )
            }
        }
    }

    /** Fills the form with a login that was typed elsewhere, once. */
    fun prefill(draft: CredentialDraft) {
        if (this.draft != null) return
        this.draft = draft
        _state.update {
            it.copy(
                siteName = draft.siteName,
                siteUrl = draft.siteUrl,
                username = draft.username,
                password = draft.password,
                stored = true,
            )
        }
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            // A page for changing a password rarely repeats the username. If there is only one login
            // it can be, that is the one.
            if (draft.username.isBlank()) {
                findForAutofill(draft.target).singleOrNull()?.let { only ->
                    _state.update { it.copy(username = only.username) }
                }
            }
            val current = _state.value
            val asked = current.canSave && askAboutLookAlike(buildCandidate(current))
            if (!asked) _state.update { it.copy(loading = false) }
        }
    }

    fun onSiteNameChange(value: String) = _state.update { it.copy(siteName = value) }

    fun onUsernameChange(value: String) = _state.update { it.copy(username = value) }

    fun onPasswordChange(value: String) = _state.update { it.copy(password = value) }

    fun onNotesChange(value: String) = _state.update { it.copy(notes = value) }

    fun onTotpChange(value: String) = _state.update { it.copy(totp = value) }

    /** Picks an existing group, or null to leave the credential ungrouped. Never creates one. */
    fun onGroupChange(group: CredentialGroup?) = _state.update { it.copy(group = group) }

    fun onSiteUrlChange(value: String) = _state.update {
        it.copy(siteUrl = value, urlError = validateUrl(value))
    }

    /** What the generator was last set to. */
    val generatorRecipe: PasswordRecipe get() = generatorSettings.recipe

    fun generatePassword(recipe: PasswordRecipe): String = passwordGenerator.generate(recipe)

    /** Kept when a password made this way is used, and not for every setting tried on the way. */
    fun onRecipeUsed(recipe: PasswordRecipe) {
        generatorSettings.recipe = recipe
    }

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
            if (!askAboutLookAlike(candidate)) persist(candidate)
        }
    }

    /**
     * Puts up the dialog if the vault already has an entry like [candidate]. False if there is none.
     */
    private suspend fun askAboutLookAlike(candidate: Credential): Boolean {
        val matches = lookAlikes(candidate)
        if (matches.isEmpty()) return false

        // Matching needs no password, but saying what an update would change does, so exactly
        // one is decrypted: the entry the dialog is about to show. Null means it was deleted
        // since the search ran, in which case there is no longer anything to warn about.
        val primary = matches.first()
        val stored = repository.getById(primary.existing.id) ?: return false
        val update = updateOf(primary.existing, candidate)

        pendingCandidate = candidate
        pendingUpdate = update
        _state.update {
            it.copy(
                loading = false,
                duplicatePrompt = DuplicatePrompt(
                    primary = primary,
                    others = matches.size - 1,
                    changes = CredentialMatching.changedFields(update.credential, stored, update.keep),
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
        return true
    }

    /**
     * Entries that look like [candidate], most convincing first.
     *
     * For a login that came from another app, what autofill would suggest there is better evidence
     * than any resemblance between names: the entry may be called something else entirely.
     */
    private suspend fun lookAlikes(candidate: Credential): List<DuplicateMatch> {
        val alike = findDuplicates(candidate)
        val target = draft?.target ?: return alike
        val suggestedThere = findForAutofill(target)
            .filter { it.username.trim().equals(candidate.username, ignoreCase = true) }
            .map {
                DuplicateMatch(
                    existing = it,
                    matchedOnSiteName = false,
                    matchedOnHost = false,
                    matchedOnPlace = true,
                )
            }
        return (suggestedThere + alike).distinctBy { it.existing.id }
    }

    // An empty box is not an instruction to delete. Whoever adds a login again with a new password
    // does not know, or has forgotten, that the entry already there has recovery codes in its notes.
    private fun updateOf(existing: CredentialInfo, candidate: Credential): Update =
        if (draft == null) {
            Update(
                credential = candidate.copy(
                    id = existing.id,
                    createdAtEpochMillis = existing.createdAtEpochMillis,
                ),
                keep = buildSet {
                    if (candidate.notes.isBlank()) add(CredentialField.NOTES)
                    if (candidate.totp == null) add(CredentialField.ONE_TIME_CODE)
                },
            )
        } else {
            Update(
                credential = Credential(
                    id = existing.id,
                    siteName = existing.siteName,
                    // Only where there was none, so that it is found by its address from now on.
                    siteUrl = existing.siteUrl?.ifBlank { null } ?: candidate.siteUrl,
                    username = existing.username,
                    password = candidate.password,
                    group = existing.group,
                    createdAtEpochMillis = existing.createdAtEpochMillis,
                ),
                keep = setOf(CredentialField.NOTES, CredentialField.ONE_TIME_CODE),
            )
        }

    /** Write the new credential anyway, duplicate or not -- two similar entries can be legitimate. */
    fun onSaveAnyway() {
        val candidate = pendingCandidate ?: return
        forgetPending()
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
        val update = pendingUpdate ?: return
        forgetPending()
        _state.update { it.copy(duplicatePrompt = null, loading = true) }

        viewModelScope.launch {
            updateCredential(update.credential, update.keep)
            draft?.link?.let { links.add(update.credential.id, it) }
            _saved.emit(Unit)
        }
    }

    /** Back to the form with everything still typed in, so nothing is lost by looking. */
    fun onDismissDuplicate() {
        forgetPending()
        _state.update { it.copy(duplicatePrompt = null, loading = false) }
    }

    private fun forgetPending() {
        pendingCandidate = null
        pendingUpdate = null
    }

    private suspend fun persist(candidate: Credential) {
        if (editingId == null) addCredential(candidate) else updateCredential(candidate, _state.value.keep)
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
        links = listOfNotNull(draft?.link),
        notes = current.notes.trim(),
        totp = current.totpKey,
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
