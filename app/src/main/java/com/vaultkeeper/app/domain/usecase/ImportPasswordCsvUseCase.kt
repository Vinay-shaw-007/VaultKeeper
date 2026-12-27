package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.csv.PasswordCsv
import com.vaultkeeper.app.domain.csv.PasswordCsvContent
import com.vaultkeeper.app.domain.export.DocumentStore
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialField
import com.vaultkeeper.app.domain.model.CredentialInfo
import com.vaultkeeper.app.domain.model.CredentialMatching
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.model.StoredCredential
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.repository.GroupRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

// LEARN: Moving in from another password manager. Like ImportVaultUseCase it only ever adds, for the
// reasons given there, with one difference: a login that is already in the vault, password and all,
// is skipped. A backup is imported once onto a new phone. A CSV gets imported twice, because the
// first go was a try-out, or because half of it had been typed in by hand before giving up. Skipping
// an exact copy loses nothing. If the copy in the file has notes or a one-time code that the one in
// the vault lacks, they are added to it. One that differs in anything else is added beside the old
// one, since nothing here knows which of the two is current. Nothing is ever overwritten.
//
// The file is read again for the import and not kept from the check. In between there is a screen
// somebody may sit on for a while, and a vault that has locked itself in the meantime should not
// have a hundred readable passwords waiting outside it.
class ImportPasswordCsvUseCase(
    private val repository: CredentialRepository,
    private val groupRepository: GroupRepository,
    private val documentStore: DocumentStore,
    private val dispatcher: CoroutineDispatcher,
) {

    /** Reads the file at [uri] and says what is in it. Nothing is stored. */
    suspend fun check(uri: String): CsvCheck = withContext(dispatcher) {
        when (val content = read(uri)) {
            is PasswordCsvContent.NotPasswords -> CsvCheck.Unusable(content.reason)
            is PasswordCsvContent.Logins ->
                if (content.credentials.isEmpty()) {
                    CsvCheck.Unusable("There are no logins with a password in this file.")
                } else {
                    CsvCheck.Usable(
                        logins = content.credentials.size,
                        withoutPassword = content.withoutPassword,
                        unreadable = content.unreadable,
                        withoutCodes = content.withoutCodes,
                    )
                }
        }
    }

    /**
     * Adds the logins in the file at [uri] to the vault, all of them or none.
     *
     * [onProgress] is told how much of the work is done, from 0 to 1, from a background thread.
     */
    suspend operator fun invoke(uri: String, onProgress: (Float) -> Unit = {}): CsvImport =
        withContext(dispatcher) {
            val content = when (val content = read(uri)) {
                is PasswordCsvContent.NotPasswords -> return@withContext CsvImport.Failed(content.reason)
                is PasswordCsvContent.Logins -> content
            }

            val alike = findAlike(content.credentials)
            val toOpen = alike.flatMap { it.second }.distinctBy { it.id }
            // Opening a stored entry costs about as much as sealing a new one, so they count the same.
            val steps = (toOpen.size + content.credentials.size).toFloat()

            val stored = HashMap<Long, StoredCredential>()
            toOpen.forEachIndexed { index, summary ->
                repository.getById(summary.id)?.let { stored[summary.id] = it }
                onProgress((index + 1) / steps)
            }

            var alreadyThere = 0
            val completed = LinkedHashMap<Long, StoredCredential.Readable>()
            val new = alike.filter { (credential, existing) ->
                val same = existing.firstNotNullOfOrNull { summary ->
                    (stored[summary.id] as? StoredCredential.Readable)?.takeIf { it.agreesWith(credential) }
                } ?: return@filter true
                val whole = same.completedBy(credential)
                if (whole == same) {
                    alreadyThere++
                } else {
                    // Kept up to date, so that a second row for the same login is compared with
                    // what the first one left behind.
                    stored[whole.credential.id] = whole
                    completed[whole.credential.id] = whole
                }
                false
            }

            val now = System.currentTimeMillis()
            val arriving = groupRepository.file(new.map { it.first })
                .map { it.copy(createdAtEpochMillis = now, updatedAtEpochMillis = now) }
            if (arriving.isNotEmpty()) {
                repository.addAll(arriving) { sealed -> onProgress((toOpen.size + sealed) / steps) }
            }
            // After the new ones and one at a time. Stopping in between loses nothing: the next
            // import of the same file finds what is still missing.
            completed.values.forEachIndexed { index, whole ->
                repository.update(whole.credential.copy(updatedAtEpochMillis = now), keep = whole.unreadable)
                onProgress((toOpen.size + arriving.size + index + 1) / steps)
            }

            CsvImport.Done(
                added = arriving.size,
                alreadyThere = alreadyThere,
                completed = completed.size,
                besideAnother = new.count { (credential, existing) ->
                    existing.any { CredentialMatching.isSamePlace(credential, it) }
                },
            )
        }

    /**
     * Whether this entry and [arriving] can be one and the same: the password matches, and nothing
     * they both have differs. Notes that cannot be read count as different, because they might.
     */
    private fun StoredCredential.Readable.agreesWith(arriving: Credential): Boolean =
        credential.password == arriving.password &&
            (arriving.notes.isEmpty() || credential.notes == arriving.notes || lacks(CredentialField.NOTES)) &&
            (arriving.totp == null || credential.totp == arriving.totp || lacks(CredentialField.ONE_TIME_CODE))

    private fun StoredCredential.Readable.lacks(field: CredentialField): Boolean =
        field !in unreadable && when (field) {
            CredentialField.NOTES -> credential.notes.isBlank()
            CredentialField.ONE_TIME_CODE -> credential.totp == null
            else -> false
        }

    /** This entry with whatever it does not have and [arriving] does. */
    private fun StoredCredential.Readable.completedBy(arriving: Credential): StoredCredential.Readable =
        copy(
            credential = credential.copy(
                notes = credential.notes.ifBlank { arriving.notes },
                totp = credential.totp ?: arriving.totp,
            ),
        )

    /** Deletes the file at [uri]. False if whoever keeps it would not. */
    suspend fun deleteFile(uri: String): Boolean = withContext(dispatcher) { documentStore.delete(uri) }

    /**
     * Each login with the entries in the vault that may be the same one: the same account on the same
     * site, or the same username where neither says what it is for.
     *
     * The second kind is no duplicate anywhere else in the app, since saying nothing is not saying the
     * same. Here the password is compared as well, and without this an entry that has only a
     * username and a password would be added again by every import of its file.
     */
    private suspend fun findAlike(
        credentials: List<Credential>,
    ): List<Pair<Credential, List<CredentialSummary>>> {
        val byUsername = repository.getSummaries().groupBy { it.username.trim().lowercase() }
        return credentials.map { credential ->
            credential to byUsername[credential.username.lowercase()].orEmpty()
                .filter {
                    CredentialMatching.isSamePlace(credential, it) || (credential.isForNowhere() && it.isForNowhere())
                }
        }
    }

    private fun CredentialInfo.isForNowhere(): Boolean = siteName.isBlank() && siteUrl.isNullOrBlank()

    private fun read(uri: String): PasswordCsvContent {
        val bytes = try {
            documentStore.read(uri)
        } catch (e: Exception) {
            // As in ImportVaultUseCase: whatever went wrong, the file could not be opened.
            return PasswordCsvContent.NotPasswords(e.message ?: "The file could not be opened.")
        }
        return try {
            // Refuses bytes that are not UTF-8 where the usual conversion would put a question mark
            // in their place. In a password that is a wrong password.
            val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            PasswordCsv.read(text)
        } catch (_: CharacterCodingException) {
            PasswordCsvContent.NotPasswords(
                "This isn't a CSV file VaultKeeper can read. If it has been opened in a spreadsheet, " +
                    "export it again and choose the new file.",
            )
        } finally {
            bytes.fill(0)
        }
    }
}

/** What is in a file somebody chose. */
sealed interface CsvCheck {
    data class Usable(
        val logins: Int,
        val withoutPassword: Int,
        val unreadable: Int,
        /** Logins that will come in without their one-time codes. See [PasswordCsvContent.Logins]. */
        val withoutCodes: Int = 0,
    ) : CsvCheck

    data class Unusable(val reason: String) : CsvCheck
}

/** What an import did. */
sealed interface CsvImport {
    data class Done(
        val added: Int,
        /** Skipped, because the same login with the same password was in the vault. */
        val alreadyThere: Int = 0,
        /** In the vault already, and given the notes or the one-time code they lacked. */
        val completed: Int = 0,
        /** Of the added ones, how many now sit beside an entry for the same login that differs. */
        val besideAnother: Int = 0,
    ) : CsvImport

    data class Failed(val reason: String) : CsvImport
}
