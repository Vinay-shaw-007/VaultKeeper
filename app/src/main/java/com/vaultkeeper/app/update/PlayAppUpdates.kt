package com.vaultkeeper.app.update

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.tasks.Task
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.vaultkeeper.app.domain.update.AppUpdate
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

// LEARN: Google's "flexible" kind of update, never the "immediate" one. That covers the whole screen
// and cannot be got past, and somebody standing at a till needs a password now and not an update.
//
// Every failure is silence. A build that did not come from the Play Store, a phone without it and a
// phone that is offline all answer with an error here, and none of them is news to the user.
/** [AppUpdates] through the Play Store app. */
class PlayAppUpdates(private val manager: AppUpdateManager) : AppUpdates {

    /** What the last look found. Google allows each to be asked about once. */
    private var found: AppUpdateInfo? = null

    override val state: Flow<AppUpdate> = callbackFlow {
        // First the listener, so that a download which ends during the look is not missed.
        val listener = InstallStateUpdatedListener { install ->
            trySend(if (install.installStatus() == InstallStatus.DOWNLOADED) AppUpdate.READY else AppUpdate.NONE)
        }
        manager.registerListener(listener)
        manager.appUpdateInfo.addOnCompleteListener { task ->
            found = null
            val info = if (task.isSuccessful) task.result else null
            trySend(
                when {
                    info == null -> AppUpdate.NONE
                    info.installStatus() == InstallStatus.DOWNLOADED -> AppUpdate.READY
                    info.canBeAskedAbout() -> AppUpdate.AVAILABLE.also { found = info }
                    else -> AppUpdate.NONE
                },
            )
        }
        awaitClose { manager.unregisterListener(listener) }
    }.distinctUntilChanged()

    private fun AppUpdateInfo.canBeAskedAbout(): Boolean =
        updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
            installStatus() !in UNDER_WAY &&
            isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)

    override fun ask(launcher: ActivityResultLauncher<IntentSenderRequest>): Boolean {
        val info = found ?: return false
        found = null
        return manager.startUpdateFlowForResult(
            info,
            launcher,
            AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build(),
        )
    }

    override suspend fun install(): Boolean = manager.completeUpdate().succeeds()

    private suspend fun Task<*>.succeeds(): Boolean = suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { continuation.resume(it.isSuccessful) }
    }

    private companion object {
        /** Said yes to already. The Play Store goes on with these by itself. */
        val UNDER_WAY = setOf(InstallStatus.PENDING, InstallStatus.DOWNLOADING, InstallStatus.INSTALLING)
    }
}
