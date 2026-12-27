package com.vaultkeeper.app.presentation.autofill

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.autofill.PickedLogin
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.repository.AutofillLinkRepository
import com.vaultkeeper.app.domain.usecase.FindAutofillCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.RevealPasswordUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AutofillPickerState(
    /** Whether the vault has been read. Until then empty lists mean nothing. */
    val loaded: Boolean = false,
    val matched: List<CredentialSummary> = emptyList(),
    val all: List<CredentialSummary> = emptyList(),
    val query: String = "",
    /** The user asked to see past the matches. */
    val expanded: Boolean = false,
    /** A login has been picked and its password is being decrypted. */
    val opening: Boolean = false,
    /** The name of an entry that was picked and could not be read. */
    val unreadable: String? = null,
    /** Whether there is a way to recognise this app or website again. */
    val canRemember: Boolean = false,
    /** Whether a login that did not match should be suggested here once it has been picked. */
    val remember: Boolean = true,
) {
    /** Everything is listed: because the user asked, is searching, or because nothing matched. */
    val showingAll: Boolean get() = expanded || matched.isEmpty() || query.isNotBlank()

    val visible: List<CredentialSummary>
        get() {
            val words = query.trim()
            return when {
                words.isNotEmpty() -> all.filter { it.mentions(words) }
                showingAll -> all
                else -> matched
            }
        }

    private fun CredentialSummary.mentions(words: String): Boolean =
        listOf(siteName, siteUrl, username, group?.name).any { it.orEmpty().contains(words, ignoreCase = true) }
}

// LEARN: The list of logins somebody chooses from when another app wants filling. It is in here and
// not in Android's dropdown because everything in that dropdown passes through the other app -- see
// AutofillResponseBuilder. This list passes through nobody.
//
// Matches come first and the rest is one tap away, never the other way round. Matching an app to a
// website is a guess that misses a predictable class of apps, most banks among them, so there has
// to be a way to the whole vault. But a list presented as though it matched would teach people that
// VaultKeeper vouches for the app asking, and it cannot.
//
// Picking from the full list is also the moment the guess can be put right, so what is picked there
// is remembered for this app unless the user unticks the box. It can be taken back on the login's
// own page.
@HiltViewModel
class AutofillPickerViewModel @Inject constructor(
    private val findCredentials: FindAutofillCredentialsUseCase,
    private val revealPassword: RevealPasswordUseCase,
    private val links: AutofillLinkRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AutofillPickerState())
    val state: StateFlow<AutofillPickerState> = _state.asStateFlow()

    // A channel, so that a login picked just as the phone is turned waits for the new activity
    // instead of being handed to the one that is going away.
    private val _picked = Channel<PickedLogin>(Channel.CONFLATED)

    /** The login to fill, with its password. At most one. */
    val picked: Flow<PickedLogin> = _picked.receiveAsFlow()

    private var started = false

    /** What would be stored to remember this place, or null if it cannot be. */
    private var link: AutofillLink? = null

    /** Reads the vault for [target], once. */
    fun load(target: AutofillTarget, appName: String?) {
        if (started) return
        started = true
        link = AutofillLink.to(target, appName)
        _state.update { it.copy(canRemember = link != null) }
        viewModelScope.launch {
            val matched = findCredentials(target)
            val all = findCredentials.all()
            _state.update { it.copy(loaded = true, matched = matched, all = all) }
        }
    }

    fun onQueryChange(query: String) = _state.update { it.copy(query = query) }

    fun onShowAll() = _state.update { it.copy(expanded = true) }

    fun onRememberChange(remember: Boolean) = _state.update { it.copy(remember = remember) }

    fun onPick(credential: CredentialSummary) {
        if (_state.value.opening) return
        _state.update { it.copy(opening = true, unreadable = null) }
        viewModelScope.launch {
            val password = revealPassword(credential.id)
            if (password == null) {
                _state.update { it.copy(opening = false, unreadable = credential.fullName) }
            } else {
                remember(credential)
                _picked.send(PickedLogin(credential.username, password))
            }
        }
    }

    /** Stored before the login is handed over, because handing it over closes this screen. */
    private suspend fun remember(credential: CredentialSummary) {
        val link = link ?: return
        val current = _state.value
        when {
            current.matched.any { it.id == credential.id } -> links.recognise(credential.id, link)
            current.remember -> links.add(credential.id, link)
        }
    }
}
