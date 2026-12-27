package com.vaultkeeper.app.update

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.play.core.appupdate.testing.FakeAppUpdateManager
import com.google.android.play.core.install.model.AppUpdateType
import com.vaultkeeper.app.domain.update.AppUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented, because Google's stand-in for the Play Store needs a Context.
 *
 * It follows the real one through a whole update, which cannot be done by hand until two versions of
 * this app are on Google Play.
 */
@RunWith(AndroidJUnit4::class)
class PlayAppUpdatesTest {

    private val play = FakeAppUpdateManager(InstrumentationRegistry.getInstrumentation().targetContext)
    private val updates = PlayAppUpdates(play)

    // On the main thread, where the library calls back and where the app uses it.
    private fun onMain(block: suspend () -> Unit) = runBlocking {
        withTimeout(TIMEOUT_MILLIS) { withContext(Dispatchers.Main) { block() } }
    }

    @Test
    fun nothingNewerIsNothingToSay() = onMain {
        play.setUpdateNotAvailable()

        assertEquals(AppUpdate.NONE, updates.state.first())
        assertFalse(updates.ask(NoLauncher))
    }

    @Test
    fun anUpdateGoesFromQuestionToInstall() = onMain {
        play.setUpdateAvailable(NEWER, AppUpdateType.FLEXIBLE)
        assertEquals(AppUpdate.AVAILABLE, updates.state.first())

        assertTrue(updates.ask(NoLauncher))
        assertTrue(play.isConfirmationDialogVisible)
        play.userAcceptsUpdate()
        play.downloadStarts()
        assertEquals("Asked about again while it downloads", AppUpdate.NONE, updates.state.first())

        play.downloadCompletes()
        assertEquals(AppUpdate.READY, updates.state.first())

        assertTrue(updates.install())
        assertTrue(play.isInstallSplashScreenVisible)
    }

    @Test
    fun aDownloadThatEndsWhileWatchedIsNoticed() = onMain {
        play.setUpdateAvailable(NEWER, AppUpdateType.FLEXIBLE)
        updates.state.first { it == AppUpdate.AVAILABLE }
        updates.ask(NoLauncher)
        play.userAcceptsUpdate()
        play.downloadStarts()

        var seen = AppUpdate.NONE
        updates.state.first {
            if (it == AppUpdate.NONE) play.downloadCompletes()
            seen = it
            it == AppUpdate.READY
        }
        assertEquals(AppUpdate.READY, seen)
    }

    @Test
    fun oneLookAllowsOneQuestion() = onMain {
        play.setUpdateAvailable(NEWER, AppUpdateType.FLEXIBLE)
        updates.state.first()

        assertTrue(updates.ask(NoLauncher))
        assertFalse(updates.ask(NoLauncher))
    }

    @Test
    fun theKindThatTakesOverTheScreenIsNotUsed() = onMain {
        play.setUpdateAvailable(NEWER, AppUpdateType.IMMEDIATE)

        assertEquals(AppUpdate.NONE, updates.state.first())
        assertFalse(play.isImmediateFlowVisible)
    }

    private object NoLauncher : ActivityResultLauncher<IntentSenderRequest>() {
        override val contract: ActivityResultContract<IntentSenderRequest, *>
            get() = ActivityResultContracts.StartIntentSenderForResult()

        override fun launch(input: IntentSenderRequest, options: ActivityOptionsCompat?) = Unit
        override fun unregister() = Unit
    }

    private companion object {
        const val NEWER = 1_000
        const val TIMEOUT_MILLIS = 10_000L
    }
}
