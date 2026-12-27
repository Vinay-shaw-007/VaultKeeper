package com.vaultkeeper.app.domain.repository

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialExtras
import com.vaultkeeper.app.domain.model.CredentialField
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.model.StoredCredential
import kotlinx.coroutines.flow.Flow

// LEARN: This interface sits in domain rather than data to invert the dependency arrow.
// Domain states what it needs; data supplies it. The payoff is concrete: use-cases compile
// with no Room or SQLCipher on the classpath and can be tested against a fake in milliseconds,
// and replacing the storage engine later edits one class in data/repository without touching
// a single use-case. Reads return Flow so the UI re-renders when the vault changes underneath it.
//
// LEARN: The return types say what each call costs. CredentialSummary has nothing sealed in it and is
// cheap however many come back. StoredCredential means the Keystore decrypted something, which on a
// phone with a StrongBox chip takes about 150 ms for each password, note and one-time code key, and
// that it might have failed. Only two reads return it: getById, for an entry about to be edited or
// compared, and getAll, for the export whose whole job is reading everything. Somebody who only wants
// the password, or only what goes with it, asks for that and waits for no more than that.
//
// None of these fail while the vault is locked. They wait for an unlock -- see VaultConnection.
interface CredentialRepository {
    fun observeAll(): Flow<List<CredentialSummary>>
    fun search(query: String): Flow<List<CredentialSummary>>
    fun observeById(id: Long): Flow<CredentialSummary?>

    /** Every credential without its password, as a one-shot snapshot for autofill to match over. */
    suspend fun getSummaries(): List<CredentialSummary>

    /**
     * Every credential stored under [username], compared case-insensitively.
     *
     * The narrow read behind duplicate detection. No passwords, because most people use one email
     * address everywhere: "every credential with this username" is often the entire vault, and
     * decrypting that to answer "is this one already here?" would freeze every save.
     */
    suspend fun findByUsername(username: String): List<CredentialSummary>

    /** One credential with everything in it that can be decrypted, or null if it is gone. */
    suspend fun getById(id: Long): StoredCredential?

    /** The password of one credential, or null if it is gone or cannot be decrypted. */
    suspend fun getPassword(id: Long): String?

    /** The notes and the one-time code key of one credential, or null if it is gone. */
    suspend fun getExtras(id: Long): CredentialExtras?

    /**
     * Every credential, decrypted, as a one-shot snapshot.
     *
     * A plain list rather than a Flow because the one caller -- export -- needs the vault as it is
     * at the moment the user confirmed, not a subscription that would re-fire mid-write. It is the
     * one method in the app that materialises the whole vault in the clear, and the only legitimate
     * reason to call it is to immediately re-encrypt under a passphrase the user just chose.
     */
    suspend fun getAll(): List<StoredCredential>

    suspend fun add(credential: Credential): Long

    /**
     * Inserts [credentials] as new rows and returns how many landed.
     *
     * One call rather than a loop of [add] because Room wraps a single insert of a list in one
     * transaction: an import either arrives whole or not at all, instead of leaving half a vault
     * behind when the process dies partway. Ids on the incoming models are ignored -- the database
     * assigns its own.
     *
     * [onSealed] is told how many are encrypted so far, from a background thread. A phone with a
     * StrongBox chip manages about seven a second, so an import of a few hundred takes long enough
     * that somebody watching needs to see it moving.
     */
    suspend fun addAll(credentials: List<Credential>, onSealed: (Int) -> Unit = {}): Int

    /**
     * Writes [credential] over the stored one, except for the fields in [keep].
     *
     * Of those only [CredentialField.NOTES] and [CredentialField.ONE_TIME_CODE] mean anything. They
     * stay exactly as they are stored, unopened, which is the only way to save an entry whose notes
     * cannot be read without destroying them.
     */
    suspend fun update(credential: Credential, keep: Set<CredentialField> = emptySet())
    suspend fun delete(id: Long)
}
