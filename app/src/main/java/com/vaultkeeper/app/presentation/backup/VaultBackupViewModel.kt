package com.vaultkeeper.app.presentation.backup

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.domain.backup.BackupLog
import com.vaultkeeper.app.domain.backup.BackupRules
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.usecase.ExportResult
import com.vaultkeeper.app.domain.usecase.ExportVaultUseCase
import com.vaultkeeper.app.domain.usecase.ImportResult
import com.vaultkeeper.app.domain.usecase.ImportVaultUseCase
import com.vaultkeeper.app.domain.usecase.SealResult
import com.vaultkeeper.app.domain.usecase.SealedVault
import com.vaultkeeper.app.presentation.lock.UnlockGate
import com.vaultkeeper.app.security.BiometricHelper
import com.vaultkeeper.app.security.PinManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A one-line result banner. [isError] picks the colour; the screen does no interpretation. */
data class BackupMessage(val text: String, val isError: Boolean)

/** Where the export flow currently is. Exhaustive, so the UI cannot forget a case. */
enum class ExportStage {
    /** Nothing in progress. */
    Idle,

    /** The passphrase was accepted; waiting for the user to prove who they are. */
    AwaitingReauth,

    /** Re-authenticated and sealed; waiting for the system file picker. */
    ChoosingDestination,

    /** Deriving the key and sealing the vault, or writing the finished file. */
    Working,
}

data class BackupUiState(
    val exportStage: ExportStage = ExportStage.Idle,
    val importing: Boolean = false,
    val message: BackupMessage? = null,
    val selectedImportUri: String? = null,
) {
    val busy: Boolean get() = importing || exportStage == ExportStage.Working
}

/** How much of the vault is in a file somewhere. */
data class BackupStatus(
    val total: Int,
    /** Added or changed since the last backup. */
    val unsaved: Int,
    val lastBackupAt: Long?,
    val remindersOn: Boolean,
)

// LEARN: Why export re-authenticates even though the vault is already unlocked.
//
// Every other screen behind the lock reveals one password at a time, on purpose, after a tap. This
// one writes all of them into a file that leaves the device -- it is the single highest-value action
// in the app, and the only one whose damage cannot be undone by locking the phone again. An
// unlocked handset left on a desk for two minutes is enough to walk the whole vault out of the
// building otherwise. Re-prompting turns that into something that needs the user's finger or their
// PIN, and it costs no new cryptography: PinManager.verifyPin already *is* a decryption, so a wrong
// PIN here fails a GCM tag rather than a boolean comparison. It is the same UnlockGate the lock
// screen uses, so a wrong PIN here and a wrong PIN there count toward one lockout.
//
// Import deliberately does not re-authenticate. It only adds rows, reveals nothing, and destroys
// nothing -- the asymmetry follows the damage, not the ceremony.
//
// LEARN: The passphrase is never a field on this ViewModel. It lives in the screen's `remember`
// state and arrives as a call argument, the same rule LockScreen follows for the PIN, and for the
// same reason: a ViewModel field survives longer than the interaction and is reachable from
// anything holding the ViewModel. Note the flow below hands the raw CharArray straight to the
// use-case and zeroes it in `finally`.
@HiltViewModel
class VaultBackupViewModel @Inject constructor(
    private val exportVault: ExportVaultUseCase,
    private val importVault: ImportVaultUseCase,
    private val backupLog: BackupLog,
    repository: CredentialRepository,
    pinManager: PinManager,
    biometricHelper: BiometricHelper,
) : ViewModel() {

    /** Null until the vault has been read. */
    val status: StateFlow<BackupStatus?> = combine(repository.observeAll(), backupLog.state) { entries, log ->
        BackupStatus(
            total = entries.size,
            unsaved = BackupRules.unsaved(entries, log.lastBackupAt),
            lastBackupAt = log.lastBackupAt,
            remindersOn = log.remindersOn,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(CACHE_TIMEOUT_MILLIS), initialValue = null)

    fun onRemindersChange(on: Boolean) = backupLog.update { it.copy(remindersOn = on) }

    /** Asks for the PIN or a fingerprint before an export. */
    val gate = UnlockGate(pinManager, biometricHelper, viewModelScope)

    private val _state = MutableStateFlow(BackupUiState())
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    /**
     * Asks the screen to open the system "create document" picker.
     *
     * One-shot, so not a StateFlow: that would replay it to the next collector, and rotating the
     * device mid-export would summon a second file picker on top of the first. A Channel rather
     * than the SharedFlow the credential form uses, because sealing a large vault takes several seconds
     * and the user may have left by the time it ends. A SharedFlow drops an event nobody is
     * collecting; a channel keeps this one until the screen is back in front.
     */
    private val _createDocumentRequest = Channel<String>(Channel.CONFLATED)
    val createDocumentRequest: Flow<String> = _createDocumentRequest.receiveAsFlow()

    /**
     * The encrypted export, held only while the file picker is open.
     *
     * Its presence is the proof that somebody re-authenticated: nothing but [sealExport] sets it.
     * It is ciphertext, so holding it across a lock gives nothing away.
     */
    private var sealed: SealedVault? = null

    /**
     * Validates the typed passphrase and, if it holds up, opens the re-authentication gate.
     *
     * Validation happens before the prompt so the user is not asked for a fingerprint only to be
     * told afterwards that their passphrase was too short.
     */
    fun beginExport(passphrase: String, confirmation: String) {
        val problem = validate(passphrase, confirmation)
        if (problem != null) {
            _state.value = _state.value.copy(message = BackupMessage(problem, isError = true))
            return
        }
        _state.value = _state.value.copy(
            exportStage = ExportStage.AwaitingReauth,
            message = null,
        )
    }

    /** Abandons the export, e.g. the user dismissed the re-auth dialog or the file picker. */
    fun cancelExport() {
        discardSealed()
        gate.dismissError()
        _state.value = _state.value.copy(exportStage = ExportStage.Idle)
    }

    /**
     * Re-authentication by PIN.
     *
     * [pin] and [passphrase] are parameters and nothing else, exactly as in UnlockGate -- neither
     * is ever assigned to a field, so they cannot outlive this call.
     */
    fun submitReauthPin(pin: String, passphrase: String) {
        if (_state.value.exportStage != ExportStage.AwaitingReauth) return
        gate.submitPin(pin) { sealExport(passphrase) }
    }

    /** Re-authentication by Class 3 biometric, unwrapping the same passphrase the PIN would. */
    fun reauthWithBiometric(activity: FragmentActivity, passphrase: String) {
        if (_state.value.exportStage != ExportStage.AwaitingReauth) return
        gate.useBiometric(activity) { sealExport(passphrase) }
    }

    /**
     * Writes the export to the destination the user picked. Works while the vault is locked.
     *
     * With nothing sealed there is nothing to write, which is what stops this being a way around
     * the re-authentication gate. It also happens honestly: Android can kill the app while the
     * picker is open, and the picker has already created the file by then, so say it is not a
     * backup.
     */
    fun exportTo(uri: String) {
        val vault = sealed
        if (vault == null) {
            _state.value = _state.value.copy(
                exportStage = ExportStage.Idle,
                message = BackupMessage(INTERRUPTED_MESSAGE, isError = true),
            )
            return
        }
        sealed = null
        _state.value = _state.value.copy(exportStage = ExportStage.Working, message = null)

        viewModelScope.launch {
            val result = exportVault.write(uri, vault)
            _state.value = _state.value.copy(
                exportStage = ExportStage.Idle,
                message = result.toMessage(),
            )
        }
    }

    /** Records the file the user picked to import from; the passphrase is asked for afterwards. */
    fun onImportFileSelected(uri: String) {
        _state.value = _state.value.copy(selectedImportUri = uri, message = null)
    }

    fun clearImportFile() {
        _state.value = _state.value.copy(selectedImportUri = null)
    }

    fun import(uri: String, passphrase: String) {
        if (_state.value.busy) return
        if (passphrase.isEmpty()) {
            _state.value = _state.value.copy(
                message = BackupMessage("Enter the passphrase for this file.", isError = true),
            )
            return
        }
        _state.value = _state.value.copy(importing = true, message = null)

        viewModelScope.launch {
            val characters = passphrase.toCharArray()
            val result = try {
                importVault(uri, characters)
            } finally {
                characters.fill(' ')
            }
            _state.value = _state.value.copy(
                importing = false,
                message = result.toMessage(),
                // Keep the file selected on failure so the user can retype the passphrase without
                // hunting through the picker again; clear it once the import has landed.
                selectedImportUri = if (result is ImportResult.Imported) null else uri,
            )
        }
    }

    fun dismissMessage() {
        _state.value = _state.value.copy(message = null)
    }

    /** Called only once somebody has re-authenticated: encrypts the vault, then asks where to put it. */
    private suspend fun sealExport(passphrase: String) {
        // Checking a PIN takes half a second, which is long enough to have pressed Cancel.
        if (_state.value.exportStage != ExportStage.AwaitingReauth) return
        _state.value = _state.value.copy(exportStage = ExportStage.Working)
        val characters = passphrase.toCharArray()
        val result = try {
            exportVault.seal(characters)
        } finally {
            characters.fill(' ')
        }
        when (result) {
            is SealResult.Sealed -> {
                discardSealed()
                sealed = result.vault
                _state.value = _state.value.copy(exportStage = ExportStage.ChoosingDestination)
                _createDocumentRequest.send(suggestedFileName())
            }

            SealResult.EmptyVault -> failExport("There is nothing to export yet.")
            SealResult.NothingReadable -> failExport(
                "None of the passwords in this vault could be read, so there is nothing to export.",
            )
            SealResult.PassphraseTooShort -> failExport(TOO_SHORT_MESSAGE)
        }
    }

    private fun failExport(reason: String) {
        _state.value = _state.value.copy(
            exportStage = ExportStage.Idle,
            message = BackupMessage(reason, isError = true),
        )
    }

    private fun discardSealed() {
        sealed?.wipe()
        sealed = null
    }

    override fun onCleared() = discardSealed()

    private fun validate(passphrase: String, confirmation: String): String? = when {
        passphrase.length < ExportVaultUseCase.MIN_PASSPHRASE_LENGTH -> TOO_SHORT_MESSAGE

        passphrase != confirmation -> "The two passphrases do not match."
        else -> null
    }

    private fun ExportResult.toMessage(): BackupMessage = when (this) {
        is ExportResult.Exported -> if (leftOut.isEmpty() && incomplete.isEmpty()) {
            BackupMessage(
                "Exported $count ${entries(count)}. Keep this file somewhere safe.",
                isError = false,
            )
        } else {
            // An error although the file was written, because it is not the backup that was asked
            // for, and a green banner is what people read as "done".
            val missing = listOfNotNull(
                leftOut.takeIf { it.isNotEmpty() }?.let {
                    if (it.size == 1) {
                        "1 was left out because its password could not be read: ${named(it)}."
                    } else {
                        "${it.size} were left out because their passwords could not be read: ${named(it)}."
                    }
                },
                incomplete.takeIf { it.isNotEmpty() }?.let {
                    "Notes or a one-time code could not be read and are missing from: ${named(it)}."
                },
            )
            BackupMessage(
                "Exported $count ${entries(count)}, but this backup is not complete. " +
                    missing.joinToString(" "),
                isError = true,
            )
        }

        is ExportResult.WriteFailed -> BackupMessage(reason, isError = true)
    }

    private fun ImportResult.toMessage(): BackupMessage = when (this) {
        is ImportResult.Imported ->
            BackupMessage("Imported $count ${entries(count)}.", isError = false)

        ImportResult.Empty ->
            BackupMessage("That export contains no credentials.", isError = true)

        ImportResult.WrongPassphrase -> BackupMessage(
            "That passphrase does not open this file.",
            isError = true,
        )

        is ImportResult.Unreadable -> BackupMessage(reason, isError = true)
    }

    private fun named(entries: List<String>) = entries.joinToString(", ", limit = 10)

    private fun entries(count: Int) = if (count == 1) "credential" else "credentials"

    /**
     * Dated, so successive exports do not silently overwrite one another in the picker.
     *
     * java.time is available unconditionally at minSdk 29, so no desugaring is involved.
     */
    private fun suggestedFileName(): String =
        "vaultkeeper-${java.time.LocalDate.now()}$FILE_EXTENSION"

    companion object {
        private const val CACHE_TIMEOUT_MILLIS = 5_000L

        /** Not .json or .txt: nothing should offer to preview or index a file full of passwords. */
        const val FILE_EXTENSION: String = ".vkx"

        /** Opaque, so no app claims the file and no indexer tries to read it. */
        const val MIME_TYPE: String = "application/octet-stream"

        const val TOO_SHORT_MESSAGE: String =
            "Use at least ${ExportVaultUseCase.MIN_PASSPHRASE_LENGTH} characters."
        const val INTERRUPTED_MESSAGE: String =
            "The export was interrupted, so nothing was written to that file. Export again."
    }
}
