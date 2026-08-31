package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.repository.GroupRepository
import kotlinx.coroutines.flow.Flow

// LEARN: Returning a Flow rather than a snapshot matters more here than it looks. Groups now change
// on a screen of their own, so the credential form's picker and the list's filter chips are both
// looking at something a *different* screen edits. Room re-emits on any write to the table, so
// neither has to be told that a group was created, renamed or deleted while it was in the backstack.
class GetCredentialGroupsUseCase(
    val repository: GroupRepository,
) {
    operator fun invoke(): Flow<List<CredentialGroup>> = repository.observeAll()
}
