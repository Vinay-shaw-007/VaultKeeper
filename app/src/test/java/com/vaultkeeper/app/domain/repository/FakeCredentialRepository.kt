package com.vaultkeeper.app.domain.repository

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.model.StoredCredential
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * In-memory [CredentialRepository], shared by every test that needs a vault without a database.
 *
 * LEARN: This is the payoff of declaring the repository interface in `domain` rather than letting
 * the ViewModels depend on CredentialRepositoryImpl. The real implementation needs Room, SQLCipher's
 * native library and an Android Keystore -- none of which exist on a JVM -- so without the seam
 * every one of these tests would need a connected device. Here the whole "vault" is a StateFlow,
 * and the tests run in milliseconds under `gradlew test`.
 *
 * It lives beside [FakeKeyProvider] as a top-level test class rather than a private one, because
 * more than one test suite now needs it and two copies would drift apart.
 */
class FakeCredentialRepository : CredentialRepository {

    val stored = MutableStateFlow<List<Credential>>(emptyList())

    /** Every id whose password was decrypted, in order. Lists and searches must not add to it. */
    val opened = mutableListOf<Long>()

    /** Ids whose password will not decrypt. */
    val unreadable = mutableSetOf<Long>()

    private var nextId = 1L

    override fun observeAll(): Flow<List<CredentialSummary>> =
        stored.map { list -> list.map { it.summary() } }

    override fun search(query: String): Flow<List<CredentialSummary>> = stored.map { list ->
        list.filter {
            it.siteName.contains(query, ignoreCase = true) ||
                it.siteUrl.orEmpty().contains(query, ignoreCase = true) ||
                it.username.contains(query, ignoreCase = true) ||
                it.group?.name.orEmpty().contains(query, ignoreCase = true)
        }.map { it.summary() }
    }

    override fun observeById(id: Long): Flow<CredentialSummary?> =
        stored.map { list -> list.find { it.id == id }?.summary() }

    override suspend fun getSummaries(): List<CredentialSummary> = stored.value.map { it.summary() }

    override suspend fun getById(id: Long): StoredCredential? {
        opened += id
        return stored.value.find { it.id == id }?.open()
    }

    override suspend fun getAll(): List<StoredCredential> = stored.value.map { it.open() }

    private fun Credential.open(): StoredCredential =
        if (id in unreadable) StoredCredential.Damaged(summary()) else StoredCredential.Readable(this)

    override suspend fun findByUsername(username: String): List<CredentialSummary> =
        stored.value.filter { it.username.equals(username, ignoreCase = true) }.map { it.summary() }

    override suspend fun add(credential: Credential): Long {
        stored.value += credential
        return credential.id
    }

    /** Assigns ids the way a real insert would, so callers cannot depend on the file's ids. */
    override suspend fun addAll(credentials: List<Credential>, onSealed: (Int) -> Unit): Int {
        credentials.indices.forEach { onSealed(it + 1) }
        stored.value += credentials.map { it.copy(id = nextId++) }
        return credentials.size
    }

    override suspend fun update(credential: Credential) {
        stored.value = stored.value.map { if (it.id == credential.id) credential else it }
    }

    override suspend fun delete(id: Long) {
        stored.value = stored.value.filterNot { it.id == id }
    }

    private fun Credential.summary() = CredentialSummary(
        id = id,
        siteName = siteName,
        siteUrl = siteUrl,
        username = username,
        group = group,
        createdAtEpochMillis = createdAtEpochMillis,
        updatedAtEpochMillis = updatedAtEpochMillis,
    )
}
