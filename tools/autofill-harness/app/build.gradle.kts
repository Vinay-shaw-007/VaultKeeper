plugins { id("com.android.application") }

android {
    namespace = "com.github.testharness"
    compileSdk { version = release(37) }

    defaultConfig {
        applicationId = "com.github.testharness"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }
}
