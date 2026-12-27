plugins { id("com.android.application") }

// Built as com.github.testharness it matches a login saved for github.com. Built with
// -PharnessId=net.one97.testbank it is an app whose name says nothing about whose it is, like many
// banking apps, and can be installed beside the first one.
val harnessId = providers.gradleProperty("harnessId").getOrElse("com.github.testharness")

android {
    namespace = "com.github.testharness"
    compileSdk { version = release(37) }

    defaultConfig {
        applicationId = harnessId
        manifestPlaceholders["harnessLabel"] =
            if (harnessId == "com.github.testharness") "Autofill Test Harness" else "Test Bank"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }
}
