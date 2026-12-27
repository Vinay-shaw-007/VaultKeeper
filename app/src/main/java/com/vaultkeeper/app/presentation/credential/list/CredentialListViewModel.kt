package com.vaultkeeper.app.presentation.credential.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.domain.backup.BackupLog
import com.vaultkeeper.app.domain.backup.BackupReminder
import com.vaultkeeper.app.domain.backup.BackupRules
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.model.CredentialInfo
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.usecase.DeleteCredentialUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialGroupsUseCase
import com.vaultkeeper.app.domain.usecase.RevealPasswordUseCase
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The four orderings offered by the sort menu. */
enum class SortOrder(val label: String) {
    NAME_ASC("Name (A-Z)"),
    NAME_DESC("Name (Z-A)"),
    UPDATED_RECENT("Recently updated"),
    UPDATED_OLDEST("Oldest updated"),
    ;

    fun sort(credentials: List<CredentialSummary>): List<CredentialSummary> = when (this) {
        NAME_ASC -> credentials.sortedBy { it.displayName.lowercase() }
        NAME_DESC -> credentials.sortedByDescending { it.displayName.lowercase() }
        UPDATED_RECENT -> credentials.sortedByDescending { it.updatedAtEpochMillis }
        UPDATED_OLDEST -> credentials.sortedBy { it.updatedAtEpochMillis }
    }
}

/**
 * Which slice of the vault the chip row is showing.
 *
 * LEARN: A sealed interface rather than a nullable String, because the filter has three states and
 * a `String?` can only express two. "Everything" and "only the rows with no group" are different
 * questions, and both are ones a user asks; collapsing them onto null would make one of the two
 * unreachable, and picking which one to lose is not a decision worth making.
 */
sealed interface GroupFilter {

    data object All : GroupFilter

    data object Ungrouped : GroupFilter

    /** Identified by id, not name, so a rename cannot silently empty the filtered list. */
    data class InGroup(val groupId: Long) : GroupFilter

    fun matches(credential: CredentialInfo): Boolean = when (this) {
        All -> true
        Ungrouped -> credential.group == null
        is InGroup -> credential.group?.id == groupId
    }
}

/**
 * Everything the list screen lets the user change about the view rather than about the data.
 *
 * LEARN: One object rather than three MutableStateFlows, and the reason is combine's shape.
 * combine has typed overloads for two to five flows; a sixth silently falls through to the vararg
 * version, where every value arrives as `Any?` and has to be cast by hand -- the sort of code that
 * keeps compiling after someone reorders two arguments. Three inputs today would have become five,
 * one short of that cliff. Folding the view options into a single value keeps the pipeline at
 * three no matter how many switches the top bar grows later.
 */
data class ListOptions(
    val sortOrder: SortOrder = SortOrder.NAME_ASC,
    val filter: GroupFilter = GroupFilter.All,
    val grouped: Boolean = true,
)

/**
 * One group worth of rows, ready to render under a header.
 *
 * [group] is null for the ungrouped bucket. The label that bucket carries on screen ("Ungrouped")
 * is a UI string and stays in the UI, so a group a user actually names "Ungrouped" is still a
 * different section from the rows that have no group at all.
 */
data class CredentialSection(
    val group: CredentialGroup?,
    val credentials: List<CredentialSummary>,
) {

    /**
     * Identifies this section across recompositions and emissions.
     *
     * Prefixed because a group id is a number a credential id could equally be, so the header for
     * group 7 must not collide with the row for credential 7 in a lazy list's keys -- and the same
     * string is what the collapsed set holds, so collapsing survives a rename.
     */
    val key: String
        get() = group?.let { "g:${it.id}" } ?: UNGROUPED_KEY

    companion object {
        const val UNGROUPED_KEY: String = "u:"
    }
}

// LEARN: What combine() does and why it beats reloading by hand. combine() takes several Flows and
// produces a new one that re-emits whenever *any* input changes, always pairing the latest value
// from each. Here three independent sources -- the database, the search box, and the view options
// -- feed one derived list, so changing the sort order re-renders without re-querying SQLite, and a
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
    private val getCredentialGroups: GetCredentialGroupsUseCase,
    private val deleteCredential: DeleteCredentialUseCase,
    private val revealPassword: RevealPasswordUseCase,
    private val backupLog: BackupLog,
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _options = MutableStateFlow(ListOptions())
    val options: StateFlow<ListOptions> = _options.asStateFlow()

    /** The credential awaiting the undo window, hidden from the list but not yet deleted. */
    private val _pendingDeletion = MutableStateFlow<CredentialSummary?>(null)
    val pendingDeletion: StateFlow<CredentialSummary?> = _pendingDeletion.asStateFlow()

    private var deletionJob: Job? = null

    private val rowsRead = MutableStateFlow(false)
    private val groupsRead = MutableStateFlow(false)
    private val reminderRead = MutableStateFlow(false)

    /**
     * Every group in the vault, for the filter chips and so the screen knows whether to offer them.
     *
     * LEARN: The onEach is a reconciliation, not a side effect for its own sake. A group exists
     * only while a credential carries its name, so filtering by "Staging" and then deleting or
     * re-filing the last staging credential leaves the list filtered by something no longer there
     * -- an empty screen with a selected chip the user can no longer see to unselect. Dropping back
     * to All is the recovery, and it belongs here rather than in a LaunchedEffect on the screen:
     * a rule that lives in the UI is a rule the next screen to reuse this ViewModel does not get.
     *
     * It hangs off this flow rather than a collect in init so that it runs only while the screen is
     * watching. A collector in init would hold a database subscription open for the whole life of
     * the ViewModel and quietly defeat the WhileSubscribed below.
     */
    val groups: StateFlow<List<CredentialGroup>> = getCredentialGroups()
        .onEach { available ->
            groupsRead.value = true
            val filter = _options.value.filter
            if (filter is GroupFilter.InGroup && available.none { it.id == filter.groupId }) {
                _options.update { it.copy(filter = GroupFilter.All) }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(CACHE_TIMEOUT_MILLIS),
            initialValue = emptyList(),
        )

    /**
     * What to say about backups, or null to say nothing.
     *
     * It looks at the whole vault, whatever is being searched for or filtered.
     */
    val backupReminder: StateFlow<BackupReminder?> = combine(
        searchCredentials(""),
        backupLog.state,
    ) { entries, state -> BackupRules.reminder(entries, state, now = System.currentTimeMillis()) }
        .onEach { reminderRead.value = true }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(CACHE_TIMEOUT_MILLIS),
            initialValue = null,
        )

    fun onReminderDismissed() =
        backupLog.update { it.copy(snoozedUntil = BackupRules.snoozeFrom(System.currentTimeMillis())) }

    /**
     * Whether [credentials], [groups] and [backupReminder] have each been read at least once.
     *
     * An empty list means two different things, "your vault is empty" and "I have not looked yet",
     * and only this tells them apart. Opening an encrypted database takes a moment, and the
     * screen must not spend it telling someone with forty passwords that they have none.
     *
     * All three, because they are separate queries: drawing the rows first and the chips a moment
     * later would push the whole list down just as it appeared.
     */
    val loaded: StateFlow<Boolean> =
        combine(rowsRead, groupsRead, reminderRead) { rows, groups, reminder -> rows && groups && reminder }
            .stateIn(viewModelScope, SharingStarted.Eagerly, initialValue = false)

    val credentials: StateFlow<List<CredentialSummary>> = combine(
        _searchQuery.flatMapLatest { query -> searchCredentials(query) },
        _options,
        _pendingDeletion,
    ) { matches, options, pending ->
        options.sortOrder.sort(
            matches.filterNot { it.id == pending?.id }.filter { options.filter.matches(it) },
        )
    }.onEach { rowsRead.value = true }.stateIn(
        scope = viewModelScope,
        // WhileSubscribed, not Eagerly: nothing should hold a database subscription open for a
        // screen nobody is looking at. The 5s grace keeps a rotation from re-querying.
        started = SharingStarted.WhileSubscribed(CACHE_TIMEOUT_MILLIS),
        initialValue = emptyList(),
    )

    /**
     * The same rows as [credentials], split into sections.
     *
     * Derived from that flow rather than from the database, so grouping costs one pass over a list
     * already in memory and never a second query. Rows keep the order the sort put them in --
     * groupBy preserves encounter order -- so the sort menu still governs within each section.
     *
     * Sections themselves are always alphabetical with the ungrouped bucket last, deliberately not
     * following the sort order: two of the four orderings are by timestamp, and "which group was
     * updated more recently" is a question with no useful answer. Group headers are navigation, and
     * navigation that reorders itself is navigation you have to re-read every time.
     */
    val sections: StateFlow<List<CredentialSection>> = credentials
        .map { rows ->
            rows.groupBy { it.group }
                .map { (group, grouped) -> CredentialSection(group, grouped) }
                .sortedWith(compareBy(nullsLast(String.CASE_INSENSITIVE_ORDER)) { it.group?.name })
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(CACHE_TIMEOUT_MILLIS),
            initialValue = emptyList(),
        )


    /**
     * Sections the user has collapsed, by [CredentialSection.key].
     *
     * LEARN: In the ViewModel rather than the screen's `remember`, unlike the revealed-password id
     * next to it, because the two have opposite lifetimes on purpose. A revealed password *should*
     * die with the composable. A collapsed group is a filing preference: it has to survive a
     * rotation, and coming back from the detail screen to find every group expanded again is the
     * kind of small betrayal that makes a list feel unreliable.
     *
     * Keys, not ids, so the ungrouped bucket collapses like any other section without needing a
     * sentinel id that some future query could collide with.
     */
    private val _collapsedSections = MutableStateFlow<Set<String>>(emptySet())
    val collapsedSections: StateFlow<Set<String>> = _collapsedSections.asStateFlow()

    fun onToggleSection(key: String) {
        _collapsedSections.update { current ->
            if (key in current) current - key else current + key
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onSortOrderChange(order: SortOrder) {
        _options.update { it.copy(sortOrder = order) }
    }

    fun onGroupFilterChange(filter: GroupFilter) {
        _options.update { it.copy(filter = filter) }
    }

    fun onGroupedChange(grouped: Boolean) {
        _options.update { it.copy(grouped = grouped) }
    }

    /**
     * Hides [credential] and schedules the real delete for [UNDO_WINDOW_MILLIS] later.
     *
     * Nothing is written until the window closes, so undo restores a row that was never removed
     * rather than resurrecting one -- which means an undo cannot fail, and the id, timestamps and
     * ciphertext are all preserved exactly.
     */
    fun requestDelete(credential: CredentialSummary) {
        // A second swipe while one is pending must commit the first, or it would be lost silently.
        commitPendingDeletionNow()

        _pendingDeletion.value = credential
        deletionJob = viewModelScope.launch {
            delay(UNDO_WINDOW_MILLIS)
            deleteCredential(credential.id)
            _pendingDeletion.value = null
        }
    }

    /**
     * The password for one row, or null if it cannot be read.
     *
     * Returned to the caller and never stored here. A revealed password belongs to the screen that
     * is showing it, and has to disappear with that screen rather than live as long as this class.
     */
    suspend fun readPassword(id: Long): String? = revealPassword(id)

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
