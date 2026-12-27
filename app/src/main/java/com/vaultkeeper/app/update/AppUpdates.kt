package com.vaultkeeper.app.update

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.vaultkeeper.app.domain.update.AppUpdate
import kotlinx.coroutines.flow.Flow

// LEARN: The one place where this app has to do with a newer version of itself, and it does not go
// online for it. The Play Store is an app on the same phone. It is asked over Android's own calls
// between apps, does the looking up and the downloading, and installs what it has downloaded. So
// INTERNET stays out of the manifest.
//
// An interface, like BiometricHelper, because Google's library needs a phone and the rules around it
// do not.
interface AppUpdates {

    /** The state now and whenever it changes. Asks the Play Store again each time it is collected. */
    val state: Flow<AppUpdate>

    /** Shows Google's own question. False if there was nothing to ask about any more. */
    fun ask(launcher: ActivityResultLauncher<IntentSenderRequest>): Boolean

    /** Closes the app, installs what has been downloaded and opens it again. False if that failed. */
    suspend fun install(): Boolean
}
