package com.vaultkeeper.app.presentation.backup

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.domain.usecase.ExportResult
import com.vaultkeeper.app.domain.usecase.ExportVaultUseCase
import com.vaultkeeper.app.domain.usecase.ImportResult
import com.vaultkeeper.app.domain.usecase.ImportVaultUseCase
import com.vaultkeeper.app.domain.usecase.SealResult
import com.vaultkeeper.app.domain.usecase.SealedVault
import com.vaultkeeper.app.security.BiometricHelper
import com.vaultkeeper.app.security.BiometricResult
import com.vaultkeeper.app.security.PinManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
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
    val reauthError: String? = null,
    val selectedImportUri: String? = null,
) {
    val busy: Boolean get() = importing || exportStage == ExportStage.Working
}

// LEARN: Why export re-authenticates even though the vault is already unlocked.
//
// Every other screen behind the lock reveals one password at a time, on purpose, after a tap. This
// one writes all of them into a file that leaves the device -- it is the single highest-value action
// in the app, and the only one whose damage cannot be undone by locking the phone again. An
// unlocked handset left on a desk for two minutes is enough to walk the whole vault out of the
// building otherwise. Re-prompting turns that into something that needs the user's finger or their
// PIN, and it costs no new cryptography: PinManager.verifyPin already *is* a decryption, so a wrong
// PIN here fails a GCM tag rather than a boolean comparison, and it counts toward the same
// persisted five-strike lockout as the lock screen.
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
    private val pinManager: PinManager,
    private val biometricHelper: BiometricHelper,
) : ViewModel() {

    private val _state = MutableStateFlow(BackupUiState())
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    /**
     * Asks the screen to open the system "create document" picker.
     *
     * One-shot, so not a StateFlow: that would replay it to the next collector, and rotating the
     * device mid-export would summon a second file picker on top of the first. A Channel rather
     * than the SharedFlow LockViewModel uses, because sealing a large vault takes several seconds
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

    /** Lazy so a JVM test that never re-authenticates never touches BiometricManager. */
    val biometricAvailability: BiometricResult by lazy { biometricHelper.availability() }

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
            reauthError = null,
        )
    }

    /** Abandons the export, e.g. the user dismissed the re-auth dialog or the file picker. */
    fun cancelExport() {
        discardSealed()
        _state.value = _state.value.copy(
            exportStage = ExportStage.Idle,
            reauthError = null,
        )
    }

    /**
     * Re-authentication by PIN.
     *
     * [pin] and [passphrase] are parameters and nothing else, exactly as in LockViewModel -- neither
     * is ever assigned to a field, so they cannot outlive this call.
     */
    fun submitReauthPin(pin: String, passphrase: String) {
        if (_state.value.exportStage != ExportStage.AwaitingReauth) return
        viewModelScope.launch {
            if (pinManager.verifyPin(pin)) {
                sealExport(passphrase)
            } else {
                // Deliberately counts toward the same persisted lockout as the lock screen: this
                // is a real PIN attempt, and letting it be unlimited here would hand an attacker a
                // second, unthrottled oracle for the same secret.
                _state.value = _state.value.copy(reauthError = WRONG_PIN_MESSAGE)
            }
        }
    }

    /** Re-authentication by Class 3 biometric, unwrapping the same passphrase the PIN would. */
    fun reauthWithBiometric(activity: FragmentActivity, passphrase: String) {
        if (_state.value.exportStage != ExportStage.AwaitingReauth) return
        viewModelScope.launch {
            val cipher = pinManager.biometricUnlockCipher()
            when (val result = biometricHelper.authenticate(activity, cipher)) {
                is BiometricResult.Success -> {
                    // The cipher is the proof, not the callback. A Success whose cipher will not
                    // unwrap the passphrase is not an authentication.
                    val ok = result.cipher?.let(pinManager::completeBiometricUnlock) == true
                    if (ok) {
                        sealExport(passphrase)
                    } else {
                        _state.value = _state.value.copy(reauthError = BIOMETRIC_FAILED_MESSAGE)
                    }
                }

                BiometricResult.NotEnrolled ->
                    _state.value = _state.value.copy(reauthError = NO_BIOMETRIC_MESSAGE)

                BiometricResult.NotAvailable ->
                    _state.value = _state.value.copy(reauthError = null)

                // Blank means the user dismissed the prompt on purpose; they are looking at the
                // PIN pad now and have nothing to learn from an error about it.
                is BiometricResult.Error ->
                    _state.value = _state.value.copy(reauthError = result.msg.ifBlank { null })
            }
        }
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
        _state.value = _state.value.copy(exportStage = ExportStage.Working, reauthError = null)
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
        is ExportResult.Exported -> BackupMessage(
            "Exported $count ${entries(count)}. Keep this file somewhere safe.",
            isError = false,
        )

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

    private fun entries(count: Int) = if (count == 1) "credential" else "credentials"

    /**
     * Dated, so successive exports do not silently overwrite one another in the picker.
     *
     * java.time is available unconditionally at minSdk 29, so no desugaring is involved.
     */
    private fun suggestedFileName(): String =
        "vaultkeeper-${java.time.LocalDate.now()}$FILE_EXTENSION"

    companion object {
        /** Not .json or .txt: nothing should offer to preview or index a file full of passwords. */
        const val FILE_EXTENSION: String = ".vkx"

        /** Opaque, so no app claims the file and no indexer tries to read it. */
        const val MIME_TYPE: String = "application/octet-stream"

        const val TOO_SHORT_MESSAGE: String =
            "Use at least ${ExportVaultUseCase.MIN_PASSPHRASE_LENGTH} characters."
        const val INTERRUPTED_MESSAGE: String =
            "The export was interrupted, so nothing was written to that file. Export again."
        const val WRONG_PIN_MESSAGE: String = "Incorrect PIN."
        const val NO_BIOMETRIC_MESSAGE: String = "No biometric enrolled — use your PIN."
        const val BIOMETRIC_FAILED_MESSAGE: String =
            "Biometric unlock unavailable — use your PIN."
    }
}
