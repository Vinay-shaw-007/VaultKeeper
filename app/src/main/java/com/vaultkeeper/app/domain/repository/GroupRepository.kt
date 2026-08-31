package com.vaultkeeper.app.domain.repository

import com.vaultkeeper.app.domain.model.CredentialGroup
import kotlinx.coroutines.flow.Flow

// LEARN: A second repository rather than more methods on CredentialRepository, because groups are
// their own aggregate now: they are created, renamed and deleted on their own screen, they outlive
// the credentials filed under them, and nothing about managing one requires decrypting a password.
// Folding them into the credential repository would hand the manage screen a collaborator that can
// also read every secret in the vault, for no reason beyond saving a file.
interface GroupRepository {

    /** Every group with its live credential count, ordered case-insensitively by name. */
    fun observeAll(): Flow<List<CredentialGroup>>

    /** One-shot snapshot, for export and import where a subscription would be wrong. */
    suspend fun getAll(): List<CredentialGroup>

    /** The existing group with this name, compared case-insensitively, or null. */
    suspend fun findByName(name: String): CredentialGroup?

    /** @return the id the database assigned. */
    suspend fun create(name: String): Long

    suspend fun rename(id: Long, name: String)

    /**
     * Deletes the group. Its credentials survive and become ungrouped.
     *
     * That is a schema guarantee, not a promise this method keeps by hand -- credentials.group_id
     * is ON DELETE SET NULL. Managing folders must never be able to destroy a password.
     */
    suspend fun delete(id: Long)
}
