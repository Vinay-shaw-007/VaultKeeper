package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.repository.GroupRepository

// LEARN: Deliberately thin, and deliberately not "delete the group and its credentials". The
// credentials survive as ungrouped rows, enforced by the ON DELETE SET NULL on credentials.group_id
// rather than by anything this class remembers to do. That direction is the same one the rest of
// the app takes: the undo window hides a row instead of deleting it, import merges instead of
// replacing, and a missing migration fails loudly instead of dropping a table. Losing a folder must
// never mean losing what was in it.
class DeleteGroupUseCase(
    val repository: GroupRepository,
) {
    suspend operator fun invoke(id: Long) = repository.delete(id)
}
