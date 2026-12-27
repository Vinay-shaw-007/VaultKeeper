package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.repository.CredentialRepository

// LEARN: The one way to get a password in order to show, copy or fill it. Lists hold
// CredentialSummary, which has none, so this is always a deliberate request for one entry.
//
// It answers null for an entry that is gone and for one that cannot be decrypted alike, because to
// a caller that wanted to show a password the two are the same: there is none to show. Editing and
// exporting do care about the difference, and ask the repository directly.
//
// It returns the password alone. It used to return the whole credential, and now that an entry can
// have notes and a one-time code key as well, that would mean decrypting three things to show one.
class RevealPasswordUseCase(
    private val repository: CredentialRepository,
) {

    /** The password, or null if the entry is gone or it cannot be decrypted. */
    suspend operator fun invoke(id: Long): String? = repository.getPassword(id)
}
