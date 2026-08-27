package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.CredentialRepository

// LEARN: One class per use-case keeps the write path testable in isolation and gives the
// ViewModel a single collaborator to fake. Right now this only forwards to the repository —
// the value shows up in Phase 2, when "add" grows rules (reject a blank title, stamp
// createdAt/updatedAt, refuse a duplicate title+username) that must apply identically whether
// the caller is the add screen, an import, or an autofill save prompt.
class AddCredentialUseCase(
    val repository: CredentialRepository,
) {
    // TODO(Phase 2): validate required fields and stamp created/updated timestamps here.
    suspend operator fun invoke(credential: Credential): Long = repository.add(credential)
}
