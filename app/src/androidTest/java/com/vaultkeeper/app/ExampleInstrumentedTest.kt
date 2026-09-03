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
        // this is com.vinayshaw.vaultkeeper even though this very file declares package
        // com.vaultkeeper.app. That divergence is the point of the assertion: it is the one test
        // that would catch the applicationId being changed by accident.
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.vinayshaw.vaultkeeper", appContext.packageName)
    }
}