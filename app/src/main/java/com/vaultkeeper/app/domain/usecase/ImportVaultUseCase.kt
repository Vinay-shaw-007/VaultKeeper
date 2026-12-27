package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.backup.BackupLog
import com.vaultkeeper.app.domain.export.DocumentStore
import com.vaultkeeper.app.domain.export.ImportOutcome
import com.vaultkeeper.app.domain.export.VaultExportCodec
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.repository.GroupRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

// LEARN: Import merges -- it adds every credential in the file and removes nothing.
//
// The alternative, "restore" semantics that wipe the vault first, reads more like a backup tool and
// is probably what the word suggests. It is also the only version of this feature that can destroy
// data, and it would do so in exactly the situation where the user is least able to recover: they
// are importing because they are unsure where their passwords currently live. Picking the wrong
// file, or the right file on the wrong device, would be unrecoverable -- by design there is no
// other copy.
//
// Merging keeps the same fail-safe direction the rest of the app already chose: undo-delete hides a
// row for four seconds rather than deleting it and restoring it later, and a missing Room migration
// fails loudly rather than dropping the table. The cost is that importing the same file twice
// leaves duplicates the user can see and delete -- a visible, reversible annoyance, against a
// silent and permanent loss.
class ImportVaultUseCase(
    private val repository: CredentialRepository,
    private val groupRepository: GroupRepository,
    private val codec: VaultExportCodec,
    private val documentStore: DocumentStore,
    private val backupLog: BackupLog,
    private val dispatcher: CoroutineDispatcher,
) {

    /**
     * Reads [uri], decrypts it with [passphrase], and adds what it holds to the vault.
     *
     * The insert happens only on [ImportOutcome.Success], so a wrong passphrase or an unreadable
     * file leaves the vault exactly as it was. Passwords are re-encrypted with *this* device's
     * Keystore key on the way in -- see CredentialRepositoryImpl.addAll.
     */
    suspend operator fun invoke(uri: String, passphrase: CharArray): ImportResult =
        withContext(dispatcher) {
            val bytes = try {
                documentStore.read(uri)
            } catch (e: Exception) {
                // As in the export path: every way the Storage Access Framework can fail means the
                // same thing to the user, and none of them should crash an app holding a vault.
                return@withContext ImportResult.Unreadable(
                    e.message ?: "The file could not be opened.",
                )
            }

            try {
                when (val outcome = codec.decrypt(bytes, passphrase)) {
                    is ImportOutcome.Success ->
                        if (outcome.credentials.isEmpty()) {
                            ImportResult.Empty
                        } else {
                            ImportResult.Imported(add(outcome))
                        }

                    ImportOutcome.WrongPassphrase -> ImportResult.WrongPassphrase
                    is ImportOutcome.NotAnExport -> ImportResult.Unreadable(outcome.reason)
                }
            } finally {
                bytes.fill(0)
            }
        }

    private suspend fun add(outcome: ImportOutcome.Success): Int {
        val wasEmpty = repository.getSummaries().isEmpty()
        val count = repository.addAll(groupRepository.file(outcome.credentials, outcome.groups))
        // On a new phone the file just read is a backup of everything there is, and being told to
        // make one straight after using it would be odd. With anything else here, it is not.
        if (wasEmpty) backupLog.update { it.copy(lastBackupAt = System.currentTimeMillis()) }
        return count
    }
}

/** What an import attempt did, in terms the UI can render without re-deriving anything. */
sealed interface ImportResult {
    data class Imported(val count: Int) : ImportResult
    data object Empty : ImportResult
    data object WrongPassphrase : ImportResult
    data class Unreadable(val reason: String) : ImportResult
}
