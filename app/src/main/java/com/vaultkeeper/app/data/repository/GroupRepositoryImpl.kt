package com.vaultkeeper.app.data.repository

import com.vaultkeeper.app.data.local.GroupEntity
import com.vaultkeeper.app.data.local.VaultConnection
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.repository.GroupRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// LEARN: No KeystoreManager anywhere in this class, and that absence is the point. A group holds a
// name and a creation date -- nothing that needs sealing -- so the one class that manages groups
// never touches the vault key. Compare CredentialRepositoryImpl, which cannot avoid it.
class GroupRepositoryImpl(
    private val vault: VaultConnection,
) : GroupRepository {

    override fun observeAll(): Flow<List<CredentialGroup>> =
        vault.observe { it.groupDao().observeAllWithCounts() }
            .map { rows -> rows.map { it.toDomain() } }

    override suspend fun getAll(): List<CredentialGroup> =
        vault.use { tables -> tables.groupDao().getAll().map { it.toDomain() } }

    override suspend fun findByName(name: String): CredentialGroup? =
        vault.use { it.groupDao().findByName(name)?.toDomain() }

    override suspend fun create(name: String): Long = vault.use {
        it.groupDao().insert(GroupEntity(name = name, createdAt = System.currentTimeMillis()))
    }

    override suspend fun rename(id: Long, name: String) =
        vault.use { it.groupDao().rename(id, name) }

    override suspend fun delete(id: Long) = vault.use { it.groupDao().deleteById(id) }
}
