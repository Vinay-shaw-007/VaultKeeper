package com.vaultkeeper.app.di

import com.vaultkeeper.app.domain.backup.BackupLog
import com.vaultkeeper.app.domain.export.DocumentStore
import com.vaultkeeper.app.domain.export.VaultExportCodec
import com.vaultkeeper.app.domain.repository.AutofillLinkRepository
import com.vaultkeeper.app.domain.password.PasswordAudit
import com.vaultkeeper.app.domain.password.PasswordStrength
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.repository.GroupRepository
import com.vaultkeeper.app.domain.usecase.AddCredentialUseCase
import com.vaultkeeper.app.domain.usecase.CreateGroupUseCase
import com.vaultkeeper.app.domain.usecase.DeleteGroupUseCase
import com.vaultkeeper.app.domain.usecase.DeleteCredentialUseCase
import com.vaultkeeper.app.domain.usecase.ExportVaultUseCase
import com.vaultkeeper.app.domain.usecase.FindAutofillCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.FindDuplicateCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialGroupsUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.ImportPasswordCsvUseCase
import com.vaultkeeper.app.domain.usecase.ImportVaultUseCase
import com.vaultkeeper.app.domain.usecase.RenameGroupUseCase
import com.vaultkeeper.app.domain.usecase.RevealPasswordUseCase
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

    // The group use-cases take GroupRepository, not CredentialRepository: managing folders is a
    // separate aggregate and never needs the collaborator that can decrypt passwords.
    @Provides
    fun provideGetCredentialGroupsUseCase(
        repository: GroupRepository,
    ): GetCredentialGroupsUseCase = GetCredentialGroupsUseCase(repository)

    @Provides
    fun provideCreateGroupUseCase(repository: GroupRepository): CreateGroupUseCase =
        CreateGroupUseCase(repository)

    @Provides
    fun provideRenameGroupUseCase(repository: GroupRepository): RenameGroupUseCase =
        RenameGroupUseCase(repository)

    @Provides
    fun provideDeleteGroupUseCase(repository: GroupRepository): DeleteGroupUseCase =
        DeleteGroupUseCase(repository)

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
    fun provideFindAutofillCredentialsUseCase(
        repository: CredentialRepository,
        links: AutofillLinkRepository,
    ): FindAutofillCredentialsUseCase = FindAutofillCredentialsUseCase(repository, links)

    @Provides
    fun provideDeleteCredentialUseCase(repository: CredentialRepository): DeleteCredentialUseCase =
        DeleteCredentialUseCase(repository)

    @Provides
    fun provideRevealPasswordUseCase(repository: CredentialRepository): RevealPasswordUseCase =
        RevealPasswordUseCase(repository)

    // The one thing here that keeps something: what it has worked out about each password. It is not
    // a singleton, so that this goes with the screen that asked.
    @Provides
    fun providePasswordAudit(repository: CredentialRepository, strength: PasswordStrength): PasswordAudit =
        PasswordAudit(repository, strength, Dispatchers.Default)

    @Provides
    fun provideSearchCredentialsUseCase(repository: CredentialRepository): SearchCredentialsUseCase =
        SearchCredentialsUseCase(repository)

    // These three take a dispatcher where the others do not, because they are the only use-cases
    // that do heavy work: file I/O, and for two of them 600,000 rounds of PBKDF2, neither of which
    // may run on the main thread. Passing it in rather than referencing Dispatchers.Default inside is what lets
    // VaultBackupViewModelTest drive the whole flow on one test scheduler.
    @Provides
    fun provideExportVaultUseCase(
        repository: CredentialRepository,
        groupRepository: GroupRepository,
        codec: VaultExportCodec,
        documentStore: DocumentStore,
        backupLog: BackupLog,
    ): ExportVaultUseCase =
        ExportVaultUseCase(repository, groupRepository, codec, documentStore, backupLog, Dispatchers.Default)

    @Provides
    fun provideImportVaultUseCase(
        repository: CredentialRepository,
        groupRepository: GroupRepository,
        codec: VaultExportCodec,
        documentStore: DocumentStore,
        backupLog: BackupLog,
    ): ImportVaultUseCase =
        ImportVaultUseCase(repository, groupRepository, codec, documentStore, backupLog, Dispatchers.Default)

    @Provides
    fun provideImportPasswordCsvUseCase(
        repository: CredentialRepository,
        groupRepository: GroupRepository,
        documentStore: DocumentStore,
    ): ImportPasswordCsvUseCase =
        ImportPasswordCsvUseCase(repository, groupRepository, documentStore, Dispatchers.Default)
}
