package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.export.DocumentStore
import com.vaultkeeper.app.domain.export.VaultExportCodec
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
// The dispatcher is a constructor parameter for the same reason PinManager takes one: 600,000
// rounds of PBKDF2 must not run on the main thread, and a test needs to put that work on its own
// scheduler rather than race a real background thread.
class ExportVaultUseCase(
    private val repository: CredentialRepository,
    private val groupRepository: GroupRepository,
    private val codec: VaultExportCodec,
    private val documentStore: DocumentStore,
    private val dispatcher: CoroutineDispatcher,
) {

    /**
     * Seals the vault under [passphrase] and writes it to [uri].
     *
     * [passphrase] is a CharArray so the caller can zero it afterwards. It is read, never retained.
     */
    suspend operator fun invoke(uri: String, passphrase: CharArray): ExportResult =
        withContext(dispatcher) {
            if (passphrase.size < MIN_PASSPHRASE_LENGTH) {
                return@withContext ExportResult.PassphraseTooShort
            }

            val credentials = repository.getAll()
            // Nothing to protect, so write nothing. An empty file would still look like a valid
            // backup and leave the user believing their vault was saved somewhere.
            if (credentials.isEmpty()) return@withContext ExportResult.EmptyVault

            // Every group, not only the ones in use: an empty group is still something the user
            // made, and a backup that quietly drops it does not restore the vault they had.
            val groupNames = groupRepository.getAll().map { it.name }

            val bytes = codec.encrypt(credentials, groupNames, passphrase)
            try {
                documentStore.write(uri, bytes)
            } catch (e: Exception) {
                // Anything the Storage Access Framework can throw: a revoked permission, a
                // removed SD card, a provider that died. Caught broadly and deliberately -- the
                // vault is unchanged either way, so the only correct response is to tell the user
                // the file was not written rather than to crash the app holding their passwords.
                return@withContext ExportResult.WriteFailed(e.message ?: "The file could not be written.")
            } finally {
                // The sealed bytes are not secret without the passphrase, but they are still every
                // password the user has. Same best-effort reasoning as VaultSession.lock().
                bytes.fill(0)
            }

            ExportResult.Exported(credentials.size)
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

/** What an export attempt did, in terms the UI can render without re-deriving anything. */
sealed interface ExportResult {
    data class Exported(val count: Int) : ExportResult
    data object EmptyVault : ExportResult
    data object PassphraseTooShort : ExportResult
    data class WriteFailed(val reason: String) : ExportResult
}
