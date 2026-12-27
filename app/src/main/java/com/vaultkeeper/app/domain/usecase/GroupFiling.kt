package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.model.CredentialGroups
import com.vaultkeeper.app.domain.repository.GroupRepository

/**
 * Turns the group *names* in an imported file into this device's group *records*, reusing what is
 * already here and creating what is not. Shared by the two kinds of import.
 *
 * LEARN: This is the whole reason the export writes names and never ids. A group id is assigned
 * by whichever database created the row; carrying it to another device would either collide
 * with an unrelated group or have to be rewritten on arrival anyway. Names survive the trip, so
 * importing a backup into a vault that already has a "Banking" group files the incoming
 * credentials into *that* group rather than making a second one beside it.
 *
 * Matching is case-insensitive through the same CredentialGroups rule the manage screen uses,
 * so a file written as "banking" does not fork the existing "Banking".
 *
 * Groups are created before the credentials are inserted, so a failure between the two leaves
 * a few empty groups behind. That is the harmless direction: an empty group is visible and
 * deletable in one tap, and the alternative -- inserting credentials that reference groups that
 * do not exist yet -- is not expressible against the foreign key.
 */
internal suspend fun GroupRepository.file(
    credentials: List<Credential>,
    otherGroups: List<String> = emptyList(),
): List<Credential> {
    val wanted = (otherGroups + credentials.mapNotNull { it.group?.name })
        .mapNotNull { CredentialGroups.normalise(it) }
        .distinctBy { it.lowercase() }

    val byName = HashMap<String, CredentialGroup>()
    for (name in wanted) {
        byName[name.lowercase()] = findByName(name) ?: CredentialGroup(id = create(name), name = name)
    }

    return credentials.map { credential ->
        val name = CredentialGroups.normalise(credential.group?.name)
        credential.copy(group = name?.let { byName[it.lowercase()] })
    }
}
