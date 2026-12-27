package com.vaultkeeper.app.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The word lists are files inside a jar, and a phone unpacks those differently from a JVM. If they
 * cannot be found this throws, which is what the password check screen would report.
 */
@RunWith(AndroidJUnit4::class)
class ZxcvbnOnAndroidTest {

    @Test
    fun theWordListsCanBeRead() {
        val strength = ZxcvbnPasswordStrength()

        assertTrue(strength.isWeak("P@ssw0rd1", emptyList()))
        assertFalse(strength.isWeak(PasswordGenerator().generate(), emptyList()))
    }
}
