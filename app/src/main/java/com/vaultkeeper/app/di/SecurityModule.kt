package com.vaultkeeper.app.di

import android.content.Context
import com.vaultkeeper.app.security.AndroidKeystoreKeyProvider
import com.vaultkeeper.app.security.KeyProvider
import com.vaultkeeper.app.security.KeystoreManager
import com.vaultkeeper.app.security.RootDetectionManager
import com.vaultkeeper.app.security.VaultPassphraseProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

// LEARN: The security primitives are bound here rather than in DatabaseModule so the database is
// merely one consumer of them -- Phase 3 will inject the same KeystoreManager into the unlock flow
// without dragging Room along. KeyProvider is provided as the interface, which is what lets an
// instrumented test swap in a different alias, or a future test swap in an in-memory key, without
// touching production code.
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
    fun provideVaultPassphraseProvider(
        @ApplicationContext context: Context,
        keystoreManager: KeystoreManager,
    ): VaultPassphraseProvider = VaultPassphraseProvider(context, keystoreManager)

    @Provides
    @Singleton
    fun provideRootDetectionManager(): RootDetectionManager = RootDetectionManager()
}
