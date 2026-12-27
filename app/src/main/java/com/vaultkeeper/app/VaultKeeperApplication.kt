package com.vaultkeeper.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.vaultkeeper.app.security.AutoLock
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

// LEARN: @HiltAndroidApp is what makes the dependency graph exist at all -- it generates the
// application-level component that every @AndroidEntryPoint and hiltViewModel() resolves against,
// which is why Hilt cannot be adopted without an Application subclass registered in the manifest.
// The SingletonComponent bindings in di/ are scoped to this object's lifetime.
//
// It is also the only place that sees every activity come and go, which is what AutoLock needs.
// Counting them here rather than in MainActivity means the autofill unlock screen is covered too,
// as would be any activity added later by someone who has not heard of the lock.
@HiltAndroidApp
class VaultKeeperApplication : Application() {

    @Inject
    lateinit var autoLock: AutoLock

    override fun onCreate() {
        super.onCreate()
        // sqlcipher-android does not load its own native library -- no class in the AAR calls
        // loadLibrary, unlike the older android-database-sqlcipher which exposed loadLibs(context).
        // Without this the first database open dies with UnsatisfiedLinkError. It belongs here
        // rather than in DatabaseModule so the library is ready before anything can touch Room,
        // including work that does not go through an Activity, such as an autofill request.
        System.loadLibrary("sqlcipher")

        registerActivityLifecycleCallbacks(AutoLockCallbacks(autoLock))
    }
}

/** Forwards the two lifecycle events that decide whether the app is on screen. */
private class AutoLockCallbacks(
    private val autoLock: AutoLock,
) : Application.ActivityLifecycleCallbacks {
    override fun onActivityStarted(activity: Activity) = autoLock.onActivityStarted()
    override fun onActivityStopped(activity: Activity) =
        autoLock.onActivityStopped(restarting = activity.isChangingConfigurations)

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
