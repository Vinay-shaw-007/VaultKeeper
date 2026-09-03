package com.vaultkeeper.app

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4

import org.junit.Test
import org.junit.runner.RunWith

import org.junit.Assert.*

/**
 * Instrumented test, which will execute on an Android device.
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @Test
    fun useAppContext() {
        // Context of the app under test.
        //
        // This asserts the applicationId, not the namespace, and the two differ here on purpose --
        // see the note in app/build.gradle.kts. getPackageName() returns the install identity, so
        // this is com.vinayshaw.vaultkeeper.debug even though this very file declares package
        // com.vaultkeeper.app. Two separate divergences are being pinned at once.
        //
        // The base applicationId is com.vinayshaw.vaultkeeper -- the string Play binds the listing
        // to, and which can never change again. The ".debug" comes from applicationIdSuffix on the
        // debug build type, and androidTest always runs the debug variant, so the suffix is part of
        // what this test sees. It is asserted literally rather than stripped, because the point of
        // the assertion is to fail loudly if either half moves: the base id going astray would
        // break the Play listing, and the suffix disappearing would put debug builds back on top
        // of the closed-test install and destroy the vault on every installDebug.
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.vinayshaw.vaultkeeper.debug", appContext.packageName)
    }
}