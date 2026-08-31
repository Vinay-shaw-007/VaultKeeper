package com.vaultkeeper.app.data.repository

import com.vaultkeeper.app.data.local.CredentialDao
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.security.KeystoreManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// LEARN: The only class that knows both dialects, and the reason the mapping lives here rather than
// in the DAO or the ViewModel: this is the seam where a storage change stops propagating. It
// implements an interface it does not own (domain declares it), which is what "depend on
// abstractions" means concretely -- data points inward at domain, never the reverse.
// Mapping inside `map` on the Flow keeps the conversion off the collection site and out of the UI,
// and means decryption happens once per emission rather than once per recomposition.
class CredentialRepositoryImpl(
    private val dao: CredentialDao,
    private val keystore: KeystoreManager,
) : CredentialRepository {

    override fun observeAll(): Flow<List<Credential>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain(keystore) } }

    override fun search(query: String): Flow<List<Credential>> =
        dao.search(query).map { entities -> entities.map { it.toDomain(keystore) } }

    override fun observeById(id: Long): Flow<Credential?> =
        dao.observeById(id).map { entity -> entity?.toDomain(keystore) }

    // The one read that needs no mapper: a group name is a plain String on both sides of this
    // boundary, which is the same property that lets it survive an export unchanged.
    override fun observeGroups(): Flow<List<String>> = dao.observeGroups()

    override suspend fun getById(id: Long): Credential? = dao.getById(id)?.toDomain(keystore)

    override suspend fun getAll(): List<Credential> = dao.getAll().map { it.toDomain(keystore) }

    override suspend fun findByUsername(username: String): List<Credential> =
        dao.findByUsername(username).map { it.toDomain(keystore) }

    override suspend fun add(credential: Credential): Long = dao.insert(credential.toEntity(keystore))

    // Each imported password is encrypted with *this* device's Keystore key on the way in, by the
    // same mapper every other write uses. That is the point of routing import through the
    // repository rather than the DAO: the file's passwords were sealed under a passphrase the user
    // typed, and they must not land in the column still in that form, or in no form at all.
    override suspend fun addAll(credentials: List<Credential>): Int =
        dao.insertAll(credentials.map { it.toEntity(keystore) }).size

    override suspend fun update(credential: Credential) = dao.update(credential.toEntity(keystore))

    override suspend fun delete(id: Long) = dao.deleteById(id)
}
