package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.repository.CredentialRepository
import kotlinx.coroutines.flow.Flow

// LEARN: The set of groups is derived data -- there is no groups table, so this is a DISTINCT over
// the column (see Credential.group for why). Returning a Flow rather than a snapshot matters more
// here than it looks: a group appears the moment the first credential is filed under it and
// disappears when the last one leaves, so the chip row and the form's dropdown would both go stale
// against a list fetched once. Room re-emits on any write to the table, so neither has to be told.
class GetCredentialGroupsUseCase(
    val repository: CredentialRepository,
) {
    operator fun invoke(): Flow<List<String>> = repository.observeGroups()
}
