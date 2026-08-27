package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.repository.CredentialRepository

// LEARN: Deletion is the operation most likely to grow policy later — undo windows, soft-delete
// with a purge job, or a confirmation that the entry is not the vault's only recovery credential.
// Owning that policy here rather than in the list ViewModel means a swipe-to-delete, a detail
// screen menu, and a future bulk action cannot drift into three different deletion semantics.
class DeleteCredentialUseCase(
    val repository: CredentialRepository,
) {
    // TODO(Phase 2): decide soft-delete vs hard-delete and whether an undo window applies.
    suspend operator fun invoke(id: Long) = repository.delete(id)
}
