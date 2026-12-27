package com.vaultkeeper.app.di

import android.content.Context
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.vaultkeeper.app.domain.update.UpdateLog
import com.vaultkeeper.app.update.AppUpdates
import com.vaultkeeper.app.update.PlayAppUpdates
import com.vaultkeeper.app.update.SharedPreferencesUpdateLog
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

// LEARN: On its own and not in SecurityModule, so that everything which touches Google's library is
// in the update package and here, and can be taken out again by deleting two things.
@Module
@InstallIn(SingletonComponent::class)
object UpdateModule {

    @Provides
    @Singleton
    fun provideAppUpdates(@ApplicationContext context: Context): AppUpdates =
        PlayAppUpdates(AppUpdateManagerFactory.create(context))

    @Provides
    @Singleton
    fun provideUpdateLog(@ApplicationContext context: Context): UpdateLog =
        SharedPreferencesUpdateLog(context)
}
