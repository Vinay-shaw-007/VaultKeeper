# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project status

VaultKeeper is a password manager at the end of **Phase 3 (app lock)**.

What is real: the package layout and Hilt graph; the Room entity/DAO/database, opened through SQLCipher with a Keystore-wrapped passphrase; AES-256-GCM encrypt/decrypt against a hardware-backed key; root detection gating `MainActivity`; and a working app lock — PBKDF2 PIN, `BIOMETRIC_STRONG` prompt, and a persisted five-strike lockout — in front of the credential list.

What is not: the four credential screens still render `PlaceholderScreen`, and `DomainModule`'s four use-case providers are `TODO()`. **Nothing in the running app opens the database** — Hilt providers are lazy and no screen consumes a repository, so the vault file is created by instrumented tests rather than by normal use until the credential phase wires it up. Unlocking therefore proves identity but does not yet gate any decryption; see the `TODO(Phase 4)` in `KeyProvider`.

Grep `TODO(Phase` to find the open work; the phase number in each marker says when it is due.

Git repository on branch `main`; Phase 1 is commit `f3091fe`, Phase 2 is `97d5756`.

## Commands

Run from the project root. The shell here is PowerShell (use `.\gradlew.bat`); under the Bash tool use `./gradlew`.

| Task | Command |
| --- | --- |
| Debug APK | `.\gradlew.bat assembleDebug` |
| Install on device/emulator | `.\gradlew.bat installDebug` |
| Unit tests (JVM) | `.\gradlew.bat testDebugUnitTest` |
| Single unit test | `.\gradlew.bat testDebugUnitTest --tests "com.vaultkeeper.app.ExampleUnitTest.addition_isCorrect"` |
| Instrumented tests (needs a running device) | `.\gradlew.bat connectedDebugAndroidTest` |
| Single instrumented test | `.\gradlew.bat connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.vaultkeeper.app.ExampleInstrumentedTest#useAppContext` |
| Android Lint | `.\gradlew.bat lintDebug` (HTML/SARIF report under `app/build/reports/lint-results-debug.*`) |
| Everything (compile + unit tests + lint) | `.\gradlew.bat build` |

Android Lint is the only static analysis configured — there is no ktlint, detekt, or spotless, so there is no formatting task to run.

The SDK location comes from the untracked `local.properties`; a fresh clone needs that file (or `ANDROID_HOME`) before any Gradle task will run.

**`adb` is not on PATH on this machine.** Call it by full path when checking for a device before `installDebug` or `connectedDebugAndroidTest`: `& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices -l`.

### Expected build output

`clean build` is warning-free: zero Gradle warnings, zero Kotlin compiler warnings, zero lint findings. Treat a new warning as a regression to fix, not as noise to document.

One informational line is normal and is not a warning: `Unable to strip ... libsqlcipher.so`. SQLCipher ships its native library with symbols and AGP reports that it packaged it unstripped.

## Build configuration (AGP 9 / Gradle 9 — differs from older Android projects)

Toolchain: Gradle 9.5 wrapper, AGP 9.3.2, Kotlin 2.4.10, KSP 2.3.11, Compose BOM 2026.08.00 (Compose UI 1.12.0 / Material3 1.4.0), Hilt 2.60.1, Room 2.8.4, Java 17 via toolchain, `minSdk 29` / `targetSdk 37`.

Several conventions here are the new-style DSL and will look wrong if you pattern-match older Android code:

- **No `kotlin-android` plugin.** AGP 9's built-in Kotlin compiles this module, so applying `org.jetbrains.kotlin.android` is unnecessary. It was tried and failed outright at the KGP version AGP bundles (`ApplicationExtensionImpl cannot be cast to BaseExtension`, KGP 2.2.10 predating the AGP 9 DSL).
- **KSP 2.3.x is what makes built-in Kotlin work.** KSP 2.2.x registered its generated source directories through the `kotlin.sourceSets` DSL, which built-in Kotlin rejects; the only ways through were `android.disallowKotlinSourceSets=false` (experimental) or `android.builtInKotlin=false` (deprecated, and removed in AGP 10). KSP 2.3.6+ registers them through AGP's own API, so **neither flag exists in `gradle.properties` and neither should be re-added**. If a KSP downgrade ever makes one necessary again, fix the KSP version instead. Background: google/ksp#2729, #2615.
- **Kotlin is 2.4.10 even though AGP 9.3.2 bundles KGP 2.2.10.** Nothing overrides it by hand: the compose compiler plugin (versioned off `kotlin` in the catalog) depends on KGP 2.4.10, and Gradle's conflict resolution upgrades AGP's copy to match. Confirm with `.\gradlew.bat buildEnvironment`, which prints `kotlin-gradle-plugin:2.2.10 -> 2.4.10`. Since KSP 2.3.0 dropped KSP1, KSP no longer tracks the Kotlin version, so `kotlin` and `ksp` in the catalog are now bumped independently — after either bump, re-run `buildEnvironment` to check the upgrade actually resolved rather than silently staying at AGP's floor.
- **`compileSdk` is a block**, not a scalar: `compileSdk { version = release(37) }`.
- **Java 17 comes from a toolchain, not from the daemon JDK.** `kotlin { jvmToolchain(17) }` pins the JDK that *compiles* the module, and the foojay resolver in `settings.gradle.kts` auto-provisions Temurin 17 into `~/.gradle/jdks`. The daemon itself still runs JDK 25 (`gradle/gradle-daemon-jvm.properties`), and that decoupling is the point — it is what makes the build emit identical bytecode on a machine with a different JDK installed. Without the toolchain the Kotlin compiler infers its target from the daemon JDK and warns that it is falling back to JVM_24. Verify output with `od -An -tu1 -j6 -N2 <file>.class`; major version 61 is Java 17. `android.kotlinOptions` no longer exists.
- **Room schemas come from Room's own Gradle plugin** (`androidx.room`, `room { schemaDirectory(...) }`), not from a `ksp` argument. With a single shared directory the debug and release KSP tasks run concurrently and one reads the schema JSON mid-write, failing the build non-deterministically with a `JsonDecodingException` about an unexpected end of input. Schemas land in `app/schemas/`.
- **R8 is configured via `optimization { enable = false }`** on the release build type — there is no `isMinifyEnabled` and no `proguardFiles`. Keep rules belong in `app/src/main/keepRules/*.keep`; AGP merges every file in that directory automatically. Release builds are currently unminified.
- **All dependencies and versions go through `gradle/libs.versions.toml`.** `app/build.gradle.kts` only references `libs.*` aliases; adding a dependency means adding a catalog entry first. Compose artifacts are catalogued without a `version.ref` — the BOM supplies those.
- **Repositories are locked to `settings.gradle.kts`** by `RepositoriesMode.FAIL_ON_PROJECT_REPOS`. Declaring a `repositories { }` block in a module build file fails the build.
- **Gradle's configuration cache is enabled** in `gradle.properties`. Build-script changes must stay configuration-cache-compatible; use `--no-configuration-cache` only to diagnose a failure, not as a permanent fix.

## Architecture

Single Gradle module `:app`, namespace and applicationId both `com.vaultkeeper.app`. MVVM over three layers, with the dependency arrow pointing inward: presentation depends on domain, data depends on domain, and domain depends on neither.

```
domain/       model, repository interfaces, use-cases   (zero Android imports — plain JVM testable)
data/         local/ (Room entity, DAO, VaultDatabase), repository/ (implements the domain interface)
presentation/ navigation/, lock/ (LockScreen + LockViewModel, SetPinScreen + SetPinViewModel),
              credential/, components/ (PlaceholderScreen, PinPad)
security/     KeyProvider, KeystoreManager, EncryptedPayload, VaultPassphraseProvider,
              RootDetectionManager, PinManager, PinStore, BiometricHelper
di/           SecurityModule, DatabaseModule, DataModule, DomainModule (Hilt, SingletonComponent)
```

The DI split is deliberate: `SecurityModule` owns the Keystore primitives, `DatabaseModule` owns Room and
SQLCipher, and `DataModule` is left holding only the repository binding. The database is one consumer of the
security layer, not its owner — the unlock flow injects the same `KeystoreManager` without pulling Room in.

**The repository interface lives in `domain`, its implementation in `data`.** That inversion is the point of the layout: use-cases compile and test with no Room or SQLCipher on the classpath, and `CredentialRepositoryImpl` is the single seam where a storage change stops propagating. Domain models and Room entities are separate types with mappers in `CredentialRepositoryImpl` — do not "simplify" by annotating the domain model with `@Entity`.

**Hilt.** `VaultKeeperApplication` is `@HiltAndroidApp` (registered in the manifest); `MainActivity` is `@AndroidEntryPoint`, which is what lets `hiltViewModel()` resolve inside its composables. Use-case classes stay free of `@Inject` — `DomainModule` provides them — so they remain plain constructors in tests. `DomainModule`'s bodies are still `TODO()`; that is safe because Hilt providers are lazy and nothing injects a use-case yet.

**Navigation.** One NavHost, `presentation/navigation/VaultKeeperNavHost.kt`, with string routes declared in `VaultRoute`: `set_pin`, `lock`, `list`, `add`, `edit/{id}`, `detail/{id}`. Screens take plain values (`Long?`, lambdas), never `NavBackStackEntry`, so they stay previewable. Type-safe routes would need the kotlinx-serialization plugin, which is not a dependency here.

**The start destination is chosen in `MainActivity`, not hardcoded in the graph** — `set_pin` when `PinManager.isPinSet()` is false, `lock` otherwise, decided once in `onCreate` before the graph is built. That is the half of "PIN setup appears exactly once" that the graph cannot express; the other half is `popUpTo(SET_PIN) { inclusive = true }` on the way out of it. Both `set_pin → lock` and `lock → list` pop inclusively, so neither the lock screen nor the setup screen is ever left underneath unlocked content where the back gesture could reach it. Keep the graph auditable in that one file: which destinations are reachable before unlock is a security question, not a UX one.

**Single-activity Compose app.** `MainActivity` calls `enableEdgeToEdge()` and passes `Scaffold`'s `innerPadding` down to the NavHost. Any new screen must consume that padding (or apply its own insets) or it will draw underneath the status and navigation bars.

**`MainActivity` extends `FragmentActivity`, not `ComponentActivity`.** Every public `androidx.biometric.BiometricPrompt` constructor takes a `FragmentActivity` — the library hosts its prompt in a fragment so it survives configuration change, and the `Context`-based constructor is `@RestrictTo(LIBRARY)`. `FragmentActivity` *is* a `ComponentActivity`, so `enableEdgeToEdge`, `setContent`, Hilt and `hiltViewModel()` are unaffected. This is not `AppCompatActivity`, so the plain `android:Theme.Material.Light.NoActionBar` window theme still works — do not "upgrade" it.

**Theming lives in `app/src/main/java/com/vaultkeeper/app/ui/theme/`.** `VaultKeeperTheme` defaults to `dynamicColor = true`, so on API 31+ the Material You wallpaper palette wins and the hardcoded `Purple40`/`Purple80` values in `Color.kt` are ignored. Editing `Color.kt` and seeing no change on a modern device is expected — pass `dynamicColor = false` or change the default to make the static scheme take effect. The XML `Theme.VaultKeeper` in `res/values/themes.xml` is a bare `android:Theme.Material.Light.NoActionBar` used only as the pre-Compose window theme; all visible styling is Compose-side. `res/values/colors.xml` was deleted — nothing referenced it and Compose owns theming.

**Encryption.** `net.zetetic:sqlcipher-android` (4.18.0), *not* the end-of-life `net.zetetic:android-database-sqlcipher` (4.5.4, 2022). Consequences of that choice that will trip up anyone following older SQLCipher tutorials:

- The factory class is **`net.zetetic.database.sqlcipher.SupportOpenHelperFactory(byte[])`**. `net.sqlcipher.database.SupportFactory` does not exist in this artifact.
- **The native library does not self-load.** No class in the AAR calls `loadLibrary`, so `VaultKeeperApplication.onCreate` calls `System.loadLibrary("sqlcipher")`. Without it the first database open dies with `UnsatisfiedLinkError`. The old artifact's `SQLiteDatabase.loadLibs(context)` has no equivalent here.
- The factory keeps the passphrase in a `private final byte[]` and re-reads it on every reopen, so **the array must not be zeroed** after being handed over. Its third constructor parameter is `enableWriteAheadLogging`, not `clearPassphrase`.

**The passphrase is wrapped, never derived.** A Keystore key cannot produce key bytes — `getEncoded()` returns null by design, which is asserted in `KeystoreManagerInstrumentedTest`. So `VaultPassphraseProvider` generates 32 `SecureRandom` bytes once, encrypts them with the Keystore key, and stores only that ciphertext in plain `SharedPreferences`. Any scheme that claims to hash or derive the passphrase *from the key material* cannot work on Android. `EncryptedSharedPreferences` is not used and `androidx.security:security-crypto` was removed from the catalog — it was deprecated in April 2025 and would only add a redundant layer over data that is already ciphertext.

`VaultDatabase` itself knows nothing about SQLCipher; the factory is applied to the Room builder in `DatabaseModule`, which keeps the database testable unencrypted.

**Root detection is advisory-by-design but fails closed.** `RootDetectionManager` takes its inputs (su paths, `Build.TAGS`, emulator flag) as constructor parameters so the compromised path is provable on the JVM without rooting anything. Note that **stock emulator images report `test-keys`**, so that signal is ignored when the emulator check matches — otherwise every developer emulator would be declared compromised. An `su` binary is fatal everywhere, emulator included.

## App lock

**`androidx.biometric` is pinned to `1.4.0-alpha07` — the one deliberate pre-release in this project.** The stable-only rule was suspended here because checking it out showed there is no working stable option:

- Stable is **1.1.0 (January 2021)**. It throws `NoClassDefFoundError: android/security/identity/IdentityCredential` below API 30 — i.e. at this project's own `minSdk 29` floor — and reports wrong error codes on Android 15.
- The **platform** `android.hardware.biometrics` API cannot express this requirement at `minSdk 29` at all: `BiometricManager.Authenticators` (which holds `BIOMETRIC_STRONG`), `BiometricPrompt.Builder.setAllowedAuthenticators` and `BiometricManager.canAuthenticate(int)` are **all API 30**, verified in `platforms/android-37.0/data/api-versions.xml`. Any claim that "BiometricPrompt is fully available at minSdk 29, no version gate needed" is true only *because* androidx backports it — the AAR ships a `BiometricManager$Api29Impl`.

Only the classic `BiometricPrompt(FragmentActivity, Executor, AuthenticationCallback)` API is used, and it has been unchanged since 1.0, so the alpha supplies a fixed implementation without exposing this codebase to alpha API churn. Do not migrate to `registerForAuthenticationResult()` or `biometric-compose` while the version is a pre-release. Re-evaluate when 1.4.0 goes stable.

**`BIOMETRIC_STRONG` only, never `BIOMETRIC_WEAK`.** Class 3 requires a hardware-backed matcher in the TEE and a spoof-acceptance rate under 7%; Class 2 permits software matching and is typically camera face unlock. Only Class 3 can gate a Keystore key, which is what keeps the door open for binding the vault key to the prompt. On the test device this is visible: the prompt offers the ultrasonic fingerprint reader and not face unlock.

**The PIN record is Keystore-wrapped, not stored in `EncryptedSharedPreferences`.** `PinManager` derives PBKDF2-HMAC-SHA256, 100,000 iterations, 16-byte random salt, then encrypts `salt ‖ hash` with the same `KeystoreManager` the vault passphrase uses and writes the base64 blob to plain preferences via `PinStore`. `androidx.security:security-crypto` reached 1.1.0 in July 2025 with **every API deprecated** in favour of "direct use of Android Keystore" — this is that, without the dependency. Be clear-eyed about the arithmetic: a 4-digit PIN is 10,000 possibilities, so PBKDF2 alone would fall to offline brute force in about an hour. The Keystore wrap (the record cannot be attacked off the device) and the lockout (guesses are capped on it) are what actually protect it.

**The failed-attempt counter is persisted, deliberately.** The phase spec put the lockout entirely in `viewModelScope`, which a force-stop clears — five guesses, swipe away, repeat. `PinStore` keeps the count on disk and `LockViewModel.init` re-enters the lockout when it is already at the maximum, so restarting the app cannot reset the strikes or skip the wait. The attempts are only forgiven once a countdown has been served in full. This is verified on-device, not just in `LockViewModelTest`.

**Testability seams.** `PinStore` and `BiometricHelper` are interfaces for the same reason `KeyProvider` is: `SharedPreferences` and `BiometricManager` do not exist on a JVM, and without the split the PBKDF2 code and the whole lockout state machine could only be tested on a device. `PinManager` also takes its `CoroutineDispatcher`, so `LockViewModelTest` can put the hashing and `viewModelScope` on one test scheduler and run the 30-second countdown in virtual time.

**Raw PINs never reach a ViewModel field.** Entered digits live in the screen's `remember` state and are passed as call arguments only. Note `remember`, *not* `rememberSaveable` — saved instance state is written to disk by the framework, so a saveable PIN would be a plaintext PIN on disk.

**Backups are on** (`allowBackup="true"`) with the template's placeholder `res/xml/backup_rules.xml` and `data_extraction_rules.xml`, which exclude nothing. The app now persists an encrypted vault *and* the wrapped PIN record — both are useless without the device-bound Keystore key, so a restored backup fails closed rather than leaking. These rules should still be narrowed before any release build.

## Conventions

Each source file opens with a `// LEARN:` block explaining the role the file plays and why its layer boundary exists. Keep that up when adding files, and keep it specific — the notes exist to explain non-obvious design choices, not to restate what the code says.
