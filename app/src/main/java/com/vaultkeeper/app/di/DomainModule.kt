package com.vaultkeeper.app.di

import com.vaultkeeper.app.domain.export.DocumentStore
import com.vaultkeeper.app.domain.export.VaultExportCodec
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.usecase.AddCredentialUseCase
import com.vaultkeeper.app.domain.usecase.DeleteCredentialUseCase
import com.vaultkeeper.app.domain.usecase.ExportVaultUseCase
import com.vaultkeeper.app.domain.usecase.FindDuplicateCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialGroupsUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.ImportVaultUseCase
import com.vaultkeeper.app.domain.usecase.SearchCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.UpdateCredentialUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers

// LEARN: Use-cases get their own module, separate from DataModule, so the domain layer stays free
// of @Inject annotations — the classes remain plain constructors a JVM test can instantiate with a
// fake repository and no Hilt runtime at all.
// They are unscoped deliberately: a use-case holds no state, so a fresh instance per injection
// costs less than the synchronisation @Singleton would add.
@Module
@InstallIn(SingletonComponent::class)
object DomainModule {

    @Provides
    fun provideGetCredentialsUseCase(repository: CredentialRepository): GetCredentialsUseCase =
        GetCredentialsUseCase(repository)

    @Provides
    fun provideGetCredentialGroupsUseCase(
        repository: CredentialRepository,
    ): GetCredentialGroupsUseCase = GetCredentialGroupsUseCase(repository)

    @Provides
    fun provideAddCredentialUseCase(repository: CredentialRepository): AddCredentialUseCase =
        AddCredentialUseCase(repository)

    @Provides
    fun provideUpdateCredentialUseCase(repository: CredentialRepository): UpdateCredentialUseCase =
        UpdateCredentialUseCase(repository)

    @Provides
    fun provideFindDuplicateCredentialsUseCase(
        repository: CredentialRepository,
    ): FindDuplicateCredentialsUseCase = FindDuplicateCredentialsUseCase(repository)

    @Provides
    fun provideDeleteCredentialUseCase(repository: CredentialRepository): DeleteCredentialUseCase =
        DeleteCredentialUseCase(repository)

    @Provides
    fun provideSearchCredentialsUseCase(repository: CredentialRepository): SearchCredentialsUseCase =
        SearchCredentialsUseCase(repository)

    // These two take a dispatcher where the other five do not, because they are the only use-cases
    // that do heavy work: 600,000 rounds of PBKDF2 plus file I/O, neither of which may run on the
    // main thread. Passing it in rather than referencing Dispatchers.Default inside is what lets
    // VaultBackupViewModelTest drive the whole flow on one test scheduler.
    @Provides
    fun provideExportVaultUseCase(
        repository: CredentialRepository,
        codec: VaultExportCodec,
        documentStore: DocumentStore,
    ): ExportVaultUseCase =
        ExportVaultUseCase(repository, codec, documentStore, Dispatchers.Default)

    @Provides
    fun provideImportVaultUseCase(
        repository: CredentialRepository,
        codec: VaultExportCodec,
        documentStore: DocumentStore,
    ): ImportVaultUseCase =
        ImportVaultUseCase(repository, codec, documentStore, Dispatchers.Default)
}
