package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.repository.CredentialRepository

// LEARN: Deletion is the operation most likely to grow policy later -- soft-delete with a purge
// job, or a confirmation that the entry is not the vault's only recovery credential. Owning that
// policy here rather than in the list ViewModel means a swipe-to-delete, a detail screen menu, and
// a future bulk action cannot drift into three different deletion semantics.
// Note the undo window is *not* implemented here: it is a UI affordance, so the list screen simply
// delays calling this until the snackbar expires. Nothing is deleted and resurrected.
class DeleteCredentialUseCase(
    val repository: CredentialRepository,
) {
    suspend operator fun invoke(id: Long) = repository.delete(id)
}
