package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.CredentialRepository

// LEARN: One class per use-case keeps the write path testable in isolation and gives the ViewModel
// a single collaborator to fake. The timestamps are stamped here rather than in the ViewModel or a
// database default for a specific reason: "when was this created" is a domain rule, and putting it
// here means an import, an autofill save prompt and the add screen all produce identically shaped
// rows. A clock read in the UI layer would also be untestable without injecting a clock into
// every screen.
class AddCredentialUseCase(
    val repository: CredentialRepository,
) {

    /**
     * @return the id Room assigned to the new row.
     * @throws IllegalArgumentException if required fields are blank -- a vault entry with no
     * username or password is not a partial record, it is a data-entry bug worth failing loudly on.
     */
    suspend operator fun invoke(credential: Credential): Long {
        require(credential.username.isNotBlank()) { "username is required" }
        require(credential.password.isNotBlank()) { "password is required" }

        val now = System.currentTimeMillis()
        return repository.add(
            credential.copy(
                id = Credential.NO_ID,
                createdAtEpochMillis = now,
                updatedAtEpochMillis = now,
            ),
        )
    }
}
