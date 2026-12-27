package com.vaultkeeper.app.di

import com.vaultkeeper.app.data.local.VaultConnection
import com.vaultkeeper.app.data.repository.AutofillLinkRepositoryImpl
import com.vaultkeeper.app.data.repository.CredentialRepositoryImpl
import com.vaultkeeper.app.data.repository.GroupRepositoryImpl
import com.vaultkeeper.app.domain.repository.AutofillLinkRepository
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.repository.GroupRepository
import com.vaultkeeper.app.security.KeystoreManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

// LEARN: What is left here after Phase 2 is only the repository binding -- the Room and SQLCipher
// wiring moved to DatabaseModule, and the Keystore wiring to SecurityModule. The split is what
// keeps this module honest about the dependency direction: it returns the domain-owned
// CredentialRepository interface, so no consumer can reach a Room type through it, and the fact
// that storage is encrypted is invisible from this side of the seam.
@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    // IO rather than Default: a Keystore call is a thread parked waiting for another process, not
    // one doing arithmetic, and Default has only as many threads as the phone has cores.
    @Provides
    @Singleton
    fun provideCredentialRepository(
        vault: VaultConnection,
        keystore: KeystoreManager,
    ): CredentialRepository = CredentialRepositoryImpl(vault, keystore, Dispatchers.IO)

    // No KeystoreManager: managing groups never needs the vault key. See GroupRepositoryImpl.
    @Provides
    @Singleton
    fun provideGroupRepository(vault: VaultConnection): GroupRepository =
        GroupRepositoryImpl(vault)

    @Provides
    @Singleton
    fun provideAutofillLinkRepository(vault: VaultConnection): AutofillLinkRepository =
        AutofillLinkRepositoryImpl(vault)
}
