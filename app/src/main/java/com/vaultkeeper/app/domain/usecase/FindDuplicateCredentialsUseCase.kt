package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.CredentialInfo
import com.vaultkeeper.app.domain.model.CredentialMatching
import com.vaultkeeper.app.domain.model.DuplicateMatch
import com.vaultkeeper.app.domain.repository.CredentialRepository

// LEARN: Two halves, split where the cost is. The username is fetched in SQL because equality on
// one column is selective and every row SQLCipher hands back costs a page decryption -- pulling the
// whole vault into Kotlin to compare four fields would read everything to find nothing, on every
// save. No password is decrypted either way, since matching never looks at one. Host normalisation then happens here, in plain Kotlin, because "https://www.github.com/x"
// and "github.com" cannot be taught to SQLite without storing a second derived column and keeping
// it in step with the first.
//
// Excluding the candidate's own id is what makes this safe to call from the edit screen: without it
// every edit would report the row being edited as a duplicate of itself.
class FindDuplicateCredentialsUseCase(
    val repository: CredentialRepository,
) {

    /**
     * Existing credentials that [candidate] looks like, most convincing first.
     *
     * Ordering is by number of criteria matched, then a host match ahead of a name-only one -- a
     * shared host is a fact about the site, while a shared name is whatever someone typed -- then
     * most recently updated. The UI shows the first and counts the rest.
     */
    suspend operator fun invoke(candidate: CredentialInfo): List<DuplicateMatch> {
        if (candidate.username.isBlank()) return emptyList()

        return repository.findByUsername(candidate.username.trim())
            .asSequence()
            .filter { it.id != candidate.id }
            .mapNotNull { CredentialMatching.describeMatch(candidate, it) }
            .sortedWith(
                compareByDescending<DuplicateMatch> { it.strength }
                    .thenByDescending { it.matchedOnHost }
                    .thenByDescending { it.existing.updatedAtEpochMillis },
            )
            .toList()
    }
}
