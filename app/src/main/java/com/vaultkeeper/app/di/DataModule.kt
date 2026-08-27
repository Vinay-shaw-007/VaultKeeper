package com.vaultkeeper.app.di

import android.content.Context
import com.vaultkeeper.app.data.local.CredentialDao
import com.vaultkeeper.app.data.local.VaultDatabase
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.security.KeystoreManager
import com.vaultkeeper.app.security.VaultCrypto
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

// LEARN: The composition root for storage — the single place that knows Room and SQLCipher exist.
// It returns the domain-owned CredentialRepository type rather than the Impl, so Hilt hands every
// consumer the interface and no ViewModel can reach a Room-specific method by accident.
// @Singleton is load-bearing, not stylistic: two VaultDatabase instances would open two connections
// to one encrypted file and derive (and hold) the passphrase twice.
// Bodies stay TODO() for Phase 1 — Hilt providers are lazy, so nothing here runs until injected.
@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun provideVaultDatabase(
        @ApplicationContext context: Context,
        vaultCrypto: VaultCrypto,
    ): VaultDatabase = TODO("Phase 2: Room.databaseBuilder + SupportOpenHelperFactory(passphrase)")

    @Provides
    fun provideCredentialDao(database: VaultDatabase): CredentialDao =
        TODO("Phase 2: database.credentialDao()")

    @Provides
    @Singleton
    fun provideCredentialRepository(dao: CredentialDao): CredentialRepository =
        TODO("Phase 2: CredentialRepositoryImpl(dao)")

    @Provides
    @Singleton
    fun provideKeystoreManager(): KeystoreManager = TODO("Phase 2: KeystoreManager()")

    @Provides
    @Singleton
    fun provideVaultCrypto(keystoreManager: KeystoreManager): VaultCrypto =
        TODO("Phase 2: VaultCrypto(keystoreManager)")
}
