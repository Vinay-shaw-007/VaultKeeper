package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.CredentialGroups
import com.vaultkeeper.app.domain.repository.GroupRepository

// LEARN: Renaming is one row. That is the payoff for making a group a record rather than a name
// copied onto every credential that belongs to it -- under the old shape this was an UPDATE across
// the whole table, and a half-applied one would have split a group in two.
class RenameGroupUseCase(
    val repository: GroupRepository,
) {

    suspend operator fun invoke(id: Long, rawName: String): GroupResult {
        val name = CredentialGroups.normalise(rawName) ?: return GroupResult.NameRequired

        // A group may always be renamed to another spelling of itself -- "banking" to "Banking" is
        // a correction, not a collision -- so a match on its own id is not a clash.
        val clash = repository.findByName(name)
        if (clash != null && clash.id != id) return GroupResult.AlreadyExists(clash.name)

        repository.rename(id, name)
        return GroupResult.Renamed(name)
    }
}
