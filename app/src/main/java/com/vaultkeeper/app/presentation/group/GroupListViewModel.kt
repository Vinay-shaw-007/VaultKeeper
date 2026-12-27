package com.vaultkeeper.app.presentation.group

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.usecase.CreateGroupUseCase
import com.vaultkeeper.app.domain.usecase.DeleteGroupUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialGroupsUseCase
import com.vaultkeeper.app.domain.usecase.GroupResult
import com.vaultkeeper.app.domain.usecase.RenameGroupUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Which dialog the screen is showing, if any. One value, so two cannot be open at once. */
sealed interface GroupDialog {

    data object Create : GroupDialog

    data class Rename(val group: CredentialGroup) : GroupDialog

    data class ConfirmDelete(val group: CredentialGroup) : GroupDialog
}

// LEARN: The screen that makes a group a thing you create. Before this existed a group was a name
// typed into the credential form, which meant there was no way to make one ahead of time, no way to
// rename one without editing every credential in it, and no way to delete one at all -- it simply
// evaporated when the last credential left. All three are ordinary expectations of a folder.
//
// The list is a StateFlow off the database rather than a mutable list held here, so a group created
// on this screen shows up in the credential form's picker without either screen telling the other.
@HiltViewModel
class GroupListViewModel @Inject constructor(
    getCredentialGroups: GetCredentialGroupsUseCase,
    private val createGroup: CreateGroupUseCase,
    private val renameGroup: RenameGroupUseCase,
    private val deleteGroup: DeleteGroupUseCase,
) : ViewModel() {

    private val _loaded = MutableStateFlow(false)

    /** Whether [groups] has been read, so "No groups yet" is only said once that is known. */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    val groups: StateFlow<List<CredentialGroup>> = getCredentialGroups().onEach {
        _loaded.value = true
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(CACHE_TIMEOUT_MILLIS),
        initialValue = emptyList(),
    )

    private val _dialog = MutableStateFlow<GroupDialog?>(null)
    val dialog: StateFlow<GroupDialog?> = _dialog.asStateFlow()

    /** Set when a name is rejected, cleared as soon as the user edits the field again. */
    private val _nameError = MutableStateFlow<String?>(null)
    val nameError: StateFlow<String?> = _nameError.asStateFlow()

    fun onCreateRequested() = showDialog(GroupDialog.Create)

    fun onRenameRequested(group: CredentialGroup) = showDialog(GroupDialog.Rename(group))

    fun onDeleteRequested(group: CredentialGroup) = showDialog(GroupDialog.ConfirmDelete(group))

    fun onDialogDismissed() {
        _dialog.value = null
        _nameError.value = null
    }

    /** Clears a stale rejection the moment the user starts fixing it. */
    fun onNameEdited() {
        _nameError.value = null
    }

    fun onConfirmName(rawName: String) {
        val current = _dialog.value ?: return

        viewModelScope.launch {
            val result = when (current) {
                is GroupDialog.Create -> createGroup(rawName)
                is GroupDialog.Rename -> renameGroup(current.group.id, rawName)
                is GroupDialog.ConfirmDelete -> return@launch
            }

            when (result) {
                is GroupResult.Created, is GroupResult.Renamed -> onDialogDismissed()

                GroupResult.NameRequired ->
                    _nameError.value = "Give the group a name."

                // Named rather than generic, because the stored spelling may differ from what was
                // typed -- someone entering "banking" needs to see that "Banking" is the clash.
                is GroupResult.AlreadyExists ->
                    _nameError.value = "\"${result.existingName}\" already exists."
            }
        }
    }

    /**
     * Deletes the group. Every credential in it survives as an ungrouped one.
     *
     * That is enforced by the foreign key, not by anything here -- see CredentialEntity.
     */
    fun onConfirmDelete() {
        val current = _dialog.value as? GroupDialog.ConfirmDelete ?: return
        onDialogDismissed()
        viewModelScope.launch { deleteGroup(current.group.id) }
    }

    private fun showDialog(dialog: GroupDialog) {
        _nameError.value = null
        _dialog.value = dialog
    }

    private companion object {
        const val CACHE_TIMEOUT_MILLIS = 5_000L
    }
}
