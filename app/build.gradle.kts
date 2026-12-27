plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

android {
    // LEARN: namespace and applicationId are deliberately different, and must stay that way.
    //
    // namespace is the compile-time identity -- the Kotlin package every source file declares and
    // the package the generated R class lands in. applicationId is the install-time identity: the
    // string Google Play binds the listing to and the value Context.getPackageName() returns.
    //
    // They started identical. com.vaultkeeper.app turned out to be taken on Play by someone else,
    // discovered when the app entry was created and before anything had been uploaded. Changing
    // only applicationId moved the install identity without touching a single source file, because
    // nothing in this app hardcodes its own package: the autofill code all reads
    // context.packageName, and autofill_service.xml's settingsActivity names a class under
    // namespace rather than an installed package.
    //
    // Do not "tidy" these into agreement. Renaming the namespace to match would rewrite every
    // package declaration and import for no behavioural gain, and applicationId can never change
    // again now that it is the published identity -- Play never lets a package name be reused.
    namespace = "com.vaultkeeper.app"
    // Which Android the code is checked against, not which one it runs on or behaves like: those are
    // minSdk and targetSdk below. Libraries set the floor, and Compose 1.13 needs at least 37.1.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.vinayshaw.vaultkeeper"
        minSdk = 29
        targetSdk = 37
        versionCode = 2
        versionName = "1.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // LEARN: The upload key's path and passwords come from ~/.gradle/gradle.properties,
        // deliberately outside this repository. A committed keystore cannot be un-committed --
        // rewriting history does not recall the copies other people have already cloned -- so
        // the credentials never enter the project directory at all. .gitignore covers *.jks,
        // *.keystore and keystore.properties as a second line of defence, not the first.
        //
        // The config is created only when those properties exist, so a clone without them still
        // builds: assembleRelease produces an unsigned APK rather than failing. That is what
        // lets R8's output be inspected on a machine that holds no signing secrets.
        val storePath = providers.gradleProperty("vaultkeeperStoreFile").orNull
        if (storePath != null) {
            create("release") {
                storeFile = file(storePath.replaceFirst("~", System.getProperty("user.home")))
                storePassword = providers.gradleProperty("vaultkeeperStorePassword").orNull
                keyAlias = providers.gradleProperty("vaultkeeperKeyAlias").orNull
                keyPassword = providers.gradleProperty("vaultkeeperKeyPassword").orNull
            }
        }
    }

    buildTypes {
        debug {
            // LEARN: the debug build installs *beside* the Play build, never over it.
            //
            // Both variants were com.vinayshaw.vaultkeeper until this suffix existed, which made
            // installDebug fight the closed-test install on the same phone. That fight is not a
            // clean overwrite: debug is signed with the local debug keystore and the Play build
            // with the upload key, so Android refuses the replacement and demands an uninstall
            // first -- and uninstalling takes the vault with it. The database, the wrapped
            // SQLCipher passphrase in SharedPreferences and the app's Keystore entries all live
            // in app storage, and the Keystore master key is non-exportable, so there is no
            // recovery from that beyond an export file.
            //
            // The same trap is armed by connectedDebugAndroidTest, which uninstalls the app as
            // ordinary AGP teardown. With the suffix it can only ever remove .debug.
            //
            // Nothing in src/main hardcodes its own package -- the autofill code reads
            // context.packageName throughout -- so the suffix costs no source change. It does
            // change what ExampleInstrumentedTest must assert, because androidTest runs the
            // debug variant; see the note there.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }

        release {
            // Null until the upload key exists, which leaves the artifact unsigned rather than
            // failing the build. Play requires a signed bundle; an unsigned APK is good only for
            // reading what R8 did to it.
            signingConfig = signingConfigs.findByName("release")

            // LEARN: R8. The keep rules this app depends on are not in src/main/keepRules --
            // that file carries no rules at all. They arrive as consumer rules inside the
            // dependencies: sqlcipher-android ships a proguard.txt keeping net.zetetic.** and
            // its native methods, because the JNI binds by exact class and method name; and
            // kotlinx-serialization ships R8-specific rules that keep the generated $$serializer
            // for every @Serializable class. Room, Hilt, Compose and biometric do the same.
            //
            // So do not reach for keepRules { ignoreAllExternalDependencies(true) } or
            // ignoreFromAllExternalDependencies: those switches discard precisely the rules that
            // make this safe. The failure they invite is the worst one available in this app --
            // a stripped ExportPayload serializer lets exports keep succeeding and breaks only on
            // import, months later, when the file is someone's only surviving copy.
            //
            // `enable` covers resources as well as code here: this build emitted
            // outputs/mapping/release/resources.txt and ran convertShrunkResourcesToBinaryRelease,
            // so the resource shrinker is live too rather than being a second switch. It does see
            // the icon geometry -- resources.txt lists ic_launcher_shield_path as reachable from
            // ic_launcher_foreground.xml -- which is the one resource in this project that nothing
            // but an XML @string reference keeps alive.
            optimization {
                enable = true
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

kotlin {
    // A Java toolchain, not just a jvmTarget: it pins the JDK that COMPILES this module,
    // independent of whichever JDK runs Gradle (the daemon here is JDK 25, see
    // gradle/gradle-daemon-jvm.properties). Without it the Kotlin compiler infers its target from
    // the daemon JDK, which is both non-reproducible across machines and what produced the
    // "does not yet support 25 JDK target, falling back to JVM_24" warnings.
    jvmToolchain(17)
}

room {
    // Room's own Gradle plugin, rather than ksp { arg("room.schemaLocation", ...) }: it gives each
    // variant its own schema directory. With a single shared directory the debug and release KSP
    // tasks run concurrently and one reads the schema JSON while the other is still writing it,
    // which fails the build non-deterministically. Committing these files is what makes a future
    // migration reviewable in a diff.
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.hilt.android)
    implementation(libs.androidx.hilt.navigation.compose)
    ksp(libs.hilt.android.compiler)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.biometric)
    implementation(libs.zxcvbn)
    implementation(libs.play.app.update)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
