package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.backup.BackupLog
import com.vaultkeeper.app.domain.export.DocumentStore
import com.vaultkeeper.app.domain.export.VaultExportCodec
import com.vaultkeeper.app.domain.model.StoredCredential
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.repository.GroupRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

// LEARN: A use-case for what looks like three lines of orchestration earns its place by what it
// keeps out of the ViewModel: the fact that the vault is read in the clear at all. Export is the
// only operation in the app that materialises every password at once, so confining it to one named
// class gives "what code can see the whole vault?" a short, greppable answer.
//
// The passphrase minimum lives here rather than only on the screen. A screen-level check guards the
// one path that screen happens to take; a check at the boundary guards every future caller, and
// this is the last boundary where a weak passphrase is still recoverable -- once the bytes are
// written, nothing downstream can strengthen them.
//
// Sealing and writing are two calls because the system file picker sits between them, and the user
// can stay in it for as long as they like -- long enough for the vault to lock. Sealing first means
// the wait holds ciphertext and nothing else: writing needs neither the passphrase nor an open
// vault. When it was one call after the picker, a lock in that gap lost the typed passphrase and
// left an empty file that looked like a backup.
//
// The dispatcher is a constructor parameter for the same reason PinManager takes one: 600,000
// rounds of PBKDF2 must not run on the main thread, and a test needs to put that work on its own
// scheduler rather than race a real background thread.
class ExportVaultUseCase(
    private val repository: CredentialRepository,
    private val groupRepository: GroupRepository,
    private val codec: VaultExportCodec,
    private val documentStore: DocumentStore,
    private val backupLog: BackupLog,
    private val dispatcher: CoroutineDispatcher,
) {

    /**
     * Encrypts the whole vault under [passphrase], in memory. Nothing is written yet.
     *
     * [passphrase] is a CharArray so the caller can zero it afterwards. It is read, never retained.
     */
    suspend fun seal(passphrase: CharArray): SealResult =
        withContext(dispatcher) {
            if (passphrase.size < MIN_PASSPHRASE_LENGTH) {
                return@withContext SealResult.PassphraseTooShort
            }

            val takenAt = System.currentTimeMillis()
            val stored = repository.getAll()
            // Nothing to protect, so write nothing. An empty file would still look like a valid
            // backup and leave the user believing their vault was saved somewhere.
            if (stored.isEmpty()) return@withContext SealResult.EmptyVault

            // An entry whose password will not open is left out, because the file has nothing to
            // say about it, but one bad entry must not cost the user a backup of the other forty.
            // It is left out by name: a backup that is quietly incomplete is found out about on
            // the new phone, when the old one is gone.
            val readable = stored.filterIsInstance<StoredCredential.Readable>()
            val credentials = readable.map { it.credential }
            val leftOut = stored.filterIsInstance<StoredCredential.Damaged>()
                .map { it.summary.fullName }
            if (credentials.isEmpty()) return@withContext SealResult.NothingReadable

            // Every group, not only the ones in use: an empty group is still something the user
            // made, and a backup that quietly drops it does not restore the vault they had.
            val groupNames = groupRepository.getAll().map { it.name }

            SealResult.Sealed(
                SealedVault(
                    bytes = codec.encrypt(credentials, groupNames, passphrase),
                    count = credentials.size,
                    leftOut = leftOut,
                    incomplete = readable.filter { it.unreadable.isNotEmpty() }.map { it.credential.fullName },
                    takenAt = takenAt,
                ),
            )
        }

    /** Writes [sealed] to [uri] and wipes it, whether or not the write worked. */
    suspend fun write(uri: String, sealed: SealedVault): ExportResult =
        withContext(dispatcher) {
            try {
                documentStore.write(uri, sealed.bytes)
            } catch (e: Exception) {
                // Anything the Storage Access Framework can throw: a revoked permission, a
                // removed SD card, a provider that died. Caught broadly and deliberately -- the
                // vault is unchanged either way, so the only correct response is to tell the user
                // the file was not written rather than to crash the app holding their passwords.
                return@withContext ExportResult.WriteFailed(e.message ?: "The file could not be written.")
            } finally {
                sealed.wipe()
            }

            // From when the vault was read and not from now: a login changed while the file picker
            // was open is not in the file.
            backupLog.update { it.copy(lastBackupAt = sealed.takenAt) }
            ExportResult.Exported(sealed.count, sealed.leftOut, sealed.incomplete)
        }

    companion object {
        /**
         * Twelve characters, against the app PIN's four, and the gap is the whole design.
         *
         * A 4-digit PIN is defensible inside the app because a device-bound Keystore key means an
         * attacker cannot test guesses anywhere but on this phone, where a persisted five-strike
         * lockout is waiting. An export file carries none of that with it: every guess against it
         * is free, parallel and off-device, so the passphrase carries the whole weight alone. That
         * is precisely why the export must not reuse the PIN.
         */
        const val MIN_PASSPHRASE_LENGTH: Int = 12
    }
}

/**
 * An encrypted copy of the vault that has not been written anywhere yet.
 *
 * [leftOut] names the entries that are not in it because their passwords could not be read, and
 * [incomplete] those that are in it without their notes or one-time code, for the same reason.
 */
class SealedVault(
    val bytes: ByteArray,
    val count: Int,
    val leftOut: List<String>,
    val incomplete: List<String>,
    val takenAt: Long,
) {

    /**
     * The sealed bytes are not secret without the passphrase, but they are still every password the
     * user has. Same best-effort reasoning as VaultSession.lock().
     */
    fun wipe() = bytes.fill(0)
}

/** What sealing the vault did, in terms the UI can render without re-deriving anything. */
sealed interface SealResult {
    class Sealed(val vault: SealedVault) : SealResult
    data object EmptyVault : SealResult

    /** There are entries, and not one of their passwords can be decrypted. */
    data object NothingReadable : SealResult
    data object PassphraseTooShort : SealResult
}

/** What writing the sealed vault did. */
sealed interface ExportResult {
    data class Exported(
        val count: Int,
        val leftOut: List<String> = emptyList(),
        val incomplete: List<String> = emptyList(),
    ) : ExportResult
    data class WriteFailed(val reason: String) : ExportResult
}
