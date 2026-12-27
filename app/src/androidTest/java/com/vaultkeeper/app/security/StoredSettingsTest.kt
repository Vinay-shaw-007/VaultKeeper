package com.vaultkeeper.app.security

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vaultkeeper.app.domain.backup.BackupState
import com.vaultkeeper.app.domain.password.CharacterKind
import com.vaultkeeper.app.domain.password.PasswordRecipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.InvalidAlgorithmParameterException
import java.security.PublicKey

/**
 * What the JVM suites replace with fakes: the preference files, and a PIN change through the real
 * Keystore.
 *
 * Every file is a copy under another name, so running this on a phone with a vault in the debug app
 * leaves that vault alone.
 */
@RunWith(AndroidJUnit4::class)
class StoredSettingsTest {

    private val names = mutableSetOf<String>()
    private val target: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private val context = object : ContextWrapper(target) {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            super.getSharedPreferences("test_$name".also(names::add), mode)
    }

    @Before
    @After
    fun deleteFiles() {
        listOf("test_vault_keys", "test_lock_settings", "test_generator_settings", "test_backup_log")
            .forEach(target::deleteSharedPreferences)
    }

    @Test
    fun theLockTimeoutIsKeptAndStartsAtOneMinute() {
        assertEquals(LockTimeout.ONE_MINUTE, SharedPreferencesLockSettings(context).timeout)

        SharedPreferencesLockSettings(context).timeout = LockTimeout.FIFTEEN_MINUTES

        assertEquals(LockTimeout.FIFTEEN_MINUTES, SharedPreferencesLockSettings(context).timeout)
        assertEquals(setOf("test_lock_settings"), names)
    }

    @Test
    fun aTimeoutThisBuildDoesNotKnowIsTheDefault() {
        context.getSharedPreferences("lock_settings", Context.MODE_PRIVATE)
            .edit().putString("timeout", "NEVER").commit()

        assertEquals(LockTimeout.ONE_MINUTE, SharedPreferencesLockSettings(context).timeout)
    }

    @Test
    fun theGeneratorsSettingsAreKeptAndNonsenseIsTheUsualRecipe() {
        val recipe = PasswordRecipe(length = 24, kinds = setOf(CharacterKind.DIGITS), avoidLookAlikes = true)
        assertEquals(PasswordRecipe(), SharedPreferencesGeneratorSettings(context).recipe)

        SharedPreferencesGeneratorSettings(context).recipe = recipe
        assertEquals(recipe, SharedPreferencesGeneratorSettings(context).recipe)

        context.getSharedPreferences("generator_settings", Context.MODE_PRIVATE)
            .edit().putStringSet("kinds", setOf("EMOJI")).commit()
        assertEquals(PasswordRecipe(), SharedPreferencesGeneratorSettings(context).recipe)
    }

    @Test
    fun whatIsKnownAboutBackupsIsKept() {
        assertEquals(BackupState(), SharedPreferencesBackupLog(context).state.value)
        val state = BackupState(lastBackupAt = 5, snoozedUntil = 9, remindersOn = false)

        val log = SharedPreferencesBackupLog(context)
        log.update { state }

        assertEquals(state, log.state.value)
        assertEquals(state, SharedPreferencesBackupLog(context).state.value)
    }

    @Test
    fun aFailedWritePutsBackTheEarlierPair() {
        SharedPreferencesVaultKeyStore(context).writePinWrapping("old record", "old salt")

        val onAFullPhone = SharedPreferencesVaultKeyStore(
            object : ContextWrapper(context) {
                override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                    FullDiskPreferences(super.getSharedPreferences(name, mode))
            },
        )
        assertFalse(onAFullPhone.writePinWrapping("new record", "new salt"))

        val store = SharedPreferencesVaultKeyStore(context)
        assertEquals("old record", store.readPinWrappedPassphrase())
        assertEquals("old salt", store.readPinSalt())
    }

    @Test
    fun aChangedPinOpensTheVaultThroughTheRealKeystore() = runBlocking {
        val store = SharedPreferencesVaultKeyStore(context)
        // The master key only. The fingerprint key belongs to whoever's phone this is.
        val keys = object : KeyProvider by AndroidKeystoreKeyProvider() {
            override fun getOrCreateAuthBoundPublicKey(): PublicKey =
                throw InvalidAlgorithmParameterException("not in this test")
        }
        val session = VaultSession()
        val provider = VaultPassphraseProvider(
            store = store,
            fileEraser = { },
            keystoreManager = KeystoreManager(keys),
            keyProvider = keys,
            dispatcher = Dispatchers.Default,
        )
        val pinManager = PinManager(provider, store, session, elapsedMillis = { 1_000_000L })
        assertTrue(pinManager.setPin("142857"))
        val passphrase = session.copyPassphrase()

        assertTrue(pinManager.changePin("758241"))
        session.lock()

        assertTrue(pinManager.verifyPin("142857") is PinResult.Wrong)
        assertEquals(PinResult.Unlocked, pinManager.verifyPin("758241"))
        assertTrue(passphrase.contentEquals(session.copyPassphrase()))
    }

    /** What SharedPreferences does when the disk is full: change its memory, then report failure. */
    private class FullDiskPreferences(
        private val real: SharedPreferences,
    ) : SharedPreferences by real {
        override fun edit(): SharedPreferences.Editor = Editor(real.edit())

        private class Editor(
            private val real: SharedPreferences.Editor,
        ) : SharedPreferences.Editor by real {
            override fun putString(key: String?, value: String?) = apply { real.putString(key, value) }

            override fun commit(): Boolean {
                real.commit()
                return false
            }
        }
    }
}
