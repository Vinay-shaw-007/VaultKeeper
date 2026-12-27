package com.vaultkeeper.app.di

import android.content.Context
import android.os.SystemClock
import com.vaultkeeper.app.autofill.AutofillSettings
import com.vaultkeeper.app.autofill.ChromeAutofill
import com.vaultkeeper.app.autofill.InstalledAppSigners
import com.vaultkeeper.app.autofill.InstalledChromeAutofill
import com.vaultkeeper.app.autofill.PendingLogins
import com.vaultkeeper.app.autofill.SharedPreferencesAutofillSettings
import com.vaultkeeper.app.autofill.SignatureBrowserVerifier
import com.vaultkeeper.app.data.local.VaultDatabase
import com.vaultkeeper.app.domain.autofill.AppSigners
import com.vaultkeeper.app.domain.autofill.BrowserVerifier
import com.vaultkeeper.app.domain.backup.BackupLog
import com.vaultkeeper.app.domain.export.DocumentStore
import com.vaultkeeper.app.domain.export.VaultExportCodec
import com.vaultkeeper.app.domain.password.PasswordStrength
import com.vaultkeeper.app.security.AndroidBiometricHelper
import com.vaultkeeper.app.security.AndroidClipboardAccess
import com.vaultkeeper.app.security.AndroidKeystoreKeyProvider
import com.vaultkeeper.app.security.AutoLock
import com.vaultkeeper.app.security.BiometricHelper
import com.vaultkeeper.app.security.GeneratorSettings
import com.vaultkeeper.app.security.JobSchedulerWipeBackstop
import com.vaultkeeper.app.security.KeyProvider
import com.vaultkeeper.app.security.KeystoreManager
import com.vaultkeeper.app.security.LockSettings
import com.vaultkeeper.app.security.PasswordGenerator
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.security.VaultKeyStore
import com.vaultkeeper.app.security.RootDetectionManager
import com.vaultkeeper.app.security.SecureClipboard
import com.vaultkeeper.app.security.SharedPreferencesBackupLog
import com.vaultkeeper.app.security.SharedPreferencesGeneratorSettings
import com.vaultkeeper.app.security.SharedPreferencesLockSettings
import com.vaultkeeper.app.security.SharedPreferencesVaultKeyStore
import com.vaultkeeper.app.security.VaultPassphraseProvider
import com.vaultkeeper.app.security.VaultSession
import com.vaultkeeper.app.security.ZxcvbnPasswordStrength
import com.vaultkeeper.app.security.export.AesGcmVaultExportCodec
import com.vaultkeeper.app.security.export.ContentResolverDocumentStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

// LEARN: The security primitives are bound here rather than in DatabaseModule so the database is
// merely one consumer of them -- the unlock flow injects the same KeystoreManager without dragging
// Room along. KeyProvider, PinStore and BiometricHelper are all provided as interfaces, which is
// what lets a test swap in an in-memory key, an in-memory store, or a scripted biometric outcome
// without touching production code.
@Module
@InstallIn(SingletonComponent::class)
object SecurityModule {

    @Provides
    @Singleton
    fun provideKeyProvider(): KeyProvider = AndroidKeystoreKeyProvider()

    @Provides
    @Singleton
    fun provideKeystoreManager(keyProvider: KeyProvider): KeystoreManager =
        KeystoreManager(keyProvider)

    @Provides
    @Singleton
    fun provideVaultSession(): VaultSession = VaultSession()

    // Main.immediate, not Main: AutoLock is confined to the main thread, and a lock that is due
    // should happen now rather than after whatever is already queued there.
    @Provides
    @Singleton
    fun provideAutoLock(session: VaultSession, settings: LockSettings): AutoLock = AutoLock(
        session = session,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        elapsedMillis = SystemClock::elapsedRealtime,
        timeoutMillis = { settings.timeout.millis },
    )

    @Provides
    @Singleton
    fun provideLockSettings(@ApplicationContext context: Context): LockSettings =
        SharedPreferencesLockSettings(context)

    @Provides
    @Singleton
    fun provideVaultPassphraseProvider(
        @ApplicationContext context: Context,
        store: VaultKeyStore,
        keystoreManager: KeystoreManager,
        keyProvider: KeyProvider,
    ): VaultPassphraseProvider =
        VaultPassphraseProvider(
            store = store,
            fileEraser = { context.deleteDatabase(VaultDatabase.FILE_NAME) },
            keystoreManager = keystoreManager,
            keyProvider = keyProvider,
            dispatcher = Dispatchers.Default,
        )

    @Provides
    @Singleton
    fun provideVaultKeyStore(@ApplicationContext context: Context): VaultKeyStore =
        SharedPreferencesVaultKeyStore(context)

    // The dispatcher is passed in rather than referenced inside PinManager so the PBKDF2 work can
    // be moved onto a test scheduler, which is what makes the lockout tests deterministic
    // under virtual time instead of racing a real background thread.
    @Provides
    @Singleton
    fun providePinManager(
        passphraseProvider: VaultPassphraseProvider,
        store: VaultKeyStore,
        session: VaultSession,
    ): PinManager = PinManager(passphraseProvider, store, session, SystemClock::elapsedRealtime)

    @Provides
    @Singleton
    fun provideBiometricHelper(@ApplicationContext context: Context): BiometricHelper =
        AndroidBiometricHelper(context)

    @Provides
    @Singleton
    fun providePasswordGenerator(): PasswordGenerator = PasswordGenerator()

    @Provides
    @Singleton
    fun provideGeneratorSettings(@ApplicationContext context: Context): GeneratorSettings =
        SharedPreferencesGeneratorSettings(context)

    // Not a singleton. Its word lists take a few megabytes, and one screen uses them.
    @Provides
    fun providePasswordStrength(): PasswordStrength = ZxcvbnPasswordStrength()

    // This has to be the only one: the list learns about a backup through its flow.
    @Provides
    @Singleton
    fun provideBackupLog(@ApplicationContext context: Context): BackupLog =
        SharedPreferencesBackupLog(context)

    @Provides
    @Singleton
    fun provideSecureClipboard(@ApplicationContext context: Context): SecureClipboard =
        SecureClipboard(
            clipboard = AndroidClipboardAccess(context),
            backstop = JobSchedulerWipeBackstop(context),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        )

    @Provides
    @Singleton
    fun provideBrowserVerifier(@ApplicationContext context: Context): BrowserVerifier =
        SignatureBrowserVerifier(context)

    @Provides
    @Singleton
    fun provideAppSigners(@ApplicationContext context: Context): AppSigners =
        InstalledAppSigners(context)

    @Provides
    @Singleton
    fun provideAutofillSettings(@ApplicationContext context: Context): AutofillSettings =
        SharedPreferencesAutofillSettings(context)

    @Provides
    @Singleton
    fun provideChromeAutofill(@ApplicationContext context: Context): ChromeAutofill =
        InstalledChromeAutofill(context, Dispatchers.IO)

    @Provides
    @Singleton
    fun providePendingLogins(): PendingLogins =
        PendingLogins(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    @Provides
    @Singleton
    fun provideRootDetectionManager(): RootDetectionManager = RootDetectionManager()

    // The codec is bound as its domain-declared interface, so the use-cases that consume it never
    // see the concrete AES/PBKDF2 class -- the same inversion CredentialRepository uses. Singleton
    // because it holds one configured Json instance and no per-call state.
    @Provides
    @Singleton
    fun provideVaultExportCodec(): VaultExportCodec = AesGcmVaultExportCodec()

    @Provides
    @Singleton
    fun provideDocumentStore(@ApplicationContext context: Context): DocumentStore =
        ContentResolverDocumentStore(context)
}
