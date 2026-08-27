package com.vaultkeeper.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

// LEARN: @HiltAndroidApp is what makes the dependency graph exist at all -- it generates the
// application-level component that every @AndroidEntryPoint and hiltViewModel() resolves against,
// which is why Hilt cannot be adopted without an Application subclass registered in the manifest.
// The SingletonComponent bindings in di/ are scoped to this object's lifetime, so the vault
// database and its passphrase live exactly as long as the process and are rebuilt on cold start.
@HiltAndroidApp
class VaultKeeperApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // sqlcipher-android does not load its own native library -- no class in the AAR calls
        // loadLibrary, unlike the older android-database-sqlcipher which exposed loadLibs(context).
        // Without this the first database open dies with UnsatisfiedLinkError. It belongs here
        // rather than in DatabaseModule so the library is ready before anything can touch Room,
        // including a future WorkManager job that does not go through an Activity.
        System.loadLibrary("sqlcipher")
    }
}
