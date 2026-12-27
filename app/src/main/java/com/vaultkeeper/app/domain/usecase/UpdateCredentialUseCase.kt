package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialField
import com.vaultkeeper.app.domain.repository.CredentialRepository

// LEARN: Update is a separate class from Add even though both end in a repository write, because
// their rules diverge: update must reject an unsaved id and must preserve createdAt while moving
// updatedAt forward. Collapsing them into one "save" would force both branches into an
// `if (id == NO_ID)` that every caller pays for -- and the branch that quietly overwrites
// createdAt with "now" is exactly the bug that makes a "sort by oldest" list wrong.
class UpdateCredentialUseCase(
    val repository: CredentialRepository,
) {

    /**
     * @throws IllegalArgumentException if the credential was never persisted, which would
     * otherwise update zero rows and look like a silent success.
     *
     * The fields in [keep] stay as they are stored. See [CredentialRepository.update].
     */
    suspend operator fun invoke(credential: Credential, keep: Set<CredentialField> = emptySet()) {
        require(credential.id != Credential.NO_ID) { "cannot update an unsaved credential" }
        require(credential.username.isNotBlank()) { "username is required" }
        require(credential.password.isNotBlank()) { "password is required" }

        repository.update(credential.copy(updatedAtEpochMillis = System.currentTimeMillis()), keep)
    }
}
