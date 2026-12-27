package com.vaultkeeper.app.data.repository

import com.vaultkeeper.app.data.local.CredentialSummaryWithGroup
import com.vaultkeeper.app.data.local.VaultConnection
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialExtras
import com.vaultkeeper.app.domain.model.CredentialField
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.model.StoredCredential
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.security.KeystoreManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

// LEARN: The only class that knows both dialects, and the reason the mapping lives here rather than
// in the DAO or the ViewModel: this is the seam where a storage change stops propagating. It
// implements an interface it does not own (domain declares it), which is what "depend on
// abstractions" means concretely -- data points inward at domain, never the reverse.
//
// LEARN: Every Keystore call goes through [dispatcher], and that is not a formality. The Keystore
// is another process, and on StrongBox hardware one operation blocks for around 150 ms. A suspend
// function does not move work off the caller's thread by itself: the old mapping ran inside
// Flow.map on whatever collected it, which was the main thread, so the whole vault was decrypted
// there. Taking the dispatcher as a parameter also lets a test see which thread did the work.
class CredentialRepositoryImpl(
    private val vault: VaultConnection,
    private val keystore: KeystoreManager,
    private val dispatcher: CoroutineDispatcher,
) : CredentialRepository {

    override fun observeAll(): Flow<List<CredentialSummary>> =
        vault.observe { it.credentialDao().observeAll() }.map { rows -> rows.toDomain() }

    override fun search(query: String): Flow<List<CredentialSummary>> =
        vault.observe { it.credentialDao().search(query) }.map { rows -> rows.toDomain() }

    override fun observeById(id: Long): Flow<CredentialSummary?> =
        vault.observe { it.credentialDao().observeById(id) }.map { row -> row?.toDomain() }

    override suspend fun getSummaries(): List<CredentialSummary> =
        vault.use { it.credentialDao().getSummaries().toDomain() }

    override suspend fun findByUsername(username: String): List<CredentialSummary> =
        vault.use { it.credentialDao().findByUsername(username).toDomain() }

    override suspend fun getById(id: Long): StoredCredential? = vault.use { tables ->
        val row = tables.credentialDao().getById(id)
        withContext(dispatcher) { row?.toDomain(keystore) }
    }

    override suspend fun getPassword(id: Long): String? = vault.use { tables ->
        val sealed = tables.credentialDao().getEncryptedPassword(id)
        withContext(dispatcher) { sealed?.let(keystore::decryptOrNull) }
    }

    override suspend fun getExtras(id: Long): CredentialExtras? = vault.use { tables ->
        val row = tables.credentialDao().getById(id)
        withContext(dispatcher) { row?.credential?.openExtras(keystore) }
    }

    override suspend fun getAll(): List<StoredCredential> = vault.use { tables ->
        val rows = tables.credentialDao().getAll()
        withContext(dispatcher) { rows.map { it.toDomain(keystore) } }
    }

    override suspend fun add(credential: Credential): Long = vault.use { tables ->
        val row = withContext(dispatcher) { credential.toNewRow(keystore) }
        tables.credentialDao().insertWithLinks(listOf(row)).single()
    }

    // Each imported password is encrypted with *this* device's Keystore key on the way in, by the
    // same mapper every other write uses. That is the point of routing import through the
    // repository rather than the DAO: the file's passwords were sealed under a passphrase the user
    // typed, and they must not land in the column still in that form, or in no form at all.
    override suspend fun addAll(credentials: List<Credential>, onSealed: (Int) -> Unit): Int =
        vault.use { tables ->
            val rows = withContext(dispatcher) {
                credentials.mapIndexed { index, credential ->
                    credential.toNewRow(keystore).also { onSealed(index + 1) }
                }
            }
            tables.credentialDao().insertWithLinks(rows).size
        }

    override suspend fun update(credential: Credential, keep: Set<CredentialField>) = vault.use { tables ->
        val stored = if (keep.isEmpty()) null else tables.credentialDao().getById(credential.id)?.credential
        val row = withContext(dispatcher) {
            if (stored == null) credential.toEntity(keystore) else credential.toEntity(keystore, stored, keep)
        }
        tables.credentialDao().update(row)
    }

    override suspend fun delete(id: Long) = vault.use { it.credentialDao().deleteById(id) }

    private fun List<CredentialSummaryWithGroup>.toDomain(): List<CredentialSummary> =
        map { it.toDomain() }
}
