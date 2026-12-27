package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.repository.CredentialRepository
import kotlinx.coroutines.flow.Flow

// LEARN: Search returns a Flow so the results stay live while the user edits an entry behind the
// search field. Keeping the query semantics here -- trimming, and the blank-query fallback --
// stops that logic from being retyped in every screen that filters. It matters more than usual
// under SQLCipher: each query decrypts pages, so an untrimmed query that matches nothing still
// costs a full scan. A blank query falls back to observeAll() rather than running LIKE '%%',
// which would work but makes the intent ("no filter") invisible in the query plan.
class SearchCredentialsUseCase(
    val repository: CredentialRepository,
) {
    operator fun invoke(query: String): Flow<List<CredentialSummary>> {
        val trimmed = query.trim()
        return if (trimmed.isEmpty()) repository.observeAll() else repository.search(trimmed)
    }
}
