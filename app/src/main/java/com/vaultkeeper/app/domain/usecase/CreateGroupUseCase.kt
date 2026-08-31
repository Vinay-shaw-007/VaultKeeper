package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.CredentialGroups
import com.vaultkeeper.app.domain.repository.GroupRepository

// LEARN: The name rule lives here rather than in the dialog, for the reason it always does in this
// codebase -- import is a second way group names arrive, and a rule that lives in a screen is a
// rule the other entry point skips. The unique index on the column cannot stand in for it: SQLite
// compares case-sensitively by default, so it would happily hold "Banking" and "banking" side by
// side as two groups that render identically and split a user's credentials between them.
class CreateGroupUseCase(
    val repository: GroupRepository,
) {

    suspend operator fun invoke(rawName: String): GroupResult {
        val name = CredentialGroups.normalise(rawName) ?: return GroupResult.NameRequired

        // Reported rather than silently reused. Quietly returning the existing group would leave
        // the user believing they had made a second one and wondering where it went.
        val clash = repository.findByName(name)
        if (clash != null) return GroupResult.AlreadyExists(clash.name)

        repository.create(name)
        return GroupResult.Created(name)
    }
}

/** What a create or rename attempt did, in terms the dialog can render without re-deriving it. */
sealed interface GroupResult {
    data class Created(val name: String) : GroupResult
    data class Renamed(val name: String) : GroupResult

    /** The name was blank, or nothing but whitespace. */
    data object NameRequired : GroupResult

    /** [existingName] is the spelling already stored, which may differ from what was typed. */
    data class AlreadyExists(val existingName: String) : GroupResult
}
