package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.CredentialRepository

// LEARN: Edit is a separate class from Add even though both end in a repository write, because
// their rules diverge: edit must reject an unsaved id, preserve createdAt, and eventually append
// to a password-history trail for rotation reminders. Collapsing them into a single "save"
// would force every one of those branches into an `if (id == NO_ID)` that both callers pay for.
class EditCredentialUseCase(
    val repository: CredentialRepository,
) {
    // TODO(Phase 2): reject Credential.NO_ID, keep createdAt, refresh updatedAt.
    suspend operator fun invoke(credential: Credential) = repository.update(credential)
}
