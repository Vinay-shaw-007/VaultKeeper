package com.vaultkeeper.app.di

import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.usecase.AddCredentialUseCase
import com.vaultkeeper.app.domain.usecase.DeleteCredentialUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.SearchCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.UpdateCredentialUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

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
    fun provideAddCredentialUseCase(repository: CredentialRepository): AddCredentialUseCase =
        AddCredentialUseCase(repository)

    @Provides
    fun provideUpdateCredentialUseCase(repository: CredentialRepository): UpdateCredentialUseCase =
        UpdateCredentialUseCase(repository)

    @Provides
    fun provideDeleteCredentialUseCase(repository: CredentialRepository): DeleteCredentialUseCase =
        DeleteCredentialUseCase(repository)

    @Provides
    fun provideSearchCredentialsUseCase(repository: CredentialRepository): SearchCredentialsUseCase =
        SearchCredentialsUseCase(repository)
}
