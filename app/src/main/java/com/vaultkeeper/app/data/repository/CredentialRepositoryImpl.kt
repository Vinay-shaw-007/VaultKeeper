package com.vaultkeeper.app.data.repository

import com.vaultkeeper.app.data.local.CredentialDao
import com.vaultkeeper.app.data.local.CredentialEntity
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.CredentialRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// LEARN: The only class that knows both dialects, and the reason the mapping lives here rather than
// in the DAO or the ViewModel: this is the seam where a storage change stops propagating. It
// implements an interface it does not own (domain declares it), which is what "depend on
// abstractions" means concretely — data points inward at domain, never the reverse.
// Mapping in `map` on the Flow keeps the conversion off the collection site and out of the UI.
class CredentialRepositoryImpl(
    private val dao: CredentialDao,
) : CredentialRepository {

    override fun observeAll(): Flow<List<Credential>> =
        dao.observeAll().map { entities -> entities.map(CredentialEntity::toDomain) }

    override fun search(query: String): Flow<List<Credential>> =
        dao.search(query).map { entities -> entities.map(CredentialEntity::toDomain) }

    override suspend fun getById(id: Long): Credential? = dao.getById(id)?.toDomain()

    override suspend fun add(credential: Credential): Long = dao.insert(credential.toEntity())

    override suspend fun update(credential: Credential) = dao.update(credential.toEntity())

    override suspend fun delete(id: Long) = dao.deleteById(id)
}

private fun CredentialEntity.toDomain(): Credential = Credential(
    id = id,
    title = title,
    username = username,
    password = password,
    url = url,
    notes = notes,
    createdAtEpochMillis = createdAt,
    updatedAtEpochMillis = updatedAt,
)

private fun Credential.toEntity(): CredentialEntity = CredentialEntity(
    id = id,
    title = title,
    username = username,
    password = password,
    url = url,
    notes = notes,
    createdAt = createdAtEpochMillis,
    updatedAt = updatedAtEpochMillis,
)
