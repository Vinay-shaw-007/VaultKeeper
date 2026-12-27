package com.vaultkeeper.app.autofill

import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vaultkeeper.app.domain.autofill.TrustedBrowsers
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks the browser list against real installed browsers, which is the only thing that can show
 * the certificates in it are the right ones.
 */
@RunWith(AndroidJUnit4::class)
class SignatureBrowserVerifierTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val verifier = SignatureBrowserVerifier(context)

    private fun isInstalled(packageName: String) = try {
        context.packageManager.getPackageInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    @Test
    fun everyInstalledBrowserOnTheListIsRecognised() {
        val installed = TrustedBrowsers.packageNames.filter(::isInstalled)
        assumeTrue("No browser on this device", installed.isNotEmpty())

        installed.forEach { assertTrue(it, verifier.isTrustedBrowser(it)) }
    }

    @Test
    fun anAppThatIsNotABrowserIsNotRecognised() {
        assertFalse(verifier.isTrustedBrowser(context.packageName))
        assertFalse(verifier.isTrustedBrowser("com.example.not.installed"))
    }
}
