package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.StoredCredential
import com.vaultkeeper.app.domain.repository.CredentialRepository

// LEARN: The one way to get a password in order to show, copy or fill it. Lists hold
// CredentialSummary, which has none, so this is always a deliberate request for one entry.
//
// It answers null for an entry that is gone and for one that cannot be decrypted alike, because to
// a caller that wanted to show a password the two are the same: there is none to show. Editing and
// exporting do care about the difference, and ask the repository directly.
class RevealCredentialUseCase(
    private val repository: CredentialRepository,
) {

    /** The credential with its password, or null if it is gone or cannot be decrypted. */
    suspend operator fun invoke(id: Long): Credential? =
        (repository.getById(id) as? StoredCredential.Readable)?.credential
}
