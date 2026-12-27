package com.vaultkeeper.app.domain.repository

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialExtras
import com.vaultkeeper.app.domain.model.CredentialField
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

    /** Every id something was decrypted of, in order. Lists and searches must not add to it. */
    val opened = mutableListOf<Long>()

    /** Ids whose password will not decrypt. */
    val unreadable = mutableSetOf<Long>()

    /** Ids whose notes or one-time code key will not decrypt, and which of the two. */
    val unreadableExtras = mutableMapOf<Long, Set<CredentialField>>()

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

    override suspend fun getPassword(id: Long): String? {
        opened += id
        return stored.value.find { it.id == id && id !in unreadable }?.password
    }

    override suspend fun getExtras(id: Long): CredentialExtras? = stored.value.find { it.id == id }?.extras()

    override suspend fun getAll(): List<StoredCredential> = stored.value.map { it.open() }

    private fun Credential.open(): StoredCredential {
        val extras = extras()
        return if (id in unreadable) {
            StoredCredential.Damaged(summary(), extras)
        } else {
            StoredCredential.Readable(copy(notes = extras.notes, totp = extras.totp), extras.unreadable)
        }
    }

    private fun Credential.extras(): CredentialExtras {
        val sealed = unreadableExtras[id].orEmpty()
        return CredentialExtras(
            notes = if (CredentialField.NOTES in sealed) "" else notes,
            totp = if (CredentialField.ONE_TIME_CODE in sealed) null else totp,
            unreadable = sealed,
        )
    }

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

    override suspend fun update(credential: Credential, keep: Set<CredentialField>) {
        stored.value = stored.value.map { old ->
            if (old.id == credential.id) {
                credential.copy(
                    notes = if (CredentialField.NOTES in keep) old.notes else credential.notes,
                    totp = if (CredentialField.ONE_TIME_CODE in keep) old.totp else credential.totp,
                )
            } else {
                old
            }
        }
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
        hasNotes = notes.isNotBlank(),
        hasTotp = totp != null,
    )
}
