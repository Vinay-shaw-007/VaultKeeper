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

    /**
     * Every distinct group name in the vault, ungrouped rows excluded, ordered case-insensitively.
     *
     * Derived rather than stored: there is no groups table, so this is a DISTINCT over the column.
     * See Credential.group for why that trade was made.
     */
    fun observeGroups(): Flow<List<String>>

    suspend fun getById(id: Long): Credential?

    /**
     * Every credential, decrypted, as a one-shot snapshot.
     *
     * A plain list rather than a Flow because the one caller -- export -- needs the vault as it is
     * at the moment the user confirmed, not a subscription that would re-fire mid-write. Reads go
     * through the same mapper as everything else, so this returns plaintext passwords: it is the
     * one method in the app that materialises the whole vault in the clear, and the only legitimate
     * reason to call it is to immediately re-encrypt under a passphrase the user just chose.
     */
    suspend fun getAll(): List<Credential>

    /**
     * Every credential stored under [username], compared case-insensitively.
     *
     * The narrow read behind duplicate detection: username equality is selective enough to keep the
     * SQLCipher page decryptions proportional to real candidates, and the rest of the rule -- URL
     * host normalisation -- is applied in Kotlin afterwards. Returns decrypted models like every
     * other read here, because the caller has to compare passwords to say what an update changes.
     */
    suspend fun findByUsername(username: String): List<Credential>

    suspend fun add(credential: Credential): Long

    /**
     * Inserts [credentials] as new rows and returns how many landed.
     *
     * One call rather than a loop of [add] because Room wraps a single insert of a list in one
     * transaction: an import either arrives whole or not at all, instead of leaving half a vault
     * behind when the process dies partway. Ids on the incoming models are ignored -- the database
     * assigns its own.
     */
    suspend fun addAll(credentials: List<Credential>): Int

    suspend fun update(credential: Credential)
    suspend fun delete(id: Long)
}
