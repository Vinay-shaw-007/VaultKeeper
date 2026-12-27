package com.vaultkeeper.app.autofill

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Base64

/** Needs a device, because only Android can say who signed an app that is installed on it. */
@RunWith(AndroidJUnit4::class)
class InstalledAppSignersTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val signers = InstalledAppSigners(context)

    @Test
    fun anInstalledAppHasACertificateInTheFormChromeExports() {
        val certificate = signers.certificatesOf(context.packageName).first()

        // SHA-512 is 64 bytes, which is 88 characters of Base64 with the padding.
        assertEquals(88, certificate.length)
        assertEquals(64, Base64.getUrlDecoder().decode(certificate).size)
    }

    @Test
    fun anAppThatIsNotThereHasNone() {
        assertTrue(signers.certificatesOf("com.example.not.installed").isEmpty())
    }
}
