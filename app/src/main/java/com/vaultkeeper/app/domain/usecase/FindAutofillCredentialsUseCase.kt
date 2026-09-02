package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.autofill.AutofillMatching
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.CredentialRepository

// LEARN: The whole vault is read and then filtered in Kotlin, which is the opposite of what
// FindDuplicateCredentialsUseCase does next door, so the difference is worth stating rather than
// looking like an oversight.
//
// Duplicate detection can push its first cut into SQL because it has an exact value to test --
// equality on the username column -- and every row SQLCipher returns costs a page decryption. This
// has no such value. Matching happens against a *derived* host, computed by stripping schemes,
// ports, paths and a leading "www." from whatever the user typed, and SQLite cannot be asked about
// a column that does not exist. Filtering on a raw LIKE over site_url would be a different rule
// wearing this one's name, and would quietly miss the entry saved as "https://www.github.com/login"
// for a request from github.com -- exactly the case the normaliser exists to catch.
//
// The cost is bounded and paid once per fill request, on a vault whose realistic size is hundreds
// of rows, at a moment when the user is waiting for a keyboard suggestion rather than typing.
class FindAutofillCredentialsUseCase(
    private val repository: CredentialRepository,
) {

    /**
     * Credentials that may be offered to [target], most recently updated first.
     *
     * Recency is the ordering because it is the only signal available: everything returned matched
     * the same target by the same rule, so there is no "more convincing" match to promote the way
     * duplicate detection has. When someone keeps two accounts for one site, the one they touched
     * last is the better guess at the one they want.
     *
     * An empty list is a normal and correct answer. The caller must not widen it into "offer
     * everything" -- see AutofillMatching for why that would be the wrong kind of helpful.
     */
    suspend operator fun invoke(target: AutofillTarget): List<Credential> =
        AutofillMatching.filter(repository.getAll(), target)
            .sortedByDescending { it.updatedAtEpochMillis }
}
