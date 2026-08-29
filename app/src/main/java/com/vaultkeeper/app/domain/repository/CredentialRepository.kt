package com.vaultkeeper.app.domain.repository

import com.vaultkeeper.app.domain.model.Credential
import kotlinx.coroutines.flow.Flow

// LEARN: This interface sits in domain rather than data to invert the dependency arrow.
// Domain states what it needs; data supplies it. The payoff is concrete: use-cases compile
// with no Room or SQLCipher on the classpath and can be tested against a fake in milliseconds,
// and replacing the storage engine later edits one class in data/repository without touching
// a single use-case. Reads return Flow so the UI re-renders when the vault changes underneath it.
interface CredentialRepository {
    fun observeAll(): Flow<List<Credential>>
    fun search(query: String): Flow<List<Credential>>
    fun observeById(id: Long): Flow<Credential?>
    suspend fun getById(id: Long): Credential?
    suspend fun add(credential: Credential): Long
    suspend fun update(credential: Credential)
    suspend fun delete(id: Long)
}
