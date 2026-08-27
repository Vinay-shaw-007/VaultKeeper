package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.CredentialRepository
import kotlinx.coroutines.flow.Flow

// LEARN: Search returns a Flow so the results stay live while the user edits an entry behind the
// search field. Keeping the query semantics here — trimming, case handling, and later debounce and
// which columns are searchable — stops that logic from being retyped in every screen that filters.
// It matters more than usual under SQLCipher: each query decrypts pages, so where filtering happens
// (SQL vs in-memory) is a real performance decision this class owns.
class SearchCredentialsUseCase(
    val repository: CredentialRepository,
) {
    // TODO(Phase 2): trim/normalize the query and fall back to observeAll() when it is blank.
    operator fun invoke(query: String): Flow<List<Credential>> = repository.search(query)
}
