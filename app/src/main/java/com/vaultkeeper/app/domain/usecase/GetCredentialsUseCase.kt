package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.repository.CredentialRepository
import kotlinx.coroutines.flow.Flow

// LEARN: Returns the Flow straight from the repository rather than a snapshot list, so the whole
// chain from SQLite to the screen stays reactive: Room re-emits on any write to the table, and the
// list updates without a single manual refresh call. Sorting is deliberately *not* done here --
// the sort order is UI state that changes without the data changing, so combining it belongs in
// the ViewModel where it can be re-applied without touching the database.
class GetCredentialsUseCase(
    val repository: CredentialRepository,
) {
    operator fun invoke(): Flow<List<CredentialSummary>> = repository.observeAll()
}
