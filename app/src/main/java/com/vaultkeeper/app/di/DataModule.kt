package com.vaultkeeper.app.di

import com.vaultkeeper.app.data.local.CredentialDao
import com.vaultkeeper.app.data.local.GroupDao
import com.vaultkeeper.app.data.repository.CredentialRepositoryImpl
import com.vaultkeeper.app.data.repository.GroupRepositoryImpl
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.repository.GroupRepository
import com.vaultkeeper.app.security.KeystoreManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

// LEARN: What is left here after Phase 2 is only the repository binding -- the Room and SQLCipher
// wiring moved to DatabaseModule, and the Keystore wiring to SecurityModule. The split is what
// keeps this module honest about the dependency direction: it returns the domain-owned
// CredentialRepository interface, so no consumer can reach a Room type through it, and the fact
// that storage is encrypted is invisible from this side of the seam.
@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun provideCredentialRepository(
        dao: CredentialDao,
        keystore: KeystoreManager,
    ): CredentialRepository = CredentialRepositoryImpl(dao, keystore)

    // No KeystoreManager: managing groups never needs the vault key. See GroupRepositoryImpl.
    @Provides
    @Singleton
    fun provideGroupRepository(dao: GroupDao): GroupRepository = GroupRepositoryImpl(dao)
}
