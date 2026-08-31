package com.vaultkeeper.app.domain.repository

import com.vaultkeeper.app.domain.model.CredentialGroup
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * In-memory [GroupRepository], beside [FakeCredentialRepository] and for the same reason.
 *
 * It reproduces the two behaviours the real one gets from the database and that tests depend on:
 * ids are assigned on insert, and [findByName] compares case-insensitively the way the DAO's
 * COLLATE NOCASE does. It deliberately does *not* reproduce ON DELETE SET NULL -- that is a schema
 * guarantee, so it is proved on a device in CredentialsMigrationTest rather than imitated here,
 * where a hand-written imitation could agree with a broken schema.
 */
class FakeGroupRepository : GroupRepository {

    val stored = MutableStateFlow<List<CredentialGroup>>(emptyList())

    private var nextId = 1L

    override fun observeAll(): Flow<List<CredentialGroup>> =
        stored.map { list -> list.sortedBy { it.name.lowercase() } }

    override suspend fun getAll(): List<CredentialGroup> =
        stored.value.sortedBy { it.name.lowercase() }

    override suspend fun findByName(name: String): CredentialGroup? =
        stored.value.firstOrNull { it.name.equals(name, ignoreCase = true) }

    override suspend fun create(name: String): Long {
        val id = nextId++
        stored.value += CredentialGroup(id = id, name = name)
        return id
    }

    override suspend fun rename(id: Long, name: String) {
        stored.value = stored.value.map { if (it.id == id) it.copy(name = name) else it }
    }

    override suspend fun delete(id: Long) {
        stored.value = stored.value.filterNot { it.id == id }
    }
}
