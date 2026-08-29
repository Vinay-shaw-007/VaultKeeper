package com.vaultkeeper.app.presentation.credential.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.usecase.DeleteCredentialUseCase
import com.vaultkeeper.app.domain.usecase.SearchCredentialsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The four orderings offered by the sort menu. */
enum class SortOrder(val label: String) {
    NAME_ASC("Name (A-Z)"),
    NAME_DESC("Name (Z-A)"),
    UPDATED_RECENT("Recently updated"),
    UPDATED_OLDEST("Oldest updated"),
    ;

    fun sort(credentials: List<Credential>): List<Credential> = when (this) {
        NAME_ASC -> credentials.sortedBy { it.displayName.lowercase() }
        NAME_DESC -> credentials.sortedByDescending { it.displayName.lowercase() }
        UPDATED_RECENT -> credentials.sortedByDescending { it.updatedAtEpochMillis }
        UPDATED_OLDEST -> credentials.sortedBy { it.updatedAtEpochMillis }
    }
}

// LEARN: What combine() does and why it beats reloading by hand. combine() takes several Flows and
// produces a new one that re-emits whenever *any* input changes, always pairing the latest value
// from each. Here three independent sources -- the database, the search box, and the sort menu --
// feed one derived list, so changing the sort order re-renders without re-querying SQLite, and a
// row edited on another screen redraws without the list knowing an edit happened.
//
// The alternative is a refresh() the UI calls after every mutation. That is where stale-list bugs
// live: someone adds a code path that writes to the vault and forgets the refresh, and the list is
// silently wrong. With combine there is no call to forget -- correctness is structural.
//
// The search query drives the query itself through flatMapLatest rather than filtering in memory:
// flatMapLatest cancels the previous database Flow when the next keystroke arrives, so a fast
// typist never has stale results race the current ones, and the filtering happens in SQL where
// SQLCipher only decrypts the pages that match.
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CredentialListViewModel @Inject constructor(
    private val searchCredentials: SearchCredentialsUseCase,
    private val deleteCredential: DeleteCredentialUseCase,
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortOrder = MutableStateFlow(SortOrder.NAME_ASC)
    val sortOrder: StateFlow<SortOrder> = _sortOrder.asStateFlow()

    /** The credential awaiting the undo window, hidden from the list but not yet deleted. */
    private val _pendingDeletion = MutableStateFlow<Credential?>(null)
    val pendingDeletion: StateFlow<Credential?> = _pendingDeletion.asStateFlow()

    private var deletionJob: Job? = null

    val credentials: StateFlow<List<Credential>> = combine(
        _searchQuery.flatMapLatest { query -> searchCredentials(query) },
        _sortOrder,
        _pendingDeletion,
    ) { matches, order, pending ->
        order.sort(matches.filterNot { it.id == pending?.id })
    }.stateIn(
        scope = viewModelScope,
        // WhileSubscribed, not Eagerly: these objects hold decrypted passwords, so the cache is
        // dropped shortly after the screen stops observing rather than living as long as the
        // ViewModel. The 5s grace keeps a rotation from re-querying and re-decrypting.
        started = SharingStarted.WhileSubscribed(CACHE_TIMEOUT_MILLIS),
        initialValue = emptyList(),
    )

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onSortOrderChange(order: SortOrder) {
        _sortOrder.value = order
    }

    /**
     * Hides [credential] and schedules the real delete for [UNDO_WINDOW_MILLIS] later.
     *
     * Nothing is written until the window closes, so undo restores a row that was never removed
     * rather than resurrecting one -- which means an undo cannot fail, and the id, timestamps and
     * ciphertext are all preserved exactly.
     */
    fun requestDelete(credential: Credential) {
        // A second swipe while one is pending must commit the first, or it would be lost silently.
        commitPendingDeletionNow()

        _pendingDeletion.value = credential
        deletionJob = viewModelScope.launch {
            delay(UNDO_WINDOW_MILLIS)
            deleteCredential(credential.id)
            _pendingDeletion.value = null
        }
    }

    fun undoDelete() {
        deletionJob?.cancel()
        deletionJob = null
        _pendingDeletion.value = null
    }

    private fun commitPendingDeletionNow() {
        val pending = _pendingDeletion.value ?: return
        deletionJob?.cancel()
        viewModelScope.launch { deleteCredential(pending.id) }
        _pendingDeletion.value = null
    }

    // LEARN: If the screen is destroyed inside the undo window, viewModelScope is cancelled and the
    // delete never happens -- the row is simply still there next time. That is the deliberate
    // direction to fail in: for a password vault, an undeleted credential is a minor annoyance and
    // a wrongly deleted one may be unrecoverable.

    private companion object {
        const val UNDO_WINDOW_MILLIS = 4_000L
        const val CACHE_TIMEOUT_MILLIS = 5_000L
    }
}
