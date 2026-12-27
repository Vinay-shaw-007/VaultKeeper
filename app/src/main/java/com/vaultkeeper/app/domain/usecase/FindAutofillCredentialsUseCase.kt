package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.autofill.AutofillMatching
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.repository.AutofillLinkRepository
import com.vaultkeeper.app.domain.repository.CredentialRepository

// LEARN: Every row is read and then filtered in Kotlin, which is the opposite of what
// FindDuplicateCredentialsUseCase does next door, so the difference is worth stating rather than
// looking like an oversight.
//
// Duplicate detection can push its first cut into SQL because it has an exact value to test --
// equality on the username column. This has no such value. Matching happens against a *derived*
// host, computed by stripping schemes, ports, paths and a leading "www." from whatever the user
// typed, and SQLite cannot be asked about a column that does not exist. Filtering on a raw LIKE
// over site_url would be a different rule wearing this one's name, and would quietly miss the entry
// saved as "https://www.github.com/login" for a request from github.com -- exactly the case the
// normaliser exists to catch.
//
// What it does not read is passwords. The list has to appear at once, and decrypting a whole vault
// can take seconds. Only the row the user taps is ever decrypted, by AutofillPickerViewModel.
class FindAutofillCredentialsUseCase(
    private val repository: CredentialRepository,
    private val links: AutofillLinkRepository,
) {

    /**
     * Credentials that may be offered to [target]: the ones the user has picked here before, then
     * the ones that match by name or address.
     *
     * Within each of the two the most recently updated comes first. When someone keeps two accounts
     * for one site, the one they touched last is the better guess at the one they want.
     *
     * An empty list is a normal and correct answer. The caller must not widen it into "offer
     * everything" -- see AutofillMatching for why that would be the wrong kind of helpful.
     */
    suspend operator fun invoke(target: AutofillTarget): List<CredentialSummary> {
        val remembered = links.linkedTo(target)
        return repository.getSummaries()
            .filter { it.id in remembered || AutofillMatching.matches(it, target) }
            .sortedWith(
                compareByDescending<CredentialSummary> { it.id in remembered }
                    .thenByDescending { it.updatedAtEpochMillis },
            )
    }

    /**
     * Every credential, for the caller to offer when [invoke] matched nothing.
     *
     * This is the deliberate escape hatch from the matcher, and it is separated from [invoke]
     * rather than folded into it so that "these matched" and "these are everything" can never be
     * confused at the call site -- the caller has to ask for the second explicitly, and label the
     * list accordingly.
     *
     * It exists because the package heuristic misses a predictable and important class of app:
     * ones whose brand is not their second package label. com.google.android.gm derives
     * "google.com" and will not match an entry called Gmail; com.snapwork.hdfc derives
     * "snapwork.com"; net.one97.paytm derives "one97.net". Banking apps are heavily represented
     * there, which is exactly where autofill is worth most. Without a fallback those apps are
     * simply unreachable, and a password manager that cannot fill your bank is one people stop
     * using.
     */
    suspend fun all(): List<CredentialSummary> =
        repository.getSummaries().sortedByDescending { it.updatedAtEpochMillis }
}
