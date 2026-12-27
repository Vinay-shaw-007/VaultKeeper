package com.vaultkeeper.app.presentation.backup

import com.vaultkeeper.app.domain.export.ImportOutcome
import com.vaultkeeper.app.domain.backup.FakeBackupLog
import com.vaultkeeper.app.domain.export.InMemoryDocumentStore
import com.vaultkeeper.app.domain.export.VaultExportCodec
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import com.vaultkeeper.app.domain.repository.FakeGroupRepository
import com.vaultkeeper.app.domain.usecase.ExportVaultUseCase
import com.vaultkeeper.app.domain.usecase.ImportVaultUseCase
import com.vaultkeeper.app.presentation.lock.GateState
import com.vaultkeeper.app.security.FakeBiometricHelper
import com.vaultkeeper.app.security.FakeKeyProvider
import com.vaultkeeper.app.security.InMemoryVaultKeyStore
import com.vaultkeeper.app.security.KeystoreManager
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.security.VaultPassphraseProvider
import com.vaultkeeper.app.security.VaultSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The export flow's control logic, on the JVM.
 *
 * LEARN: The codec is faked here on purpose, and the crypto is not what these tests are about --
 * [com.vaultkeeper.app.security.export.AesGcmVaultExportCodecTest] covers that against the real
 * implementation. What is asserted here is the part a crypto test cannot see: that the
 * re-authentication gate cannot be skipped, that a cancelled picker re-arms it, and that a failed
 * import leaves the vault untouched. Running the real 600,000-round KDF twice per case would add
 * minutes to `gradlew test` and prove nothing these tests are asking about.
 *
 * PinManager, by contrast, is real -- including its PBKDF2 and its persisted attempt counter -- so
 * "a wrong PIN does not open the gate" is a genuine decryption failure here, not a stubbed boolean.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VaultBackupViewModelTest {

    /** Records what it was asked to seal and returns whatever the test scripted. */
    private class FakeCodec : VaultExportCodec {
        var encrypted: List<Credential>? = null
        var encryptedGroups: List<String>? = null
        var outcome: ImportOutcome = ImportOutcome.WrongPassphrase
        var seenPassphrase: String? = null

        override fun encrypt(
            credentials: List<Credential>,
            groups: List<String>,
            passphrase: CharArray,
        ): ByteArray {
            encryptedGroups = groups
            encrypted = credentials
            seenPassphrase = String(passphrase)
            // A fresh array per call, not the shared constant. ExportVaultUseCase zeroes the buffer
            // once it has been written -- correctly, since it held every password -- and returning
            // SEALED itself would let it wipe this class's own expectation out from under the test.
            return SEALED.copyOf()
        }

        override fun decrypt(fileBytes: ByteArray, passphrase: CharArray): ImportOutcome {
            seenPassphrase = String(passphrase)
            return outcome
        }

        companion object {
            val SEALED: ByteArray = "sealed".toByteArray()
        }
    }

    private val dispatcher = StandardTestDispatcher()
    private val store = InMemoryVaultKeyStore()
    private val session = VaultSession()
    private val pinManager = PinManager(
        VaultPassphraseProvider(
            store = store,
            fileEraser = { },
            keystoreManager = KeystoreManager(FakeKeyProvider()),
            keyProvider = FakeKeyProvider(),
            dispatcher = dispatcher,
        ),
        store,
        session,
        elapsedMillis = { dispatcher.scheduler.currentTime },
    )

    private val repository = FakeCredentialRepository()
    private val groups = FakeGroupRepository()
    private val codec = FakeCodec()
    private val documents = InMemoryDocumentStore()
    private val backupLog = FakeBackupLog()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository.stored.value = listOf(
            credential(1, "GitHub", "alice"),
            credential(2, "Bank", "bob"),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        biometrics: FakeBiometricHelper = FakeBiometricHelper(),
    ) = VaultBackupViewModel(
        exportVault = ExportVaultUseCase(repository, groups, codec, documents, backupLog, dispatcher),
        importVault = ImportVaultUseCase(repository, groups, codec, documents, backupLog, dispatcher),
        backupLog = backupLog,
        repository = repository,
        pinManager = pinManager,
        biometricHelper = biometrics,
    )

    // --- Passphrase validation -----------------------------------------------------------------

    @Test
    fun `a short passphrase is refused before anyone is asked for a fingerprint`() =
        runTest(dispatcher) {
            val viewModel = viewModel()

            viewModel.beginExport("short", "short")
            runCurrent()

            // No prompt: being asked to authenticate and only then told the passphrase was too
            // short would waste the interaction.
            assertEquals(ExportStage.Idle, viewModel.state.value.exportStage)
            assertTrue(viewModel.state.value.message!!.isError)
            assertTrue(viewModel.state.value.message!!.text.contains("12"))
        }

    @Test
    fun `a mismatched confirmation is refused`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.beginExport(STRONG_PASSPHRASE, "${STRONG_PASSPHRASE}x")
        runCurrent()

        assertEquals(ExportStage.Idle, viewModel.state.value.exportStage)
        assertTrue(viewModel.state.value.message!!.text.contains("do not match"))
    }

    @Test
    fun `a valid passphrase opens the re-authentication gate`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)
        runCurrent()

        assertEquals(ExportStage.AwaitingReauth, viewModel.state.value.exportStage)
        assertNull(viewModel.state.value.message)
    }

    // --- The re-authentication gate ------------------------------------------------------------

    @Test
    fun `the gate cannot be skipped by calling exportTo directly`() = runTest(dispatcher) {
        // LEARN: The load-bearing test of this screen. The gate is worth nothing if the write can
        // be reached without passing through it, so exportTo has nothing to write until
        // re-authentication has produced a sealed vault.
        pinManager.setPin(PIN)
        val viewModel = viewModel()

        viewModel.exportTo(URI)
        runCurrent()

        assertTrue("A file was written without re-authentication", documents.files.isEmpty())
        assertEquals(ExportStage.Idle, viewModel.state.value.exportStage)
    }

    @Test
    fun `a wrong PIN does not open the gate`() = runTest(dispatcher) {
        pinManager.setPin(PIN)
        val viewModel = viewModel()
        viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)
        runCurrent()

        viewModel.submitReauthPin(WRONG_PIN, STRONG_PASSPHRASE)
        runCurrent()

        // Still waiting, and the failure is reported in the dialog rather than as a banner.
        assertEquals(ExportStage.AwaitingReauth, viewModel.state.value.exportStage)
        assertEquals(GateState.WrongPin(attemptsLeft = 4), viewModel.gate.ui.value.state)
        // The same persisted counter the lock screen uses.
        assertEquals(1, pinManager.failedAttempts)
    }

    @Test
    fun `wrong PINs before an export are limited like any others`() = runTest(dispatcher) {
        pinManager.setPin(PIN)
        val viewModel = viewModel()
        viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)

        repeat(5) {
            viewModel.submitReauthPin(WRONG_PIN, STRONG_PASSPHRASE)
            runCurrent()
        }

        // This prompt used to count wrong PINs and never act on the count, so an unlocked phone was
        // enough to find out the PIN, and then to take every password away in a file.
        assertEquals(GateState.LockedOut(remainingSeconds = 30), viewModel.gate.ui.value.state)
        viewModel.submitReauthPin(PIN, STRONG_PASSPHRASE)
        runCurrent()
        assertEquals(ExportStage.AwaitingReauth, viewModel.state.value.exportStage)
        assertNull(codec.encrypted)

        // Pressing Cancel and starting again is not a way round it.
        viewModel.cancelExport()
        viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)
        assertTrue(viewModel.gate.ui.value.state is GateState.LockedOut)
    }

    @Test
    fun `cancelling while the PIN is being checked cancels`() = runTest(dispatcher) {
        pinManager.setPin(PIN)
        val viewModel = viewModel()
        viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)

        viewModel.submitReauthPin(PIN, STRONG_PASSPHRASE)
        viewModel.cancelExport()
        runCurrent()

        assertEquals(ExportStage.Idle, viewModel.state.value.exportStage)
        assertNull(codec.encrypted)
    }

    @Test
    fun `the correct PIN opens the gate and asks for a destination`() = runTest(dispatcher) {
        pinManager.setPin(PIN)
        val viewModel = viewModel()
        val requested = mutableListOf<String>()
        val collector = launch { viewModel.createDocumentRequest.collect { requested += it } }
        runCurrent()

        viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)
        runCurrent()
        viewModel.submitReauthPin(PIN, STRONG_PASSPHRASE)
        runCurrent()

        assertEquals(ExportStage.ChoosingDestination, viewModel.state.value.exportStage)
        assertEquals(1, requested.size)
        assertTrue(requested.single(), requested.single().endsWith(VaultBackupViewModel.FILE_EXTENSION))
        collector.cancel()
    }

    // The biometric branch of the gate is deliberately not exercised here, for the same reason
    // UnlockGateTest leaves its own alone: BiometricPrompt requires a FragmentActivity, which
    // cannot be constructed on a JVM -- its static initialiser reaches into the Android framework,
    // and Kotlin's non-null parameter check rejects a stand-in null at the call boundary. The rule
    // that matters there ("the cipher is the proof, not the callback") is the same line of code the
    // lock screen runs, and it is verified on-device rather than pretended at here.

    @Test
    fun `cancelling re-arms the gate for the next attempt`() = runTest(dispatcher) {
        pinManager.setPin(PIN)
        val viewModel = viewModel()
        viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)
        runCurrent()
        viewModel.submitReauthPin(PIN, STRONG_PASSPHRASE)
        runCurrent()
        assertEquals(ExportStage.ChoosingDestination, viewModel.state.value.exportStage)

        // The user backed out of the system file picker.
        viewModel.cancelExport()
        runCurrent()

        assertEquals(ExportStage.Idle, viewModel.state.value.exportStage)
        // And the authentication does not carry over: writing now is refused again.
        viewModel.exportTo(URI)
        runCurrent()
        assertTrue(documents.files.isEmpty())
    }

    // --- Writing the file ----------------------------------------------------------------------

    @Test
    fun `a re-authenticated export writes the file and reports the count`() = runTest(dispatcher) {
        pinManager.setPin(PIN)
        val viewModel = viewModel()
        viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)
        runCurrent()
        viewModel.submitReauthPin(PIN, STRONG_PASSPHRASE)
        runCurrent()

        viewModel.exportTo(URI)
        runCurrent()

        assertEquals(FakeCodec.SEALED.toList(), documents.files.getValue(URI).toList())
        assertEquals(2, codec.encrypted!!.size)
        // The passphrase that reached the codec is the one the user typed, not the app PIN.
        assertEquals(STRONG_PASSPHRASE, codec.seenPassphrase)
        assertEquals(ExportStage.Idle, viewModel.state.value.exportStage)
        assertFalse(viewModel.state.value.message!!.isError)
        assertTrue(viewModel.state.value.message!!.text.contains("2 credentials"))
    }

    @Test
    fun `one unreadable password is left out by name and the rest are exported`() = runTest(dispatcher) {
        repository.unreadable += 2
        pinManager.setPin(PIN)
        val viewModel = viewModel()
        viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)
        viewModel.submitReauthPin(PIN, STRONG_PASSPHRASE)
        runCurrent()
        viewModel.exportTo(URI)
        runCurrent()

        assertEquals(listOf("GitHub"), codec.encrypted!!.map { it.siteName })
        // Written, and still shown as a problem: nobody should put this file away believing that
        // it is all of their passwords.
        val message = viewModel.state.value.message!!
        assertTrue(message.isError)
        assertEquals(
            "Exported 1 credential, but this backup is not complete. 1 was left out because its " +
                "password could not be read: Bank (bob).",
            message.text,
        )
    }

    @Test
    fun `a vault with nothing readable in it does not produce a file`() = runTest(dispatcher) {
        repository.unreadable += listOf(1, 2)
        pinManager.setPin(PIN)
        val viewModel = viewModel()
        viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)
        viewModel.submitReauthPin(PIN, STRONG_PASSPHRASE)
        runCurrent()

        assertEquals(ExportStage.Idle, viewModel.state.value.exportStage)
        assertTrue(viewModel.state.value.message!!.isError)
        assertNull(codec.encrypted)
    }

    @Test
    fun `an empty vault exports nothing`() = runTest(dispatcher) {
        repository.stored.value = emptyList()
        pinManager.setPin(PIN)
        val viewModel = viewModel()
        viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)
        runCurrent()
        val requested = mutableListOf<String>()
        val collector = launch { viewModel.createDocumentRequest.collect { requested += it } }
        viewModel.submitReauthPin(PIN, STRONG_PASSPHRASE)
        runCurrent()

        // An empty file would still look like a valid backup, which is worse than no file at all --
        // so the picker, which creates the file, never opens.
        assertTrue(requested.isEmpty())
        assertEquals(ExportStage.Idle, viewModel.state.value.exportStage)
        assertTrue(viewModel.state.value.message!!.isError)
        collector.cancel()
    }

    @Test
    fun `a vault that locks while the picker is open still exports`() = runTest(dispatcher) {
        pinManager.setPin(PIN)
        val viewModel = viewModel()
        viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)
        runCurrent()
        viewModel.submitReauthPin(PIN, STRONG_PASSPHRASE)
        runCurrent()

        // The user is still choosing a folder a minute later. Nothing readable is left to export
        // from, and the screen that held the typed passphrase is gone.
        session.lock()
        repository.stored.value = emptyList()
        viewModel.exportTo(URI)
        runCurrent()

        assertEquals(FakeCodec.SEALED.toList(), documents.files.getValue(URI).toList())
        assertTrue(viewModel.state.value.message!!.text.contains("2 credentials"))
    }

    @Test
    fun `the picker is still asked for when the screen comes back after sealing`() =
        runTest(dispatcher) {
            pinManager.setPin(PIN)
            val viewModel = viewModel()
            viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)
            runCurrent()
            // Nobody is collecting: the user went to another app while the vault was being sealed.
            viewModel.submitReauthPin(PIN, STRONG_PASSPHRASE)
            runCurrent()

            val requested = mutableListOf<String>()
            val collector = launch { viewModel.createDocumentRequest.collect { requested += it } }
            runCurrent()

            assertEquals(1, requested.size)
            collector.cancel()
        }

    @Test
    fun `a destination that arrives with nothing sealed says the file is not a backup`() =
        runTest(dispatcher) {
            // What a killed app looks like: the picker's answer reaches a brand new ViewModel.
            val viewModel = viewModel()

            viewModel.exportTo(URI)
            runCurrent()

            assertEquals(
                BackupMessage(VaultBackupViewModel.INTERRUPTED_MESSAGE, isError = true),
                viewModel.state.value.message,
            )
        }

    @Test
    fun `a failed write is reported rather than crashing`() = runTest(dispatcher) {
        documents.failWith = IllegalStateException("Permission denied")
        pinManager.setPin(PIN)
        val viewModel = viewModel()
        viewModel.beginExport(STRONG_PASSPHRASE, STRONG_PASSPHRASE)
        runCurrent()
        viewModel.submitReauthPin(PIN, STRONG_PASSPHRASE)
        runCurrent()

        viewModel.exportTo(URI)
        runCurrent()

        assertEquals(ExportStage.Idle, viewModel.state.value.exportStage)
        assertEquals("Permission denied", viewModel.state.value.message!!.text)
    }

    // --- Import --------------------------------------------------------------------------------

    @Test
    fun `a successful import adds rows and clears the chosen file`() = runTest(dispatcher) {
        documents.files[URI] = "anything".toByteArray()
        codec.outcome = ImportOutcome.Success(
            listOf(credential(0, "Imported", "carol"), credential(0, "Also", "dave")),
            emptyList(),
        )
        val viewModel = viewModel()
        viewModel.onImportFileSelected(URI)

        viewModel.import(URI, "the file passphrase")
        runCurrent()

        assertEquals(4, repository.stored.value.size)
        assertTrue(repository.stored.value.any { it.siteName == "Imported" })
        assertFalse(viewModel.state.value.message!!.isError)
        assertNull(viewModel.state.value.selectedImportUri)
    }

    @Test
    fun `a wrong passphrase leaves the vault untouched and keeps the file selected`() =
        runTest(dispatcher) {
            documents.files[URI] = "anything".toByteArray()
            codec.outcome = ImportOutcome.WrongPassphrase
            val viewModel = viewModel()
            viewModel.onImportFileSelected(URI)

            viewModel.import(URI, "not the passphrase")
            runCurrent()

            assertEquals(2, repository.stored.value.size)
            assertTrue(viewModel.state.value.message!!.isError)
            // Kept, so retyping the passphrase does not mean hunting through the picker again.
            assertEquals(URI, viewModel.state.value.selectedImportUri)
        }

    @Test
    fun `an unreadable file is reported with its reason`() = runTest(dispatcher) {
        documents.files[URI] = "anything".toByteArray()
        codec.outcome = ImportOutcome.NotAnExport("The file is not a VaultKeeper export.")
        val viewModel = viewModel()
        viewModel.onImportFileSelected(URI)

        viewModel.import(URI, "whatever")
        runCurrent()

        assertEquals(2, repository.stored.value.size)
        assertEquals(
            "The file is not a VaultKeeper export.",
            viewModel.state.value.message!!.text,
        )
    }

    @Test
    fun `import does not require re-authentication`() = runTest(dispatcher) {
        // The asymmetry with export is deliberate and worth pinning: import reveals nothing and
        // removes nothing, so gating it would be ceremony rather than protection.
        documents.files[URI] = "anything".toByteArray()
        codec.outcome = ImportOutcome.Success(listOf(credential(0, "Imported", "carol")), emptyList())
        val viewModel = viewModel()
        viewModel.onImportFileSelected(URI)

        viewModel.import(URI, "the file passphrase")
        runCurrent()

        assertEquals(3, repository.stored.value.size)
        assertNotNull(viewModel.state.value.message)
    }

    private fun credential(id: Long, siteName: String, username: String) = Credential(
        id = id,
        siteName = siteName,
        siteUrl = "https://$siteName.example",
        username = username,
        password = "secret-$username",
        createdAtEpochMillis = 1_000L,
        updatedAtEpochMillis = 2_000L,
    )

    private companion object {
        const val PIN = "246813"
        const val WRONG_PIN = "135791"
        const val STRONG_PASSPHRASE = "a genuinely long export passphrase"
        const val URI = "content://test/export.vkx"
    }
}
