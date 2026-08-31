package com.vaultkeeper.app.domain.repository

import com.vaultkeeper.app.domain.model.Credential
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

    private var nextId = 1L

    override fun observeAll(): Flow<List<Credential>> = stored

    override fun search(query: String): Flow<List<Credential>> = stored.map { list ->
        list.filter {
            it.siteName.contains(query, ignoreCase = true) ||
                it.siteUrl.orEmpty().contains(query, ignoreCase = true) ||
                it.username.contains(query, ignoreCase = true) ||
                it.group.orEmpty().contains(query, ignoreCase = true)
        }
    }

    /** Mirrors the DAO's DISTINCT: names only, no blanks, case-insensitively ordered. */
    override fun observeGroups(): Flow<List<String>> = stored.map { list ->
        list.mapNotNull { it.group }
            .filter { it.isNotEmpty() }
            .distinct()
            .sortedBy { it.lowercase() }
    }

    override fun observeById(id: Long): Flow<Credential?> =
        stored.map { list -> list.find { it.id == id } }

    override suspend fun getById(id: Long): Credential? = stored.value.find { it.id == id }

    override suspend fun getAll(): List<Credential> = stored.value

    override suspend fun findByUsername(username: String): List<Credential> =
        stored.value.filter { it.username.equals(username, ignoreCase = true) }

    override suspend fun add(credential: Credential): Long {
        stored.value += credential
        return credential.id
    }

    /** Assigns ids the way a real insert would, so callers cannot depend on the file's ids. */
    override suspend fun addAll(credentials: List<Credential>): Int {
        stored.value += credentials.map { it.copy(id = nextId++) }
        return credentials.size
    }

    override suspend fun update(credential: Credential) {
        stored.value = stored.value.map { if (it.id == credential.id) credential else it }
    }

    override suspend fun delete(id: Long) {
        stored.value = stored.value.filterNot { it.id == id }
    }
}
