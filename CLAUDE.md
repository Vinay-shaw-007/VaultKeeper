# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project status

VaultKeeper is a password manager past the end of **Phase 4 (credential CRUD)** — the last planned phase — plus a hardening pass and these post-phase features: **encrypted export/import**, **credential grouping**, **duplicate detection**, a **first-run onboarding flow**, an **autofill service** that fills and saves, **importing another password manager's CSV file**, **notes and one-time codes**, a **password check**, **backup reminders** and a **question about updates**. The app is feature-complete end to end: a five-page intro on a fresh install, then unlock, then add / view / edit / delete credentials with live search, four sort orders, user-created groups managed on their own screen and shown as filter chips and sectioned headers, a duplicate check on save, secure clipboard handling, and an encrypted backup the user can carry to a new device. Once enabled in Android settings, it also fills logins in other apps, offers to save new ones, and remembers which login belongs where, behind the same lock. A Settings screen changes the PIN and the lock time, and links the privacy policy and the licences. The code on `dev` is version `2 (1.1)`, which was sent to Google for review on 2026-12-28.

What is real: the package layout and Hilt graph; the Room entity/DAO/database opened through SQLCipher with a Keystore-wrapped passphrase; AES-256-GCM encryption of each password, note and one-time code key on top of that; root detection gating `MainActivity`; the app lock (PBKDF2 PIN, `BIOMETRIC_STRONG` prompt, persisted, growing lockout); and the full credential UI backed by a reactive `combine()` pipeline.

The unlock is cryptographic, not cosmetic: the SQLCipher passphrase exists only in memory and only after a PIN or a Class 3 fingerprint has unwrapped it. There are no `TODO(Phase …)` markers left in `app/src/main`.

**Accessibility was passed over on 2026-09-02 and is in good shape.** Every icon button already carried a content description, state-aware where the state matters; what needed fixing was where meaning came from layout — the masked password announced as ten bullet characters, the group header announced its title twice with a bare number, and the detail screen's "-" placeholder said nothing. See the commit "Fix what a screen reader actually hears". Note `uiautomator dump` works under `FLAG_SECURE`, so the accessibility tree is checkable on device even though `screencap` returns black.

**The app is released — live on Play closed testing since 2026-09-03.** Two things done in that pass are load-bearing for anyone reading this later: the stock Android Studio launcher icon was replaced with a themed adaptive icon (see "The launcher icon" under Architecture), and the four development schema versions were collapsed into a single `version = 1` baseline (see the Room section under Credential UI). The second was a one-time move that was only legal before release, and **that window has now closed** — the Room section under Credential UI is a live constraint now, not a warning about later.

## Play Store launch — live status (as of 2026-09-03)

**Release `1 (1.0)` is LIVE on the closed track** — `Available to selected testers`, released 2026-09-03 14:05. Opt-in link: https://play.google.com/apps/testing/com.vinayshaw.vaultkeeper — the store listing (https://play.google.com/store/apps/details?id=com.vinayshaw.vaultkeeper) only resolves for a tester who has already opted in. A
step-by-step runbook, kept current while the Console was walked, is published at
https://claude.ai/code/artifact/c57b42fb-0072-4e9c-9a48-091f7d700e2f — read
it before advising on anything release-related, since it carries the reasoning and not
just the steps.

Done in the Console, so do not re-plan any of it: the **personal developer account is
created and fully verified** (identity, Android device and phone; $25 paid; owner
`vinayshaw.personal@gmail.com`); the **app entry exists** as `VaultKeeper: Offline
Passwords`, free and in Tools; **all ten App content declarations are actioned**;
the **main store listing is complete**, with all eight screenshots, the icon and the
feature graphic; `app-release.aab` is **uploaded to `Closed testing – Alpha`**;
**India** is the only country on the track; an **email list of 5 testers** is selected
with `vinayshaw.personal@gmail.com` as the feedback channel; and **14 changes were
submitted for review on 2026-09-03**.

**Version `2 (1.1)` is in review since 2026-12-28**, with the new store description and a new Data safety form. Managed publishing is off, so it reaches the testers by itself once Google approves it. Ask the Console whether it has.

**Production access is not granted yet** (as of 2026-12-27). The closed test goes on with version `2 (1.1)` for at least fourteen more days before applying again. Google also looks at whether testers use the app and whether their feedback leads to updates. Until the app is in production, `main` does not move; see the branch rule below.

Before that, the step was: recruit the last two testers — 10 of the required 12 had opted in as of 2026-09-05.
That needs no new release and no second review. The fourteen days complete fourteen days
after the *twelfth* person has opted in and stayed opted in, and the requirement is twelve
opted in **continuously**, so recruiting past twelve is what stops one person opting out
mid-window from costing everybody the wait. Ask the Console for the live count rather than
trusting this line — it changes without anything in the repo changing.

Eight things learned walking it that contradict the obvious assumption:

- **Nothing about the listing is deferrable.** Play gates the closed track behind
  *Finish setting up your app*, which holds the App content declarations **and** the
  main store listing.
- **Account verification gates app *creation***, not merely publishing.
- **The review estimate and the reality were far apart, in the useful direction.** Play's confirmation dialog says *"Reviews are typically completed within 7 days, but may take longer"* — this first closed-track release cleared in about an hour on 2026-09-03. Promise testers days, not hours: one data point is not a pattern. Separately, before a submission reaches Google at all, Play runs **quick checks** for up to ~15 minutes and refuses to send it if one fails.
- **`versionCode 1` is spent.** Play accepted it on 2026-09-03 and refuses a repeat even
  for a discarded release. **2 is spent as well**, since 2026-12-28, so the next bundle needs 3.
- **Play App Signing needed no enrolment decision.** Play enrols new apps automatically;
  the release form read *"Releases are signed by Google Play"* before anything was
  uploaded. The upload key certificate registered itself on the first upload — its
  fingerprints match `vaultkeeper-upload.jks` exactly — and `Request upload key reset`
  exists, so a lost upload key is a support ticket, not the end of the app.
- **The closed `Alpha` track already existed.** Play creates one by default.
- **The `Sign in details` declaration (formerly `App access`) blocked the submission, and
  "Yes" was the more accurate answer.** Play's automated scanner launched the bundle,
  screenshotted the *Create a PIN* screen, and raised *Missing sign in details* — its
  checker cannot tell "create a PIN" from "enter a PIN". The declaration was `No`; it is
  now `Yes` with **instructions and no credentials** (only `Name` is required; username
  and password are optional). That is not a capitulation: Play's own "Yes" list names
  **biometric authentication**, which this app offers, and the free-text field explicitly
  invites "instructions on how to bypass biometric logins". The alternative, *Proceed
  anyway*, carries an explicit "may still be rejected" acknowledgement.
- **`FLAG_SECURE` does not stop Play's own scanner.** The runbook used to promise the
  pre-launch screenshots would come back black; Google captured a perfectly legible shot
  of the PIN screen. `FLAG_SECURE` still works on device (verified with `adb screencap`),
  so nothing is broken — but do not read a readable screenshot in Play's tooling as a bug.

**What Google Play delivers is not quite what was uploaded.** Its "Automatic protection: installer check"
is on for both versions, and the delivered app holds a fourth permission,
`com.android.vending.CHECK_LICENSE`, that is in no build made here. Seen on 2026-12-28 in the bundle
explorer and on the phone's 1.0. The store text and the policy say four for that reason. Google also
writes that the check now and then needs a connection if the Play Store has been offline for long. Its
switch is in the Console under Protected with Play, then Automatic protection.

**An email list is editable without a new release**, exactly like a Google Group, so the
Group only matters if someone else should manage membership. Adding testers later needs
no re-review. **India being the only country is a real recruiting constraint**: a tester
whose Play account country is not India cannot opt in, and that country is tied to the
payment profile with a cooldown.

**The applicationId moved twice, and only the second value is real.** When
`com.vaultkeeper.app` came back as taken during app creation, the Console was given
`com.vinayshaw.vaultkeeper` while the build file was given `com.vaidvana.vaultkeeper` —
two different substitutes for one rejected name, never the same string, so this was not
drift between copies that once agreed. Play's copy won because a package name is fixed
at app creation and cannot be edited. **Read the Console's own value before trusting any
local note about the package name, including this file.**

Two documents in this repo are only *sources*, and both went stale within a day of
being written. `privacy/index.html` is served to the world from a **separate public
repo**, so every policy change is two pushes and only the second one counts — it was
re-pushed on 2026-09-03 for the package-name change and is currently live and correct.
And `playstore/listing.md` holds paste-ready copy whose **long lines are deliberate**:
Play preserves newlines literally, so re-wrapping the prose would break paragraphs
mid-sentence on a phone.

**`OpenSourceNoticesTest` fails when a library is added to the build and not to the licence list.** It
reads the `implementation(libs.…)` lines, so it does not see what those bring with them; after adding
one, check `app:dependencies --configuration releaseRuntimeClasspath` for new groups. LibTomCrypt and
SQLite are inside SQLCipher's native library and appear in no dependency list at all.

What is still open:

- **Play will keep warning about missing native debug symbols, and nothing here can stop it.** This file used to recommend `ndk { debugSymbolLevel = "FULL" }` for the next release. That does nothing: the `.so` files inside SQLCipher's AAR arrive already stripped, and Zetetic publishes no symbol files. The warning is advisory and did not block version 1.
- **The upload key is registered with Play and is still a single copy on one machine.** It lives at `C:/Users/abhis/keys/vaultkeeper-upload.jks` (alias `upload`, RSA 4096, valid to January 2054), its four properties are in `~/.gradle/gradle.properties` — outside the repo, as the signing note under Build configuration explains — and its fingerprints are confirmed to match what Play now expects (SHA-256 `68:9A:CF:…:53:90`). Back it up off this machine: it signs every future upload, and while a reset is possible it is a support round-trip.
- **R8 is on and verified end to end on hardware.** `optimization { enable = true }`; see the two R8 notes under Build configuration. Nothing here is outstanding.
- **The released build shows no privacy policy and no licences.** Google Play requires every app to show its privacy policy inside the app as well as in the store, and SQLCipher's and Apache's licences require their texts to be passed on. Both are in version 2, under Settings, and reach the testers when Google approves it.
- **`privacy/index.html` and `playstore/listing.md` describe version 2.** The policy is live since 2026-12-28 and the description is in review with the release. Publish a changed policy *before* sending a release for review: Google can compare it with the Data safety form, and the old one said that nothing is collected.
- **A 6-digit PIN is now the minimum, and raising it needed two constants rather than one.** `MIN_PIN_LENGTH` is 6 and governs creation; `MIN_UNLOCK_PIN_LENGTH` stays 4 and governs what the unlock keypad will submit. The vault stores no record of how long the existing PIN is, only a blob it unwraps, so gating the unlock path on the new policy would permanently lock out a vault created under the old one. The dots follow the *policy* (six placeholders), the confirm button follows the *floor* — that split was got wrong once and reported from the device, so do not "simplify" the two constants into one. The wait after wrong PINs now grows; see "Five wrong PINs start a wait" under App lock.
- **Lint has no code findings.** As of 2026-12-27 it reports `NewerVersionAvailable` twice, both for Kotlin 2.5, which has to wait for Hilt; see Build configuration. `AutoboxingStateCreation` was fixed with `mutableLongStateOf`, and `DataExtractionRules` is suppressed on the manifest `<application>` with the reasoning inline.
- **Nothing outstanding in the group feature.** The two behaviours that had never been driven on a device — duplicate-name rejection on create and rename, and delete-keeps-credentials seen on screen rather than only in the migration test — were confirmed on hardware on 2026-09-01; see "Verified on hardware" under Credential UI.
- **Nothing outstanding in the export feature itself.** Both directions are verified on hardware; see "Encrypted export" below.
- **Nothing outstanding in onboarding.** The pager, the five animations and the hand-off into PIN setup ran on hardware on 2026-09-01; see "Onboarding" below.

**Work happens on `dev`; `main` is what is in production.** Never commit or push to `main` directly: it is merged from `dev` when a release goes out, and only when the owner says so. Phase 1 of the original build is commit `f3091fe`, Phase 2 is `97d5756`, Phase 3 is `ac0e39e`.

## Commands

Run from the project root. The shell here is PowerShell (use `.\gradlew.bat`); under the Bash tool use `./gradlew`.

| Task | Command |
| --- | --- |
| Debug APK | `.\gradlew.bat assembleDebug` |
| Install on device/emulator | `.\gradlew.bat installDebug` — installs `com.vinayshaw.vaultkeeper.debug`, beside the Play build |
| Unit tests (JVM) | `.\gradlew.bat testDebugUnitTest` |
| Single unit test | `.\gradlew.bat testDebugUnitTest --tests "com.vaultkeeper.app.ExampleUnitTest.addition_isCorrect"` |
| Instrumented tests (needs a running device) | `.\gradlew.bat connectedDebugAndroidTest` |
| Single instrumented test | `.\gradlew.bat connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.vaultkeeper.app.ExampleInstrumentedTest#useAppContext` |
| Android Lint | `.\gradlew.bat lintDebug` (HTML/SARIF report under `app/build/reports/lint-results-debug.*`) |
| Everything (compile + unit tests + lint) | `.\gradlew.bat build` |

Android Lint is the only static analysis configured — there is no ktlint, detekt, or spotless, so there is no formatting task to run.

**Every push to `dev` or `main` is built on GitHub** by `.github/workflows/build.yml`: unit tests, lint, both debug APKs and a release build. It has no secrets, so that release is unsigned, which is enough to show that R8 still accepts it. It cannot run the instrumented tests. The actions are pinned to a commit, because a tag can be moved to other code.

**`build` does not compile the instrumented tests.** `assemble` skips the androidTest variant, so `app/src/androidTest` can sit broken through a green `./gradlew build` — which is exactly how a Phase 4 entity rename left `VaultDatabaseEncryptionTest` uncompilable without anyone noticing. After changing an entity, DAO or any type the instrumented tests touch, run `.\gradlew.bat compileDebugAndroidTestKotlin` (no device needed) or the full `connectedDebugAndroidTest`.

**It caught the same file a second time during the schema collapse**, and the second failure is worth understanding because the first check *passed*. `VaultDatabaseEncryptionTest` registered `CredentialsMigration1To2` on a builder that only ever creates a fresh database, so the migration never ran and the reference was invisible — right up until the file it pointed at was deleted. Running `compileDebugAndroidTestKotlin` while the dead source still existed reported success. The lesson is narrower than "run the androidTest compile": **run it after the deletion, not before**, because a green compile only proves the code that exists right now agrees with itself.


**Debug builds install beside the Play build, not over it.** The `debug` build type carries `applicationIdSuffix = ".debug"` and `versionNameSuffix = "-debug"`, so `installDebug` produces `com.vinayshaw.vaultkeeper.debug`, labelled **VaultKeeper Debug** via a `src/debug/res` override of `app_name`. That is not cosmetic. The developer is also tester number one, so a Play release build and a Gradle debug build now want the same phone; without the suffix `installDebug` would collide with the closed-test install, and because the two are signed with different keys Android refuses the replacement and demands an uninstall first.

**Uninstalling takes the vault with it** — the database, the wrapped passphrase in `SharedPreferences`, and the app's Keystore entries, whose master key is non-exportable and does not come back. `connectedDebugAndroidTest` arms exactly that, since AGP uninstalls the app as ordinary teardown for the androidTest variant. With the suffix it can only ever remove `com.vinayshaw.vaultkeeper.debug`, which is why the suffix is a safety feature rather than a convenience. The only recovery from a wiped vault is an export file and the passphrase that opens it.

The suffix cost no source change, for the same reason the applicationId move did: nothing in `src/main` hardcodes its own package. It does change what `ExampleInstrumentedTest` asserts — androidTest runs the debug variant, so it pins `com.vinayshaw.vaultkeeper.debug` literally. Do not "simplify" that by stripping the suffix: both halves are worth failing on, since the base id going astray breaks the Play listing and the suffix vanishing puts debug builds back on top of the tester install.

**Instrumented test methods cannot use backtick names with spaces.** The JVM suites do it everywhere, so it looks like the house style, but `minSdk 29` means DEX version 039 and spaces in a `SimpleName` are only legal from 040 (`minSdk 35`). The failure is `com.android.tools.r8.internal.my: Space characters in SimpleName '…' are not allowed prior to DEX version 040`, raised by `dexBuilderDebugAndroidTest`. Note where that is: **`compileDebugAndroidTestKotlin` passes** — compilation is fine and only dexing rejects it, so the check CLAUDE.md recommends for entity changes will not catch this one. Instrumented tests use camelCase names; keep them that way.

The SDK location comes from the untracked `local.properties`; a fresh clone needs that file (or `ANDROID_HOME`) before any Gradle task will run.

**`adb` is not on PATH on this machine.** Call it by full path when checking for a device before `installDebug` or `connectedDebugAndroidTest`: `& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices -l`.

**Git Bash mangles device paths in both directions, and the fix for one half breaks the other.** `adb push src /sdcard/Download/x` silently rewrites the destination to `C:/Program Files/Git/sdcard/Download/x` and dies with `remote secure_mkdirs() failed`. Setting `MSYS_NO_PATHCONV=1` stops that — and also stops the *local* path being converted, so a Unix-form source like `/c/Users/...` is then handed verbatim to a Windows binary that cannot read it. The combination that works is `MSYS_NO_PATHCONV=1` **plus a Windows-form source**: `MSYS_NO_PATHCONV=1 adb.exe push C:/Users/... /sdcard/Download/x`. Hash both sides afterwards rather than trusting the transfer — `adb push` prints `1 file pushed` on its first line and then errors on the second, so the success message alone means nothing.

### Expected build output

`clean build` is warning-free: zero Gradle warnings and zero Kotlin compiler warnings. Treat a new warning as a regression to fix, not as noise to document.

Lint has no code findings. Check the set rather than a number: `grep -o '"ruleId" *: *"[A-Za-z]*"' app/build/reports/lint-results-debug.sarif | sort -u` prints only ids that mean "a newer version exists": `NewerVersionAvailable` now, and at other times `AndroidGradlePluginVersion` and `GradleDependency`. Those come and go with other people's releases. Anything else is new and belongs to whatever was just changed.

One informational line is normal and is not a warning: `Unable to strip` for `libandroidx.graphics.path.so` and `libsqlcipher.so`. There is no NDK on this machine to strip them with.

## Build configuration (AGP 9 / Gradle 9 — differs from older Android projects)

Toolchain: Gradle 9.9.4 wrapper, AGP 9.5.3, Kotlin 2.4.21, KSP 2.3.16, Compose BOM 2026.12.00 (Compose UI 1.13.1 / Material3 1.5.0), Hilt 2.61, Room 2.8.5, Java 17 via toolchain, `minSdk 29` / `targetSdk 37`, `compileSdk 37.2`. All of it was the newest stable release on 2026-12-27 except Kotlin.

Several conventions here are the new-style DSL and will look wrong if you pattern-match older Android code:

- **No `kotlin-android` plugin.** AGP 9's built-in Kotlin compiles this module, so applying `org.jetbrains.kotlin.android` is unnecessary. It was tried and failed outright at the KGP version AGP bundles (`ApplicationExtensionImpl cannot be cast to BaseExtension`, KGP 2.2.10 predating the AGP 9 DSL).
- **KSP 2.3.x is what makes built-in Kotlin work.** KSP 2.2.x registered its generated source directories through the `kotlin.sourceSets` DSL, which built-in Kotlin rejects; the only ways through were `android.disallowKotlinSourceSets=false` (experimental) or `android.builtInKotlin=false` (deprecated, and removed in AGP 10). KSP 2.3.6+ registers them through AGP's own API, so **neither flag exists in `gradle.properties` and neither should be re-added**. If a KSP downgrade ever makes one necessary again, fix the KSP version instead. Background: google/ksp#2729, #2615.
- **Kotlin stays below 2.5 until Hilt can read it.** Hilt 2.61 understands Kotlin metadata up to 2.4 and fails in `hiltJavaCompile` on anything newer. Lint keeps offering 2.5; try it when a newer Hilt is out.
- **Kotlin is 2.4.21 even though AGP 9.5.3 bundles KGP 2.2.10.** Nothing overrides it by hand: the compose compiler plugin (versioned off `kotlin` in the catalog) depends on KGP 2.4.21, and Gradle's conflict resolution upgrades AGP's copy to match. Confirm with `.\gradlew.bat buildEnvironment`, which prints `kotlin-gradle-plugin:2.2.10 -> 2.4.21`. Since KSP 2.3.0 dropped KSP1, KSP no longer tracks the Kotlin version, so `kotlin` and `ksp` in the catalog are now bumped independently — after either bump, re-run `buildEnvironment` to check the upgrade actually resolved rather than silently staying at AGP's floor.
- **`compileSdk` is a block**, not a scalar, and it names a minor version: `release(37) { minorApiLevel = 2 }`. Compose 1.13 refuses to build against plain 37.
- **Java 17 comes from a toolchain, not from the daemon JDK.** `kotlin { jvmToolchain(17) }` pins the JDK that *compiles* the module, and the foojay resolver in `settings.gradle.kts` auto-provisions Temurin 17 into `~/.gradle/jdks`. The daemon itself still runs JDK 25 (`gradle/gradle-daemon-jvm.properties`), and that decoupling is the point — it is what makes the build emit identical bytecode on a machine with a different JDK installed. Without the toolchain the Kotlin compiler infers its target from the daemon JDK and warns that it is falling back to JVM_24. Verify output with `od -An -tu1 -j6 -N2 <file>.class`; major version 61 is Java 17. `android.kotlinOptions` no longer exists.
- **Room schemas come from Room's own Gradle plugin** (`androidx.room`, `room { schemaDirectory(...) }`), not from a `ksp` argument. With a single shared directory the debug and release KSP tasks run concurrently and one reads the schema JSON mid-write, failing the build non-deterministically with a `JsonDecodingException` about an unexpected end of input. Schemas land in `app/schemas/`.
- **R8 is configured via `optimization { enable = true }`** on the release build type — there is no `isMinifyEnabled` and no `proguardFiles`. Two things about that switch are worth knowing before touching it. It turns on the **resource** shrinker as well as the code shrinker: the build emits `outputs/mapping/release/resources.txt` and runs `convertShrunkResourcesToBinaryRelease`, so there is no second flag to set and no second one to forget. And `app/src/main/keepRules/rules.keep` contains **no rules** — only AGP's stock comment header. Every keep rule this app relies on is a *consumer* rule shipped inside a dependency, which `configuration.txt` shows being merged: `sqlcipher-android` keeps `net.zetetic.**` and its `native <methods>` (the JNI binds by exact name), and `kotlinx-serialization-core` contributes `META-INF/com.android.tools/r8/*.pro` keeping `**$$serializer`. Room, Hilt, Compose and biometric do the same. That is why `keepRules { ignoreAllExternalDependencies(true) }` and `ignoreFromAllExternalDependencies` must stay untouched — they discard exactly the rules holding this together.
- **What the R8 pass proved.** Statically: all four `$$serializer` classes survive in `mapping.txt` with their `INSTANCE` fields, and the wire-format strings (`vaultkeeper.export`, `site_name`, `key_length_bits`) are present in `classes.dex`, so the serial descriptors are intact. Everything R8 removed from the export package is inert — `$stable`, `componentN()`, `copy()`, `copy$default()`, `getX$annotations()`. Note that `ImportVaultUseCase` has **no class-level line in `mapping.txt`**: R8 inlined it into its single caller, which is legal for statically-dispatched code and is exactly where static evidence stops being able to say anything. Only the round trip settles it.
- **Verified on hardware against the minified, signed build** (SM-S928B, Android 16, 2026-09-01). Fresh install through onboarding and PIN setup, two credentials (one grouped, one with a null URL), export to Downloads, **uninstall** — which destroys the Keystore entries, so the reinstall gets a genuinely new key — reinstall, a *different* PIN, then import. Both passwords came back exact, the null URL survived as null rather than `"null"`, "Banking" was reconciled by name, and the rows read "Updated 4/5 minutes ago" rather than "0 minutes ago", so the timestamps crossed the boundary. The exported file was also pulled and inspected: two lines, a plaintext header carrying `iterations: 600000` and `key_length_bits` (the `@SerialName` value, not the Kotlin property name — direct evidence the descriptors were not mangled), and no plaintext leak of any site, username or password. The unlock itself proves the rest: SQLCipher's JNI bound by name, Room's generated `_Impl` resolved, and the Hilt graph built, all under R8.
- **Release signing reads four Gradle properties from outside the repo.** `vaultkeeperStoreFile`, `vaultkeeperStorePassword`, `vaultkeeperKeyAlias` and `vaultkeeperKeyPassword` belong in `~/.gradle/gradle.properties`, never in the project — a committed keystore cannot be un-committed, because rewriting history does not recall the copies other people already cloned. `.gitignore` covers `*.jks`, `*.keystore` and `keystore.properties` as a second line of defence, not the first. The `signingConfigs` entry is **created only when `vaultkeeperStoreFile` is set**, and `signingConfig = signingConfigs.findByName("release")` therefore resolves to null without it: a clone holding no secrets still assembles, producing `app-release-unsigned.apk`. That is what lets R8's output be inspected on a machine that cannot sign anything. Play requires a signed **AAB** (`bundleRelease`), so an unsigned APK is only ever a diagnostic.
- **kotlinx-serialization is now a dependency**, added for the export format (`kotlin-serialization` plugin + `kotlinx-serialization-json` 1.13.0). Two things previously believed about it turned out to be false and were verified before adding it: the serialization compiler plugin works fine under AGP 9's built-in Kotlin (unlike `kotlin-android`, which does not), and `navigation-compose` does **not** pin `kotlinx-serialization-core` with `strictly` — 2.10.2 declares a plain `requires "1.7.3"`, so json 1.13.0 resolves as `1.7.3 -> 1.13.0` with no conflict. Confirm with `gradlew app:dependencies --configuration debugRuntimeClasspath` after any navigation bump. Type-safe navigation routes are therefore now possible, though still not used.
- **All dependencies and versions go through `gradle/libs.versions.toml`.** `app/build.gradle.kts` only references `libs.*` aliases; adding a dependency means adding a catalog entry first. Compose artifacts are catalogued without a `version.ref` — the BOM supplies those.
- **Repositories are locked to `settings.gradle.kts`** by `RepositoriesMode.FAIL_ON_PROJECT_REPOS`. Declaring a `repositories { }` block in a module build file fails the build.
- **Gradle's configuration cache is enabled** in `gradle.properties`. Build-script changes must stay configuration-cache-compatible; use `--no-configuration-cache` only to diagnose a failure, not as a permanent fix.

## Architecture

Single Gradle module `:app`, namespace `com.vaultkeeper.app`, applicationId **`com.vinayshaw.vaultkeeper`**. MVVM over three layers, with the dependency arrow pointing inward: presentation depends on domain, data depends on domain, and domain depends on neither.

**Those two are different on purpose and must stay that way.** They were identical until the Play Console app entry was created and `com.vaultkeeper.app` came back as already in use by another developer — caught before anything had been uploaded, which is the only time it is fixable, since Play never lets a package name be reused or changed after the first upload. Changing *only* `applicationId` moved the install identity without touching a single source file, because nothing here hardcodes its own package: the autofill code reads `context.packageName` throughout, and `autofill_service.xml`'s `settingsActivity` names a class under `namespace` rather than an installed package. So Kotlin packages, imports, the `R` class and every `.MainActivity`-style manifest reference are all still `com.vaultkeeper.app`, and only what the OS and Play see has moved. Do not "tidy" them back into agreement — renaming the namespace would rewrite every file for no behavioural gain, and the applicationId can no longer change at all.

Two consequences to remember. `Context.getPackageName()` now returns `com.vinayshaw.vaultkeeper`, which is what `ExampleInstrumentedTest` asserts — that test is the one thing that catches an accidental applicationId change. And the auto-generated `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` is prefixed with the applicationId, so the third entry in the permission list is now `com.vinayshaw.vaultkeeper.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`; the README and the privacy policy both quote that list verbatim and have been updated to match.

```
domain/       model, repository interfaces, use-cases, export/ (VaultExportCodec, DocumentStore
              — contracts implemented in security/), csv/ (Csv, PasswordCsv), totp/ (TotpKey),
              password/ (PasswordRecipe, PasswordStrength, PasswordAudit), backup/ (BackupReminder),
              autofill/
              (AutofillTarget, AutofillLink, AutofillMatching, AutofillFieldClassifier,
              LoginFormFinder, FilledFormReader, TrustedBrowsers,
              PickedLogin)
              (zero Android imports — JVM testable)
data/         local/ (Room entities, DAOs, VaultDatabase, VaultConnection), repository/
              (implements the domain interfaces)
presentation/ navigation/, lock/ (LockScreen + LockViewModel, SetPinScreen + SetPinViewModel,
              CurrentPinEntry, NewPinEntry, UnlockGate, PinScreenLayout), settings/
              (SettingsScreen, ChangePinScreen + ViewModel each, LicencesScreen,
              OpenSourceNotices), autofill/ (AutofillPickerScreen, AutofillSettingsScreen +
              ViewModel each, Destination), csv/ (CsvImportScreen + ViewModel),
              credential/list/, credential/form/, credential/detail/ (screen + ViewModel each),
              backup/ (VaultBackupScreen + VaultBackupViewModel), audit/ (PasswordCheckScreen +
              PasswordCheckViewModel), group/ (GroupListScreen +
              GroupListViewModel), onboarding/ (OnboardingScreen + OnboardingPages +
              OnboardingViewModel), components/ (PinPad, PinStatus, Loading)
security/     KeyProvider, KeystoreManager, EncryptedPayload, VaultPassphraseProvider,
              RootDetectionManager, PinManager, VaultKeyStore, VaultSession, AutoLock, LockSettings,
              BiometricHelper, PasswordGenerator, GeneratorSettings, ZxcvbnPasswordStrength,
              SharedPreferencesBackupLog, VaultWindow, SecureClipboard, ClipboardWipeJobService,
              export/ (AesGcmVaultExportCodec, ExportDocument, ContentResolverDocumentStore)
update/       AppUpdates, PlayAppUpdates, SharedPreferencesUpdateLog (all that touches Google's library)
autofill/     VaultAutofillService, AutofillUnlockActivity, AutofillSaveActivity, PendingLogins,
              AutofillStructureParser, AutofillResponseBuilder, AutofillPresentations,
              AutofillSetup, AutofillSettings, ChromeAutofill, AppLabels,
              SignatureBrowserVerifier, InstalledAppSigners
              (the third entry point, alongside MainActivity and the Application)
di/           SecurityModule, DatabaseModule, DataModule, DomainModule, UpdateModule
              (Hilt, SingletonComponent)
```

The DI split is deliberate: `SecurityModule` owns the Keystore primitives, `DatabaseModule` owns Room and
SQLCipher, and `DataModule` is left holding only the repository bindings. The database is one consumer of the
security layer, not its owner — the unlock flow injects the same `KeystoreManager` without pulling Room in.

**The repository interface lives in `domain`, its implementation in `data`.** That inversion is the point of the layout: use-cases compile and test with no Room or SQLCipher on the classpath, and `CredentialRepositoryImpl` is the single seam where a storage change stops propagating. Domain models and Room entities are separate types with mappers in `CredentialRepositoryImpl` — do not "simplify" by annotating the domain model with `@Entity`.

**Hilt.** `VaultKeeperApplication` is `@HiltAndroidApp` (registered in the manifest); `MainActivity` is `@AndroidEntryPoint`, which is what lets `hiltViewModel()` resolve inside its composables. Use-case classes stay free of `@Inject` — `DomainModule` provides them — so they remain plain constructors in tests. Every provider body is real as of Phase 4; the use-cases stay unscoped because they hold no state.

**Navigation.** One file, `presentation/navigation/VaultKeeperNavHost.kt`, holding two graphs — `LockedGraph` (`onboarding`, `set_pin`, `lock`) and `VaultGraph` (everything else) — with string routes declared in `VaultRoute`: `onboarding`, `set_pin`, `lock`, `list`, `add`, `edit/{id}`, `detail/{id}`, `backup`, `import_csv`, `check_passwords`, `groups`, `autofill`, `settings`, `change_pin`, `licences`. Screens take plain values (`Long?`, lambdas), never `NavBackStackEntry`, so they stay previewable. Type-safe routes are now *possible* — the kotlinx-serialization plugin was added for the export format — but the graph still uses strings, and switching is a deliberate change rather than a free one.

`backup` is in `VaultGraph`, so it is unreachable before an unlock; that is the structural half of the guarantee, and the export flow's own re-authentication is the other half.

**Which graph is on screen follows `VaultSession.unlocked` and nothing else.** It used to be one graph with `lock` as the first stop and `popUpTo(inclusive)` keeping it off the back stack, which made "unlocked" a fact about navigation history. Android edits that history: when it kills the backgrounded process and the user returns, Navigation restores the stack as it was, which put the app on the credential list with the vault shut and **crashed it on every such return**. It also left no way to take a screen away, so nothing ever locked. Now `MainActivity` collects the session and `VaultKeeperNavHost` switches; no screen navigates *into* the vault. Which destinations are reachable before unlock is a security question, not a UX one, and the answer is which function they are listed in.

Three details of that switch are load-bearing. The vault's `NavController` is remembered **above** the `if` and its graph is wrapped in a `SaveableStateProvider`, so a lock removes the screens from the composition but keeps the back stack, scroll positions and ViewModels — a half-typed credential survives. `LockedGraph` gets a **ViewModel store of its own**, cleared on each unlock, or the next lock would find the previous `LockViewModel` with its last message still showing. And its start destination (`onboarding` or `lock`, from `PinManager.isPinSet()`) is asked **once per lock, not once per launch**, because a vault created since then has a PIN now. Creating a PIN opens the session too, so first run goes `onboarding → set_pin → list` and no longer asks for the PIN a third time.

**Single-activity Compose app, and every screen owns its own window insets.** `MainActivity` calls `enableEdgeToEdge()` and wraps `VaultKeeperNavHost` in a `Scaffold` that contributes **background only** — `contentWindowInsets = WindowInsets(0, 0, 0, 0)`.

That zero is load-bearing. The outer `Scaffold` used to inset its content for the system bars, and each credential screen has its own `Scaffold` + `TopAppBar` which insets for the status bar too — so the app bar was pushed down by that height *twice*, leaving an empty band above the title that looked like a second, blank app bar. Insets belong to whichever composable actually draws to the screen edge.

So: a screen with its own `Scaffold` (the three credential screens) gets insets for free. A screen without one must apply them itself: `OnboardingScreen` uses `WindowInsets.systemBars`, and the two PIN screens get `safeDrawing` from `PinScreenLayout`.

**A screen with text fields also needs `consumeWindowInsets(innerPadding).imePadding()` on its scrolling content.** Edge-to-edge means the window no longer shrinks for the keyboard, so without it the keyboard covered Save on the add and edit form, and scrolling could not reach it. The `consume` half stops the navigation bar being counted twice.

**All PIN entry shares `PinScreenLayout`**, through `CurrentPinEntry` for a PIN the vault has (lock screen, first step of a change) and `NewPinEntry` for one it does not (first run, last step of a change). The layout puts the text beside the keypad when the window is wide and short. On a phone held sideways the bottom row, with 0 and Confirm in it, used to be off the screen.

**`MainActivity` extends `FragmentActivity`, not `ComponentActivity`.** Every public `androidx.biometric.BiometricPrompt` constructor takes a `FragmentActivity` — the library hosts its prompt in a fragment so it survives configuration change, and the `Context`-based constructor is `@RestrictTo(LIBRARY)`. `FragmentActivity` *is* a `ComponentActivity`, so `enableEdgeToEdge`, `setContent`, Hilt and `hiltViewModel()` are unaffected. This is not `AppCompatActivity`, so the plain `android:Theme.Material.Light.NoActionBar` window theme still works — do not "upgrade" it.

**Theming lives in `app/src/main/java/com/vaultkeeper/app/ui/theme/`.** `VaultKeeperTheme` defaults to `dynamicColor = true`, so on API 31+ the Material You wallpaper palette wins and the hardcoded `Purple40`/`Purple80` values in `Color.kt` are ignored. Editing `Color.kt` and seeing no change on a modern device is expected — pass `dynamicColor = false` or change the default to make the static scheme take effect. The XML `Theme.VaultKeeper` is used only for the window before Compose draws; all other visible styling is Compose-side. **Its one job is to be the same colour as the first screen.** It was a bare `Theme.Material.Light.NoActionBar`, which gave a phone in dark mode a white launch screen on every open. So it has a `values-night` twin, and `window_background` in the `colors.xml` files follows `VaultKeeperTheme`: the static scheme, the wallpaper palette from API 31, and from API 34 the exact system colour `dynamicColorScheme` reads. Change the scheme and these have to change with it.

**The launcher icon is an adaptive icon with a monochrome layer, and the theming above is why.** `VaultKeeperTheme` already follows the Material You palette, so an icon that ignored it would be the one part of the app that does not match the phone it is on. `mipmap-anydpi/ic_launcher.xml` declares all three layers; on Android 13+ with themed icons switched on, the system discards background and foreground and stencils `ic_launcher_monochrome` in a wallpaper-derived colour instead.

Four things about it are deliberate and easy to undo by accident:

- **The silhouette lives once, in `res/values/icon_paths.xml`,** and both `ic_launcher_foreground` and `ic_launcher_monochrome` reference it as `android:pathData="@string/ic_launcher_shield_path"`. Copying it into both files instead would let the themed icon drift from the coloured one, and almost nobody has themed icons on, so nobody would notice.
- **The keyhole is a hole, not a drawn detail** — a second subpath under `android:fillType="evenOdd"`. The monochrome layer is painted in one flat system colour, so anything drawn *on* the shield in a second colour disappears into it. A hole cannot disappear. For the same reason the keyhole is one continuous subpath rather than a circle plus an overlapping stem: under evenOdd, two overlapping subpaths cancel, and the obvious construction punches the hole then fills the overlap back in.
- **XML comments in these files must not contain `--`.** AAPT2 rejects it outright (`The string "--" is not permitted within comments`) and the build fails at `mergeDebugResources`. The rest of this file uses `--` freely; resource XML is the exception, and uses an em dash instead.
- **There are no `mipmap-*dpi` PNGs any more.** They held the stock Android Studio robot and were dead weight: `mipmap-anydpi` beats every density-qualified folder in resource resolution, and at `minSdk 29` adaptive icons are always available, so nothing could ever have loaded them. `android:roundIcon` went with them — it is an API 25 affordance.

Play Store assets are *not* generated from this. The console wants a 512×512 32-bit PNG, which no Gradle task produces; it is rendered separately from the same 108-unit geometry.

**Listing screenshots live in `playstore/screenshots/`, and they are padded rather than raw captures.** Play requires the longer side to be at most twice the shorter one; this device captures at 1080×2340, which is 2.17× and would be **rejected**. So each is padded to 1320×2340 (1.77×) with black side bars, which is invisible against the app's own near-black ground — cropping instead would have to eat either the app bar or the FAB. They are also written as 24-bit PNGs with no alpha channel, because Play rejects transparency. `playstore/pad-screenshots.ps1` does both, and its header carries the exact capture recipe. Capture with SysUI demo mode on (`settings put global sysui_demo_allowed 1`, then the `com.android.systemui.demo` broadcasts) — note One UI honours the notification and battery commands but ignores the clock one, and that `notifications visible false` is **not enough on its own**: One UI leaves a persistent OEM glyph in a *status* slot, so `-e command status -e volume hide -e bluetooth hide ...` is needed too or the frame carries an icon the others do not.

**`06-app-lock.png` was retaken on 2026-09-02** for the six-digit PIN; the other seven are the originals. `07-onboarding.png` is page 1 of the intro, the padlock, and carries no PIN dots — the animated ones are on page 2, which is not in the set.

**`FLAG_SECURE` is now set, so the device can no longer capture the app** — the screenshots in `playstore/screenshots/` were taken in the window before it landed. Retaking them means temporarily removing the `window.setFlags` call in `VaultWindow.kt`; there is no build-variant escape hatch, deliberately (see the comment there).

**Encryption.** `net.zetetic:sqlcipher-android` (4.22.0), *not* the end-of-life `net.zetetic:android-database-sqlcipher` (4.5.4, 2022). Consequences of that choice that will trip up anyone following older SQLCipher tutorials:

- The factory class is **`net.zetetic.database.sqlcipher.SupportOpenHelperFactory(byte[])`**. `net.sqlcipher.database.SupportFactory` does not exist in this artifact.
- **The native library does not self-load.** No class in the AAR calls `loadLibrary`, so `VaultKeeperApplication.onCreate` calls `System.loadLibrary("sqlcipher")`. Without it the first database open dies with `UnsatisfiedLinkError`. The old artifact's `SQLiteDatabase.loadLibs(context)` has no equivalent here.
- The factory keeps the passphrase in a `private final byte[]` and re-reads it on every reopen, so **the array must not be zeroed** after being handed over. Its third constructor parameter is `enableWriteAheadLogging`, not `clearPassphrase`.

**The passphrase is wrapped, never derived.** A Keystore key cannot produce key bytes — `getEncoded()` returns null by design, which is asserted in `KeystoreManagerInstrumentedTest`. So `VaultPassphraseProvider` generates 32 `SecureRandom` bytes once, encrypts them with the Keystore key, and stores only that ciphertext in plain `SharedPreferences`. Any scheme that claims to hash or derive the passphrase *from the key material* cannot work on Android. `EncryptedSharedPreferences` is not used and `androidx.security:security-crypto` was removed from the catalog — it was deprecated in April 2025 and would only add a redundant layer over data that is already ciphertext.

`VaultDatabase` itself knows nothing about SQLCipher; the factory is applied to the Room builder in `DatabaseModule`, which keeps the database testable unencrypted.

**Nothing holds the database except `VaultConnection`, and that is what lets locking close it.** A singleton Room database opens once and can never be closed, so `VaultSession.lock()` existed for months with no caller and nothing it could have done. The connection opens the file on the first query after an unlock and closes it on a lock; repositories ask it for a DAO at the moment of use (`use` for one call, `observe` for a live query). Four rules inside it are easy to break:

- **A call made while locked waits; it does not throw.** Failing loudly is what crashed the app after process death. No unlock still means no data.
- **The file is never closed under a running call.** A lock during an import takes effect when the import returns.
- **Its key array is wiped after `close()`, never before**, because SQLCipher's factory re-reads that array whenever it opens another connection. This is also why `VaultSession` copies the passphrase in both directions.
- **It follows `lockCount`, not `unlocked`.** A `StateFlow` drops a change back to the value last seen, so a lock and unlock in quick succession would be invisible and leave queries attached to a closed file. `VaultConnectionTest` caught this; do not "simplify" it to the boolean.

**Root detection is advisory-by-design but fails closed.** `RootDetectionManager` takes its inputs (su paths, `Build.TAGS`, emulator flag) as constructor parameters so the compromised path is provable on the JVM without rooting anything. Note that **stock emulator images report `test-keys`**, so that signal is ignored when the emulator check matches — otherwise every developer emulator would be declared compromised. An `su` binary is fatal everywhere, emulator included.

## App lock

**`androidx.biometric` must not go below `1.4.0`.** That version is stable now; the project ran on its alpha for months because there was no working stable option:

- The stable release before it, **1.1.0 (January 2021)**, throws `NoClassDefFoundError: android/security/identity/IdentityCredential` below API 30, which is this project's own `minSdk 29` floor, and reports wrong error codes on Android 15.
- The **platform** `android.hardware.biometrics` API cannot express this requirement at `minSdk 29` at all: `BiometricManager.Authenticators` (which holds `BIOMETRIC_STRONG`), `BiometricPrompt.Builder.setAllowedAuthenticators` and `BiometricManager.canAuthenticate(int)` are **all API 30**, verified in `platforms/android-37.0/data/api-versions.xml`.

Only the classic `BiometricPrompt(FragmentActivity, Executor, AuthenticationCallback)` API is used, and it has been unchanged since 1.0.

**`BIOMETRIC_STRONG` only, never `BIOMETRIC_WEAK`.** Class 3 requires a hardware-backed matcher in the TEE and a spoof-acceptance rate under 7%; Class 2 permits software matching and is typically camera face unlock. Only Class 3 can gate a Keystore key, which is what keeps the door open for binding the vault key to the prompt. On the test device this is visible: the prompt offers the ultrasonic fingerprint reader and not face unlock.

**The vault passphrase is envelope-encrypted: one data key, two independent wrappings.** There is no PIN hash anywhere — that design was replaced because it made "unlocked" a boolean the app decided while the decryption key stayed usable regardless. `VaultPassphraseProvider` now stores the 32-byte SQLCipher passphrase twice:

```
passphrase_by_pin = masterKey.encrypt( PBKDF2(pin, salt).encrypt(passphrase) )
passphrase_by_bio = authBoundPublicKey.encrypt(passphrase)
```

Unlocking *is* the decryption: a wrong PIN fails AES-GCM's authentication tag and yields nothing, so there is no boolean to bypass. The unwrapped passphrase lives in `VaultSession` in memory only, and `VaultConnection` has nowhere else to get one — so no unlock means no database, enforced by construction rather than by navigation.

Three things about that shape are deliberate:

- **The PIN path is wrapped twice.** PBKDF2 over a 4-digit PIN is 10,000 possibilities and would fall offline in well under a second on a GPU. The outer device-bound Keystore layer means a stolen file — a cloud backup, a forensic image — cannot be attacked at all, so guessing is forced onto the device where the persisted lockout applies. The PIN adds a factor on top of device binding rather than replacing it.
- **The biometric path is a key *pair*.** Wrapping uses the public half, which carries no authentication requirement, so enrolment happens silently during PIN setup with no prompt. Only unwrapping needs a fingerprint. A symmetric auth-bound key would have forced a biometric prompt just to store the thing.
- **Biometric invalidation costs a shortcut, never data.** `setInvalidatedByBiometricEnrollment(true)` destroys the auth-bound key when fingerprints change; the PIN wrapping is an independent copy of the same passphrase, so the vault still opens. This is why every real password manager keeps a knowledge factor.

**The OAEP parameters must be stated explicitly, and MGF1 must be SHA-1.** This one cost a real debugging session. `"RSA/ECB/OAEPWithSHA-256AndMGF1Padding"` names only the *label* digest and leaves MGF1 to the provider — and the two providers in this path disagree: Conscrypt (encrypting with the software-extracted public key) picks **MGF1-SHA256**, AndroidKeyStore (decrypting) picks **MGF1-SHA1**. The symptom is the worst kind: the fingerprint matches, the Keystore gate opens, and `doFinal` then fails with `IllegalBlockSizeException` (Keystore code `-1000`), which the UI can only report as "Biometric unlock unavailable".

So both `Cipher.init` calls pass an explicit `OAEPParameterSpec(..., MGF1ParameterSpec.SHA1, ...)`. SHA-1 rather than SHA-256 because that is what the Keystore implements: requesting MGF1-SHA256 is rejected at `init` with `InvalidKeyException`, since authorising a non-default MGF1 digest needs `setMgf1Digests`, which is **API 35+** and this app is minSdk 29. MGF1-SHA1 is not a weakness — OAEP's mask generation needs no collision resistance and the label digest is still SHA-256. `AuthBoundKeyTest` pins the round trip so this cannot drift again, and does it **without needing a fingerprint** by using an identically configured key with the auth requirement switched off.

**Biometric enrolment is self-healing.** Every successful PIN unlock calls `ensureBiometricEnrolled`, and a failed unwrap discards the record so the next PIN unlock rewrites it. Until it does there is nothing for a fingerprint to open, so `UnlockGate.biometricReady` asks for the record as well as the sensor; the app used to prompt anyway, accept the finger and then fail. That repairs three otherwise-permanent states: a record written by a build with wrong crypto parameters, a fingerprint enrolled after the vault was created, and a key invalidated by an enrolment change. It is silent because wrapping uses the public half.

`enrolBiometric` catches `Exception` deliberately — biometric unlock is a convenience, and no Keystore surprise from an OEM may prevent a vault from being created.

`androidx.security:security-crypto` reached 1.1.0 in July 2025 with **every API deprecated** in favour of "direct use of Android Keystore" — this is that, without the dependency.

**Five wrong PINs start a wait, and every further five a longer one**: 30 seconds, 1 minute, 5, 15, then an hour each time. `PinManager` owns the whole rule, so no screen can forget it, and refuses the right PIN during a wait too. Otherwise the wait would slow nobody down. The numbers are the point: at a flat 30 seconds every six-digit PIN could be tried in about 69 days, and now it takes over 20 years. An old four-digit vault goes from hours to about 83 days, which is a reason to offer changing the PIN.

Four rules in it are easy to break. The count is cleared only by opening the vault, never by serving the wait, or the next wait would be short again. The end of the wait is stored in `elapsedRealtime`, so killing the app or changing the clock does nothing; after a reboot that clock restarts, and the wait starts over. A wait that has been served is erased, or a reboot would bring it back. And checks run one at a time under a mutex.

**A fingerprint still works during a wait.** The wait exists because PINs can be guessed. The sensor has a lockout of its own, and refusing it would let anyone holding the phone lock its owner out for an hour.

**Testability seams.** `VaultKeyStore` and `BiometricHelper` are interfaces for the same reason `KeyProvider` is: `SharedPreferences` and `BiometricManager` do not exist on a JVM, and without the split the PBKDF2 code and the whole lockout state machine could only be tested on a device. The dispatcher and the clock are passed in too, so `UnlockGateTest` can put the hashing, the countdown and the time itself on one test scheduler.

**Raw PINs never reach a ViewModel field.** Entered digits live in the screen's `remember` state and are passed as call arguments only. Note `remember`, *not* `rememberSaveable` — saved instance state is written to disk by the framework, so a saveable PIN would be a plaintext PIN on disk.

**Changing the PIN replaces one of the two wrappings and nothing else.** The passphrase stays the same, so the database is not rewritten and the fingerprint copy keeps working. Three things make it safe, and each has a test:

- **The record and its salt are written in one `commit()`** (`writePinWrapping`). Written separately, being killed in between would leave the old record beside the new salt, and no PIN would ever open that vault again. A failed `commit()` has still changed the values in memory, so the old pair is put back.
- **The new record is opened before it replaces the old one.** This is the only operation that overwrites the only PIN copy of the key, and a bad copy would not be noticed until the next launch.
- **It asks who is there first**, through the same `UnlockGate` and lockout as everywhere else, or anybody handed an unlocked phone could lock the owner out. A fingerprint counts, which makes this screen the way back for somebody who has forgotten the PIN and still has their finger.

**The vault locks when the app has been off screen for as long as the user chose**: at once, or after 1 (the default), 5 or 15 minutes. There is no "never". `AutoLock` reads `LockSettings` each time the app leaves the screen. Two things follow from allowing "at once". A rotation leaves nothing on screen for a moment, so `onActivityStopped` is told whether the activity is only being replaced. And the lock screen can be composed while the app is still on its way out, when Android refuses to show a fingerprint prompt, so `LockScreen` waits for `withResumed` before it spends its one automatic prompt. Without that, coming back showed the keypad alone. `AutoLock` is driven by activity callbacks registered in `VaultKeeperApplication`, so the autofill activity counts too. It keeps a timer *and* a deadline, because Android freezes background processes and a frozen process runs no timers: the timer drops the key while the user is elsewhere, and `lockIfExpired()` compares clocks at each way in — an activity starting, `AutofillUnlockActivity.onCreate`, and the top of `onFillRequest`. **A new entry point must ask too.** The clock is `elapsedRealtime`, which counts through sleep and cannot be wound back in Settings.

**`PinManager` opens the session last.** The lock screen leaves the composition the moment the session opens and its ViewModel is cancelled with it, so anything after `session.unlock` in an unlock path might not run.

**`FLAG_SECURE` is set on every activity window, unconditionally.** `protectVaultWindow()` sets it before anything is drawn, and each activity calls that. It makes the OS refuse screenshots and screen recording — but the leak it actually closes is the **recents thumbnail**, which otherwise holds a picture of decrypted passwords in system storage, readable by anyone who picks up an unlocked phone. Verified on hardware: with it set, `adb exec-out screencap` returns a frame that is black everywhere the app draws, and `dumpsys window` shows `fl=…2100`, which carries `0x2000`.

It is deliberately **not** gated on `BuildConfig.DEBUG`. Gating is the obvious convenience — it would keep screenshots available during development — but it makes the build under development behave differently from the one users run, so anything the flag breaks (an OEM quirk, screen mirroring, Cast) would surface only after release. That is backwards for a security flag. Note what it does *not* affect: the accessibility tree is unchanged, so `uiautomator dump` still works and UI automation is unharmed; only pixel capture is blocked.

**Backups are off** (`allowBackup="false"`; the two placeholder rules XMLs were deleted). This is not a style choice — it fixes a fault observed on a real device. With backup on, Android uploaded `databases/vaultkeeper.db` **and** `shared_prefs/vault_keys.xml` (the wrapped SQLCipher passphrase) to Google's cloud, then auto-restored both on the next install:

```
BackupManagerService: restoreAtInstall pkg=com.vaultkeeper.app restoreSet=3ef4f305a6947fbd
[GmsBackupTransport] Got full restore package: com.vaultkeeper.app
```

The Keystore master key is non-exportable and device-bound, so it does *not* come back — leaving a vault whose passphrase can never be unwrapped, plus a copy of the encrypted vault sitting in a cloud backup. Every byte this app stores is vault data, so there is nothing left worth backing up.

**`VaultPassphraseProvider` recovers rather than crashing** when the wrapped passphrase cannot be unwrapped (restored blob, cleared app data, rotated key): it deletes the orphaned database and re-keys. Without it the first database open after a restore dies on `AEADBadTagException` every launch — a permanent crash loop, which is precisely what that device was primed to do before this was added.

## Credential UI

**Passwords are encrypted per field, in the repository.** `CredentialEntity.encryptedPassword` holds a base64 `EncryptedPayload`; `CredentialRepositoryImpl` is the only place that encrypts or decrypts, via the mappers in `data/repository/CredentialMappers.kt`. SQLCipher already encrypts the whole file, so this second layer buys one specific thing: the password stays sealed even while the vault is open and the rest of the row is readable. Two consequences to respect — the column is never searchable (its ciphertext changes on every write, because the Keystore key mints a fresh IV), and the mappers live in `data`, not `domain/model`, because they reference a Room type and domain must not depend on data.

**Reading a list never decrypts a password, and the types enforce it.** One Keystore decryption takes about 150 ms on a phone with a StrongBox chip. The list used to decrypt every row on the main thread to draw bullet characters: 40 entries froze an SM-S928B for 6.3 seconds on every unlock, and again on every search keystroke. Now `CredentialSummary` is what every list, search, match and autofill lookup returns, from `CredentialSummaryRow`, a projection that leaves `encrypted_password` out of the `SELECT`. `Credential` carries the password and comes only out of `getById` and `getAll`, which exists for export. Code that must work on either takes `CredentialInfo`. Measured on the same phone on 2026-12-27: list open in about 0.5 s including opening the database, search in 4 ms. **A new read that returns more than one row should return summaries.**

A revealed password lives in the screen's `remember` and is fetched through `RevealPasswordUseCase`, which answers null for a row that will not decrypt. Keystore calls run on the dispatcher passed to `CredentialRepositoryImpl`: `suspend` alone does not leave the main thread. Export and import still cost 150 ms per password on such a phone, off the main thread.

**One unreadable password must never cost more than itself.** `getById` and `getAll` return `StoredCredential`, which is `Readable` or `Damaged`; the second has everything but the password. It is a type and not an exception because it was an exception, and three callers did not catch it: editing the entry, saving a look-alike of it, and exporting the vault all crashed. So one bad row meant no backup of any of the others. Now the form opens with an empty password box and says why, the duplicate dialog counts the password as something an update would change, and an export writes the rest and names what it left out, shown as an error because that file is not a full backup.

**Notes and one-time code keys are sealed the same way, each on its own.** `encrypted_notes` and `encrypted_totp` are null when there is nothing, so `CredentialSummary` can say `hasNotes` and `hasTotp` without opening anything. Three rules follow:

- **Each can fail on its own, and a save must not finish the job.** `StoredCredential.unreadable` names what would not open, and `update(credential, keep)` leaves those columns exactly as they are. Without `keep`, editing the username of an entry whose notes could not be read would delete the notes.
- **Autofill never sees them.** `PickedLogin` is a username and a password and nothing else, because everything in it passes through the app being filled.
- **`TotpKey` refuses what it cannot do.** Counter-based keys and Steam's would give a code that looks right and fails. There is no QR scanner, because the camera would be a fourth permission.

**A hidden box has to say dots as well as draw them.** Material's `OutlinedSecureTextField` draws dots and hands the real text to every accessibility service on the phone. `SecretField` replaces what it says, and `SecretFieldTest` holds it to that. Use `SecretField` for anything secret.

**The generator works from a `PasswordRecipe`**, and its rules are in the constructor, so a recipe that cannot be followed cannot exist. `GeneratorSettings` remembers the last one, never a password made from it.

**The password check compares passwords without keeping them.** `PasswordAudit` turns each into a fingerprint under a random key and drops it, so fixing one entry re-reads one entry and not the vault, at 150 ms each. The fingerprints go when the vault locks; `PasswordCheckViewModel` watches the session for that, because it outlives its screen. Strength comes from `zxcvbn`, whose word lists some phones fail to load, so it is created on first use and a failure is something the screen says rather than a crash. The same account stored twice is not reuse. Whether a password has leaked cannot be known without the internet, and the screen says so.

**The backup reminder is only shown when it is true.** `BackupRules` counts entries changed since the last backup: with none it stays quiet however old the file is. The export records the time the vault was *read*, not when the file was written. An export that had to leave out an unreadable entry still counts: no backup could hold that entry, the screen has said so, and repairing it counts as a change. It is a card on the list and not a notification, which would need a permission.

**Do not encrypt in a ViewModel.** The DAO would happily accept a plaintext `String` with no compiler error, so every screen that writes would have to remember; one that forgets writes a readable password into the column. One class owning the boundary is what makes that unrepresentable.

**The list is one `combine()` of three flows** — the search query (through `flatMapLatest`, so a keystroke cancels the previous query and filtering happens in SQL), the view options, and the pending deletion. There is no `refresh()` anywhere in the app; a write to the vault redraws the list because Room re-emits. `CredentialDetailViewModel` observes its single row the same way, which is what fixed a stale-detail-screen bug after editing.

**Three flows, not five, and that is deliberate.** The sort order, the group filter and the group-on/off switch are one `ListOptions` object rather than three `MutableStateFlow`s. `combine` has typed overloads for two to five flows and a vararg fallback beyond that where every value arrives as `Any?` and has to be cast by hand — code that keeps compiling after someone reorders two arguments. Folding view options into one value keeps the pipeline at three however many switches the top bar grows.

**No screen is blank, or claims to be empty, before its data has been read.** The first read after an unlock opens the database and takes about half a second. Each of these screens has a flag for "read at least once" (`loaded`, or `stored` on the edit form), and shows `LoadingCards` or `LoadingFields` until it is set: grey shapes where the content will be, not a spinner. They fade in over 200 ms, so a read that takes a few milliseconds shows nothing and needs no timer. On the list, `loaded` waits for the rows **and** the groups, or the chip row would arrive late and push the list down. An empty `StateFlow` initial value means "not asked yet", so **a new screen that reads the vault needs the flag too**; without it the Groups screen told people they had no groups.

**Undo deletes nothing.** Swiping hides the row for four seconds via `pendingDeletion` and only then calls the use-case, so undo restores a row that was never removed and cannot fail. If the screen dies inside the window the delete is abandoned — the deliberate direction to fail for a vault.

**A row's swipe state must not be saved.** `rememberSwipeToDismissBoxState` saves it, and a list with keys gives it back to a row that returns. So an undone row came back as "swiped away", reported a new swipe, and was deleted a few seconds later. Found on 2026-12-27; undo had been checked by its button appearing, not by the entry still being there afterwards. `SwipeToDeleteTest` holds it now.

**A list at its top stays at its top.** A `LazyColumn` with keys holds on to the row that was first on screen, even at position 0, so a row that arrives above it is off screen. Sorting by "recently updated" hid the most recent entry, and undoing the deletion of the first row looked as if nothing had come back. `StayAtTop` corrects that for the credential and group lists, and a new order, filter or search also starts from the top. Somebody scrolled down keeps their place. A message shown inside a list has the same trap: the autofill picker scrolls up to its "can't be read" notice.

**Clipboard handling is shaped entirely by platform limits**, all in `SecureClipboard`:

- Since Android 10 (this minSdk), **reading** the clipboard needs window focus, and on Android 12+ `getPrimaryClip()` raises a "pasted from your clipboard" toast. So the clip is identified by its `ClipDescription` **label** — metadata only, no toast, and the password is never read back.
- **Clearing does not need focus.** This file and the code both used to say it did, and the wipe waited for the user to come back — so copying a password and switching to a browser, the ordinary case, never cleared it. `clearPrimaryClip()` is a write, and Android allows writes from the background.
- The price is that in the background it cannot see what it is clearing, so it clears **whatever is there**, including something copied since. In the foreground it looks at the label and leaves other clips alone. Copying a username cancels a pending wipe for the same reason.
- `EXTRA_IS_SENSITIVE` (API 33+, gated) keeps it out of Android 13's clipboard preview.
- **The 30-second wipe is application-scoped, not screen-scoped.** It lived in the detail ViewModel first, and pressing back cancelled `viewModelScope` — verified on device: the password still pasted 50 seconds later.
- **`ClipboardWipeJobService` is the backstop**, for when Android freezes or kills the process before the timer fires. The system runs it, so it survives both, but it is batched and lands late: with the process killed 9 seconds after copying, the clipboard was cleared between 48 and 59 seconds. It needs no permission, which an exact alarm or a foreground service would.

**Icons are hand-authored vector drawables in `res/drawable/ic_*.xml`.** `androidx.compose.material:material-icons-core` / `-extended` are discontinued — they stopped at **1.7.8 (Feb 2025)** while Compose here is 1.13.1, and Google's guidance is now to ship only the Material Symbols you use. There is deliberately no icons dependency; add new icons as vector XML.

**Time-dependent text needs a ticking clock.** "Updated 3 minutes ago" is derived from `System.currentTimeMillis()`, but a row only recomposes when its inputs change — and a stored credential does not change as time passes. Reading the clock inside the row froze each label at first composition, which on device produced a list where a newer entry claimed to be older than an older one. `CredentialListScreen` hoists `now` into state and ticks it every 30s, passing it down as an explicit input.

**A group is a row the user creates, not a name typed while saving a password.** `credential_groups` holds id, name and creation date; `credentials.group_id` is a foreign key to it. The first design stored the group as a *name on each credential* and let the credential form invent one by free text, which turned out to be the wrong feature: a group could not be made ahead of time, could not be renamed without rewriting every row carrying the name, could not be deleted at all — it simply evaporated when the last credential left it — and a typo produced a fourth group that looked real in every list. All three are ordinary expectations of a folder.

**Ids never leave the device; names do.** That was the original argument against a table, and it still holds — it just moves. The export writes group *names*, `ExportPayload.groups` carries every group including empty ones, and `GroupRepository.file` reconciles by name on arrival, reusing a group that is already there and creating the rest. So a backup restored into a vault that already has "Banking" files into that group rather than beside it, and no id ever crosses a device boundary.

**`ON DELETE SET NULL` is the delete policy, stated in the schema rather than remembered in Kotlin.** Deleting a group leaves its credentials alone as ungrouped rows, and SQLite enforces that on every delete path including ones written later by someone who never read this file. Managing folders must never be able to destroy a password — the same direction as the undo window and import's merge. `VaultSchemaTest` proves it against a real SQLCipher database rather than trusting it.

**Group names are canonicalised in `domain`, on create and rename.** `CredentialGroups.normalise` trims and collapses whitespace; `canonicalise` then matches an existing group differing only in case, so "banking" typed against "Banking" is rejected as the same group rather than forking one. It lives in domain because import is a second way names arrive, and a rule in a screen is a rule the other entry point skips. The unique index on `name` cannot stand in for it: SQLite compares case-sensitively by default and Room's `@Index` cannot ask for `COLLATE NOCASE`. Near-misses are deliberately *not* merged — "Prod" is not "Production", and a wrong merge is invisible and unrecoverable.

**The credential form has no group control until a group exists.** Not a disabled field, not a hint — nothing. Groups are made on the manage screen, so a picker here with an empty list would be a row the user cannot act on, pushing the fields they came for further down. Once groups exist it is a **selection-only** dropdown: "No group" plus what has been created, no typing and no "create new" entry, which is what stops a group from being invented by a typo the way it used to be.

**A credential arrives with its group attached**, through a `@Relation` on `CredentialWithGroup`, so section headers, the card badge, the detail row and the export writer all read `credential.group?.name` instead of each resolving an id against a separately observed list. Every DAO read returning it is `@Transaction`: Room satisfies a relation with a second query, and without that the credential rows and the group rows could be read either side of a write. Only `group?.id` is ever written back — a credential carrying a name is a read convenience, never an instruction to create or rename anything.

**The list offers sections and a filter because they answer different questions.** Sticky headers with counts answer "show me everything, arranged"; the chip row answers "show me only this one". `GroupFilter` is a sealed interface rather than a `String?` because the filter has three states — All, Ungrouped, and a specific group — and a nullable string can only carry two. It identifies the group **by id, not by name**, so renaming a group on the manage screen cannot silently empty the list behind it. Sections are always alphabetical with the ungrouped bucket last, deliberately not following the sort order: two of the four orderings are by timestamp, and "which group was updated more recently" has no useful answer.

**A group can vanish under an active filter** — deleted on the manage screen while the list sits behind it — leaving an empty list filtered by a chip that is no longer drawn. `CredentialListViewModel` reconciles by dropping back to `All`, hung off the `groups` flow rather than a collector in `init` so it runs only while the screen is watching; a collector in `init` would hold a database subscription open for the ViewModel's whole life and quietly defeat `WhileSubscribed`. The credential form does the same for its *selection*, because a group chosen there can be deleted while the form is open and saving against it would fail on the foreign key.

**Sections collapse, and the collapsed set lives in the ViewModel.** Unlike the revealed-password id beside it in the screen's `remember`, which *should* die with the composable, a collapsed group is a filing preference: it has to survive a rotation and a trip to the detail screen. Collapsing removes the rows from the lazy list rather than hiding them, so a collapsed group composes nothing. The set is keyed by `CredentialSection.key` (`g:<id>` / `u:`) so the ungrouped bucket collapses like any other section without needing a sentinel id.

**The header paints one background, and it must be `background` rather than `surface`.** A sticky header has rows scrolling underneath it, so it has to be opaque or it turns into unreadable overlapping text at exactly the moment it is working — but what it paints has to be the list's own backdrop, which is the Scaffold's `containerColor`. Those two roles are identical in many schemes and are emphatically not on the test device: Samsung's dynamic dark scheme resolves `background` to `#010102` and `surface` to `#17171A`, so a header backed with `surface` drew a visible grey band across an otherwise black list.

**It used to carry a second, inner `surfaceVariant` fill, and that was a mistake.** The fill was there to make the header read as a divider *between* groups rather than as another row. It achieved the opposite: the rows below are `Card`s, themselves a raised neutral, so a filled bar sitting among them read as one more card — and against a near-black list the two greys stacked into the odd-looking block a user reported. The separation now comes from colour and weight instead: the chevron and the name in the primary tint, which nothing else in the list uses. With no bar to sit at the end of, the count no longer needs a pill of its own either — a muted `onSurfaceVariant` label at the far end reads as a count, and one fewer filled shape is the point.

**`stickyHeader`'s no-index overload is deprecated in Compose foundation.** The current one takes the item index, so the content lambda must be written `{ _ -> … }`; the deprecated one carries `ReplaceWith("stickyHeader(key, contentType, { _ -> content() })")` and the obvious `stickyHeader { … }` compiles with a warning this project treats as a regression. Sections are added through a `LazyListScope` extension rather than a composable, so only visible rows compose — wrapping a section in a `Column` would compose the whole vault to draw ten rows. Header keys are prefixed `g:` and `u:` because a group id is a number a credential id could equally be.

**Counts are a `COUNT` in a `LEFT JOIN`, never a cached number.** The manage screen shows "Banking — 4 credentials" for every group at once; loading the credentials to group them in Kotlin would read the entire vault to draw a screen that shows no credential. `LEFT`, not `INNER`, so an empty group still appears on its own management screen.


**Duplicate detection asks its question in `domain`, so all three write paths get the same answer.** The rule in `CredentialMatching` is: *the usernames match, and either the site names match or the URL hosts match*. Requiring the username on both branches is what keeps it useful — two entries for github.com under different usernames are the normal case, a personal account and a work one, not a mistake. Blank never matches blank: absence is not evidence of sameness, or every unnamed entry would collide with every other one sharing a username.

**Hosts are normalised just far enough.** Scheme, userinfo, port, path, query and a leading `www.` come off, so `https://www.github.com/login` matches a bare `github.com`. Nothing deeper is stripped, and that restraint is the whole point: `dev.example.com` and `prod.example.com` must stay different hosts or duplicate detection would fight grouping, which exists to keep exactly that pair apart. It is hand-parsed rather than run through `java.net.URI`, which returns a **null host** for the scheme-less `github.com/login` users actually type and throws on input containing a space; `android.util.Patterns` is not an option at all, since domain stays free of Android.

**The query is split where the cost is.** `findByUsername` filters in SQL because equality on one column is selective and every row SQLCipher returns costs a page decryption — pulling the whole vault into Kotlin to compare four fields would read everything to find nothing, on every save. It returns summaries, because most people use one email address everywhere and "every row with this username" is then the whole vault; only the entry the dialog shows is decrypted, to say what an update would change. Host normalisation then happens in Kotlin, because `https://www.github.com/x` and `github.com` cannot be taught to SQLite without a second derived column to keep in step. Excluding the candidate's own id is what makes the check safe to run from the edit screen; without it every edit reports the row being edited as a duplicate of itself.

**Three buttons, not two.** "Update or skip" is the obvious pair and it is one short, because a legitimate near-duplicate exists in this app *by design*: the same username on the same host in two environments is what grouping is for. Without **Save anyway** that pair is unenterable, and a warning that cannot be overridden stops being a warning and becomes a rule users work around by renaming things.

**Update is offered on add and withheld on edit.** On add it is unambiguous — one stored row, and the typed values replace it, keeping that row's id and creation date so it is genuinely an update rather than a delete and re-add. While editing row A into something that collides with row B it could only mean writing A's values over B (leaving the edit unapplied) or merging the two, which silently deletes a credential. This app deletes nothing silently — see the undo window and import's merge — so edit gets the warning and the choice to proceed, not a destructive shortcut.

**The check runs on save, not per keystroke.** A warning that appears halfway through a username is noise, since the entry is not finished and cannot yet duplicate anything, and it would run an encrypted query on every character. The dialog also says *why* it matched and which fields an update would rewrite, because "this is a duplicate" with no reason is a claim the user cannot check — and when nothing differs it says so instead of offering a write that changes nothing.

**There is deliberately no index on `username`.** Adding one changes the schema and needs a migration, for a table whose realistic size is hundreds of rows.

**Verified on hardware** (SM-S928B, API 36, 2026-08-31, re-confirmed 2026-09-01 on the collapsed schema). The instrumented suite passes there, including the `ON DELETE SET NULL` check that no JVM test can make.

From the manual pass, on a vault created fresh on the device so it also covered first-launch PIN setup:

- The New Credential form carries **no group control at all** on a vault with no groups: Site name, URL, Username, Password. That was the requirement the redesign existed to meet.
- The overflow menu holds Manage groups and Backup and restore, rather than a fourth top-bar icon.
- A group created on the manage screen appears reading **"Empty"** and stays. Under the previous design an empty group could not exist at all.

Earlier, against the first (name-on-credential) design, the device run also established things that still hold because the rule did not change: host normalisation matched an entry saved as `https://github.com` against a candidate typed `https://www.github.com/login`; **Save anyway** produced the same-site, same-username pair in two different groups that the third button exists to allow; a second collision showed the ranking, the "would change the password" line and "1 other entry also matches."; and **Update** wrote onto the matched row and added nothing, leaving the untouched row's timestamp alone.

Also confirmed after the redesign: the picker appears once a group exists and lists "No group" plus what was created, selection only; collapsing a section rotates its chevron, removes its rows and keeps its count.

A second device pass (SM-S928B, API 36, 2026-09-01) closed the last two, on a vault created fresh through onboarding:

- **Duplicate names are rejected on both paths, case-insensitively.** Creating "banking" against an existing "Banking" put the field into its error state under the message `"Banking" already exists.`, and so did renaming "Work" to "BANKING" — the canonicalisation in `domain` really is reached from both, and the error clears as soon as the text changes.
- **Deleting a group keeps its credentials, visibly.** The confirmation reads "Its 2 credentials will not be deleted -- they move to Ungrouped", and after deleting "Work" its chip disappeared while GitHub and Gmail reappeared under Ungrouped, whose count went 1 → 3. That is `ON DELETE SET NULL` seen in the UI rather than only in `VaultSchemaTest`.
- The manage screen's "2 credentials" per group is the `LEFT JOIN` count, and the collapsed state of a section survived a trip to the manage screen and back — the ViewModel holding it, as intended.

**Import still merges without consulting this rule**, unchanged and deliberately. The matcher is where import would reach for it if that ever becomes wanted; the reasoning for leaving import alone is under "Encrypted export" below.

**Room is at `version = 3`, and version 1 is on people's phones.** `1.json` is what the first release created on 2026-09-03, so it can never change again, the number only goes up, and every step needs a migration. There is no `fallbackToDestructiveMigration`: a missing step **fails loudly when the database opens** rather than silently emptying a vault whose only other copy is an export file the user may not have made. (Four development versions were folded into version 1 before the release. That was possible exactly once.)

**Version 2 adds `autofill_links`, version 3 adds the notes and one-time code columns, and both steps are an `AutoMigration`.** Room compares the two schema files at compile time and writes the SQL itself, so it cannot disagree with either. Use one for anything that only adds. A step that has to *move* data needs a `Migration` written by hand and registered in `DatabaseModule`. Write that one *after* generating the new schema: `app/schemas/…/<n>.json` is the authority on the exact `CREATE TABLE`, foreign keys and index names, and a migration that disagrees is rejected on a user's device, not at compile time.

**Every step gets a test that starts from the real old schema.** `VaultMigrationTest` reads `1.json` and `2.json` from the test assets, where Room's plugin puts it, builds that database with those statements through SQLCipher, and opens it with the production configuration. It does not use `androidx.room:room-testing`, which died on `AbstractMethodError` here once. The step to version 2 was also checked the long way on 2026-12-27: the released code was built and used to make a vault, and the new build installed over it.

**`VaultSchemaTest` covers what a schema promises rather than how it got there**: `ON DELETE SET NULL` for groups, `ON DELETE CASCADE` for remembered places, and empty groups staying visible. It is the only proof that SQLCipher really enforces them.

## Encrypted export

The one way data leaves the device, and the one way it comes back. `presentation/backup/` holds the screen and ViewModel, `domain/export/` the contracts (`VaultExportCodec`, `DocumentStore`) and `security/export/` their implementations.

**Everything about this feature follows from one fact: the file leaves the device, and every other protection in the app does not.** Inside the app a 4-digit PIN is defensible because a non-exportable Keystore key binds it to this phone and a persisted, growing lockout caps guessing. An export file has no device binding, no counter and no hardware gate — an attacker holding it gets unlimited, parallel, offline guesses. So:

- **The KDF is PBKDF2-HMAC-SHA256 at 600,000 iterations**, six times the PIN path's 100,000. The gap is not an inconsistency: the PIN's low cost is affordable *because* device binding already makes offline attack impossible, and here it is not. 600,000 is the OWASP figure and the order Bitwarden and 1Password ship.
- **The passphrase minimum is 12 characters**, enforced in `ExportVaultUseCase` as well as the UI, and it deliberately is **not** the app PIN. PBKDF2 multiplies the cost of a guess; it cannot manufacture entropy nobody typed.
- **Argon2id was considered and rejected**, not overlooked. It is the better primitive, but `argon2kt` has been quiet since February 2025 and pulls `androidx.appcompat` into an app that deliberately runs on `FragmentActivity` with a plain Material theme, and Bouncy Castle's pure-Java Argon2 would add a ~9 MB jar to release builds that do not run R8. The KDF parameters live in the file header, so adding an Argon2id variant later is a new `algorithm` value, not a breaking change.

**The file is two lines of text**, not a packed blob:

```
line 1   {"format":"vaultkeeper.export","version":1,"kdf":{...salt,iterations...},"iv":"..."}
line 2   base64(AES-256-GCM ciphertext)
```

The header is plaintext on purpose — it leaks only that this is a VaultKeeper export and how expensive it was to key, exactly as age, PEM and KeePass headers do, and a salt is not a secret. Carrying the parameters *in* the file is what lets the iteration count be raised later without orphaning every backup already written.

**Line 1's raw bytes are the GCM additional authenticated data.** Most of the header is tamper-evident by accident — edit the salt or the iteration count and the derived key is simply wrong — but `format` and `version` feed nothing, so without AAD a file could be relabelled and still decrypt. The header bytes are serialised once and reused for both the line and the AAD; re-serialising for the second use would risk a different key order producing a header that fails its own check. `AesGcmVaultExportCodecTest` pins this by adding a single space to the header and asserting the decrypt fails.

**The passphrase is UTF-8 encoded before it reaches `PBEKeySpec`.** `PBEKeySpec` takes a `char[]` and leaves the char-to-byte conversion to the provider, and providers have historically disagreed — some encode UTF-8, some keep only the low byte of each char, which silently weakens a non-ASCII passphrase and makes the derived key implementation-dependent. Inside the app that is invisible; for a file meant to be reopened on another device, possibly on a different Android version, it is a file that stops opening. `deriveKey` pins the input to explicit UTF-8 bytes, and there is a test with Cyrillic and emoji in the passphrase.

**The result of an export or import is shown above the part of the screen that scrolls.** It used to be the first thing inside it, and the Import button is at the bottom of a page longer than the phone, so the answer appeared out of sight and an import that had worked looked like one that had done nothing.

**Export re-authenticates; import does not.** Export is the only action in the app that puts every password into a file, and the only one whose damage survives locking the phone again — an unlocked handset left on a desk is otherwise enough. `exportTo` can only write a sealed vault, and only a passed re-authentication produces one, so the gate cannot be skipped by reaching the write directly; a cancelled file picker calls `cancelExport()`, which discards it. Import only adds rows and reveals nothing, so gating it would be ceremony. The asymmetry follows the damage. Re-auth runs through the same `UnlockGate` as the lock screen, so the limit on wrong PINs is the same one. It did not use to be: this prompt counted wrong PINs and never acted on the count, so an unlocked phone was enough to guess the PIN without limit.

**The vault is sealed before the file picker opens, not after.** The picker can stay open longer than the auto-lock allows, and a lock takes the screen holding the typed passphrase with it. When sealing came after the picker, that produced "Use at least 12 characters" and an **empty file that looked like a backup**. Now what waits behind the picker is ciphertext, and an empty vault is caught before the picker creates anything. The picker request is a `Channel` collected only while the screen is resumed, because sealing takes about 150 ms per password on a StrongBox phone and the user may have left by then. If Android kills the app behind the picker the ciphertext is gone too; `exportTo` then says nothing was written rather than staying silent. Both cases were driven on an emulator on 2026-12-27.

**Import merges; it never replaces.** Every credential in the file is inserted as a new row and nothing existing is touched. "Restore" semantics that wipe first would be the only version of this feature that can destroy data, and would do so exactly when the user is least able to recover — they are importing because they are unsure where their passwords live. Importing twice leaves visible duplicates they can delete; the alternative is a silent permanent loss. Ids are not carried across (a row number is meaningless on the importing device); timestamps are.

**Passwords are re-encrypted with the importing device's Keystore key on the way in**, by the same mapper every other write uses — which is why import goes through `CredentialRepository.addAll` and not the DAO. `addAll` writes the logins and their remembered places in one transaction, so an interrupted import leaves the vault untouched rather than half-filled.

**Remembered places travel too**, as an optional `links` list on each credential. A signing certificate is the same on every phone, so they still hold on a new one.

**Notes and one-time code keys travel as optional fields**, the key as an `otpauth://` link, which other apps read too. An older install ignores them and imports the rest.

**Importing into an empty vault counts as a backup**, because the file just read holds everything there is. Into any other vault it does not.

**Groups travel in the file by name, and it needed no format version bump.** `ExportedCredential.group` is the group's name and `ExportPayload.groups` lists every group including empty ones — an empty group is still something the user made, and a backup that drops it has not restored their vault. Both are optional with defaults, and the reader already sets `ignoreUnknownKeys = true`, so a file written before groups existed still imports and a file written now still opens on an older build. Bumping `FORMAT_VERSION` would instead have made every new file unreadable to an older install for fields it can safely not know about. `GroupRepository.file`, shared with the CSV import, turns those names into this device's rows, reusing an existing group case-insensitively rather than forking one; groups are created before the credentials are inserted, so an interruption between the two leaves a few empty groups rather than credentials pointing at groups that do not exist.

**Testing is split three ways on purpose.** `AesGcmVaultExportCodecTest` covers the crypto and the format against the real implementation. `VaultBackupViewModelTest` fakes the codec so the re-auth gate, the merge semantics and the failure messages can be tested without paying the KDF cost. `VaultExportRoundTripTest` is the only one that pays it, wiring the real codec through both use-cases — because that seam is where a mistake would not surface at export time but months later on a new phone when the file is the only copy left.

Two test doubles were promoted to top-level classes so the suites cannot drift: `FakeCredentialRepository`, `InMemoryVaultKeyStore` and `FakeBiometricHelper` now sit beside `FakeKeyProvider`.

**Both directions are verified on hardware** (SM-S928B, API 36, 2026-08-30). The run confirmed several things JVM tests cannot reach:

- A short passphrase is rejected with `mCurrentFocus` still on `MainActivity` — the validation really does run *before* the prompt, so no fingerprint is spent on input that was never going to work.
- The re-auth gate is an in-app Compose dialog (focus stays on `MainActivity`, new window id); only tapping "Use biometric" hands off to `BiometricPromptRoot`. Both halves were exercised.
- `ACTION_CREATE_DOCUMENT` wrote `vaultkeeper-2026-08-30.vkx` (659 bytes) to Downloads, and the screen reset itself afterwards — banner shown, both fields cleared, button disabled.
- The file was pulled off the device and decrypted with the real codec against the passphrase typed on the phone: both credentials came back exactly, a null URL survived as null rather than `"null"`, no plaintext leaked anywhere in the file, a wrong passphrase returned `WrongPassphrase`, and adding one space to the header broke the AAD binding as designed.
- Import was then driven through `OpenDocument` on an emptied vault. A wrong passphrase produced "That passphrase does not open this file", left the vault untouched and **kept the file selected** so the passphrase could be retyped; the correct one reported "Imported 2 credentials" and the rows appeared with their passwords intact, re-encrypted under this device's Keystore key.
- **Timestamps round-tripped and ids did not**, visible in the UI without any instrumentation: the imported rows read "Updated 17 minutes ago", not "0 minutes ago". That is the `ExportPayload` contract holding end to end.

A caution for anyone repeating this: the picker shows the `.vkx` with a generic icon and no preview, which is the point of `application/octet-stream` — nothing claims or indexes a file full of passwords.

To repeat it, note that **`adb shell ls /sdcard/Download` shows nothing** under scoped storage — the file is only visible through MediaStore (`content query --uri content://media/external/downloads`), and `adb pull` of an absolute device path needs `MSYS_NO_PATHCONV=1` in Git Bash or the path gets rewritten to `C:/Program Files/Git/...`.

**The biometric branch of the re-auth gate has no JVM test.** `BiometricPrompt` requires a `FragmentActivity`, which cannot be constructed off a device, and Kotlin's non-null parameter check rejects a stand-in null at the call boundary — so the erased-null trick does not work here. `UnlockGateTest` declines the same path for the same reason. It is one line of code for both prompts, in `UnlockGate`, and it was driven with a simulated fingerprint on an emulator on 2026-12-27.

## Importing a CSV file

How somebody moves in from another password manager. `domain/csv/` reads the file, `ImportPasswordCsvUseCase` decides what to do with it, `presentation/csv/` is the screen. It is reached from the empty list and from Backup and restore.

- **It goes by the names in the header, not by which program wrote the file.** There is no standard for these files. The names were read from the exporters' own source on 2026-12-27, and `PasswordCsvTest` has a sample of each: Chrome, Firefox, Bitwarden, LastPass, 1Password, KeePassXC, Dashlane, Proton Pass, Apple Passwords.
- **What cannot be kept is counted and said**, before and after, because somebody moving in is about to delete the only other copy. Notes and one-time codes are kept. Codes that are counter-based or Steam's are not, nor are columns this app has no place for.
- **A login already here without its notes or code gets them from the file.** Notes or a code it already has are never replaced.
- **An exact copy of a login already here is skipped.** A backup is imported once; a CSV gets imported twice. If the password differs it is added beside the old one, because nothing here knows which is current. Nothing is ever overwritten. An entry with neither a name nor an address is compared too, by username and password, although the duplicate check ignores such entries; without that each import added it again.
- **The file is read again for the import, not kept from the preview.** The vault may lock in between, and a hundred readable passwords should not be waiting outside it.
- **It offers to delete the file and never does so by itself.** The file is unencrypted and may be the only copy of the notes. A provider may refuse, and then the screen says to delete it by hand.
- Chrome writes an app's login as `android://<certificate hash>@<package>`, which is exactly a remembered place, so it becomes one. See Autofill.

## Onboarding

The first screen a fresh install shows, and the first of the three destinations in `LockedGraph`. `presentation/onboarding/` holds three files: `OnboardingScreen` (pager, progress, skip, CTA), `OnboardingPages` (the five beats and their animations), and `OnboardingViewModel` (the live password generator behind page 3).

**It stores nothing to decide whether it has been seen.** The obvious design is a `has_seen_onboarding` boolean in preferences, and it is a second source of truth that can disagree with the first. `LockedGraph` already branches on `PinManager.isPinSet()`, so onboarding is simply its "no PIN yet" arm and flows into PIN setup: `onboarding → set_pin → list`. A vault existing *is* the record that onboarding happened, the two cannot desync, and clearing app data correctly shows it again. If a "show me that again" entry is ever wanted in the overflow, *that* is what needs a stored flag — and it would be additive.

**It is allowed ahead of the lock because there is nothing behind it yet.** Every destination in `VaultGraph` is downstream of an unlock, which is a security property the one-file layout exists to make auditable. Onboarding is not, and it is safe for a structural reason rather than a careful one: it composes before any key exists, so no amount of skipping, swiping or backing out of it can reveal anything. Both Skip and the final CTA land on `set_pin` and pop onboarding inclusively.

**Each page has something to do, not something to read.** A padlock that snaps shut; an animated PIN entry that opens it; the real generator behind a "Roll again" button; tappable group chips that filter a small stack of rows; and the export file's real two-line shape. The gamified frame around them is a segmented progress bar that stays lit once a page has been reached, a "Step N of 5" label, and a Skip in the top-right.

**The animations are keyed on `pagerState.settledPage`, never on `LaunchedEffect(Unit)`.** A pager composes pages before they are visible and keeps them composed after they scroll away, so an effect keyed on `Unit` plays the animation into an offscreen page and then presents a finished, static picture when the user finally arrives — the failure is invisible in a preview and obvious on a device. Keying on the settled page also replays the beat when a page is swiped back to. `settledPage` rather than `currentPage` because `currentPage` flips at the halfway point of a drag, which would start the animation while the page is still sliding.

**Page 3 runs the production `PasswordGenerator`, and that is the point of the page.** A canned string would teach the user nothing about what the app will actually hand them, and would be free to look better than the real thing. It is the only live thing anywhere in the flow. The sample is deliberately not copyable and never stored — it is attached to no site and there is not even a vault yet — so offering to copy it would put a password on the clipboard that nothing can use.

**The entropy figure is derived, not typed.** `PasswordRecipe.entropyBits` is `length × log2(alphabet)`, and `OnboardingViewModel.SAMPLE_ENTROPY_BITS` is that figure for the default recipe — 103 bits for 16 characters from 90. It is a property of the *process*, which is why it is a constant rather than a function of a password: scoring the output the way a strength meter scores a human-chosen password would report a lower number whenever a random draw happened to look tidy, for a password that is no weaker. `OnboardingViewModelTest` asserts the derivation rather than the literal, so widening a character class updates the screen instead of quietly making the quoted figure a lie.

**The padlock is drawn in a `Canvas`, and the shackle lifts as one unit.** There is no Material icons dependency in this project and an icon glyph could not be animated open and shut in any case. Arc and both legs are translated together so the legs keep their length and a gap opens beneath them; stretching the legs instead reads as the lock melting rather than opening. Page 2 reuses the real `PinDots` from `LockScreen`, so what is demonstrated is literally what the screen after next looks like.

**Two deliberate departures from the obvious.** The groups page has no "All" chip — four chips overflow a narrow phone in one row, and tapping the selected chip again already means "show everything"; the real list screen has the width for one and does carry it. And the backup page shows the file's actual two-line shape, a plaintext header above a scrambling base64 line, rather than a generic padlock: the header genuinely is not a secret, and drawing the whole file as opaque would misdescribe it. That scrambling line uses `kotlin.random`, not `SecureRandom`, and says so in a comment — nothing about it needs to be unpredictable, and reaching for the secure generator there would suggest to the next reader that it does.

**The groups page says groups are optional, because they are.** Its body used to open "Create a group first, then file credentials into it", which a reader took as a rule — nothing anywhere requires a group before a credential, and the credential form's own picker is labelled Optional and defaults to "No group". The page now reads "Groups are optional. Save credentials now, create a group later and file them in." A tour is the one place in an app where a casual phrasing becomes a rule the user believes, because it is the only place with no screen in front of them to contradict it.

**Verified on hardware** (SM-S928B, API 36, 2026-09-01), on a fresh install with the app uninstalled first so the first-run branch was genuinely taken:

- Each page rendered its own beat on arrival: page 1 with the padlock closed, page 2 with it open above four filled `PinDots` — the two endpoints of the shackle animation, each on the page that owns it — and the progress bar stayed lit for every page reached.
- Page 3 ran the real generator — a live 16-character sample above "103 bits of entropy", matching `SAMPLE_ENTROPY_BITS`.
- The page-4 chips filter: tapping "Banking" left Chase and Amex and hid the other two.
- The final CTA reads "Create your PIN" and lands on `set_pin`, and the chain, which then still ran `onboarding → set_pin → lock → list`, completed to an unlocked, empty vault. `PinManager.isPinSet()` being the only record means a later launch went straight to the lock screen with no intro.

## Autofill

The feature that decides whether this is a project or a daily app, and the app's third entry
point after `MainActivity` and `VaultKeeperApplication`. `domain/autofill/` holds the rules,
`autofill/` the Android side.

**Everything here follows from one fact: this is the first code another app can cause to run.**

- **The dropdown holds one row and nothing from the vault.** "Unlock vault" or "Choose a login",
  whether or not anything is saved for that app. Tapping it opens `AutofillUnlockActivity`: the real
  `LockScreen` if the vault is locked, then `AutofillPickerScreen`, where the user picks. Autofill is
  not a second door into the vault, it is the same door. `VaultAutofillService` never reads the vault.
- **It refuses to fill VaultKeeper itself**, and `protectVaultWindow()` keeps every other autofill
  service out of these screens too. The form for a new entry looks like a login page, so with Google's
  service switched on Android would have offered to store what is typed there in a Google account.
- **The picker says who is asking before it lists anything**: the site and the browser, or the app's
  name and package. That line is the protection against a look-alike app. VaultKeeper cannot tell
  whether an app is the bank it says it is, and the user can, if somebody shows them.

**The limitation that cannot be engineered away.** Matching an *app* is a heuristic — reversing
the first two labels of a package (`com.github.android` → `github.com`) plus a site-name match on
the brand label. The real fix is Digital Asset Links, which needs a network fetch of
`/.well-known/assetlinks.json`, and this app has **no INTERNET permission** — the single claim the
whole product rests on. Verification is therefore unavailable by construction, not merely
unimplemented. What stands in for it is that **nothing is ever filled without a tap**: a package
named `com.github.evil` can get GitHub entries *offered*, never filled.

**When nothing matches, the picker lists everything and says that nothing matched.** `AutofillMatching` still returns an empty list; the fallback is made one layer above it. It exists because the package heuristic misses a predictable class of app: ones whose brand is not their second package label. Measured against the real matcher, `com.google.android.gm` derives `google.com` and misses an entry called Gmail; `com.twitter.android` derives `twitter.com` and misses one called X; `com.microsoft.office.outlook` derives `microsoft.com`; `com.snapwork.hdfc` derives `snapwork.com`; `net.one97.paytm` derives `one97.net`. Banking apps are heavily represented, which is where autofill is worth most. Presenting that list *as if it had matched* would be the phishing-shaped mistake. Picking from that list can be remembered, so a miss happens once.

**A login can be remembered for a place, and that comes before any guessing.** The picker has a checkbox, "Suggest the login I pick for X next time", and saving a login remembers where it came from. `AutofillLink` is one such fact, in a table because it goes both ways: one Google login is used in a dozen apps, and an app can have two logins. The login's own page lists them under "Suggested in", where each can be removed. Three kinds, and the difference matters:

- **An app** is its package name *and* signing certificate. The name alone belongs to whoever installs it first.
- **A website** is its host and nothing else, the same in every browser. That is safe only because `AutofillTarget` believes recognised browsers alone about the site.
- **An app claiming a site nobody can check** is remembered as that app and that site together.

**The certificate may be missing, because Android hides the app being saved from.** An app being *filled* starts one of our activities, which makes it visible to us; one being *saved from* does not. So its name and certificate cannot be read, the form shows the package name and asks for a better one, and the link is stored with an empty certificate. `AutofillLinkRepository.recognise` fills both in the first time that login is picked there. **Do not solve this by widening `<queries>` or asking for `QUERY_ALL_PACKAGES`**: a list of every app on the phone is more than this app should know, and Google Play restricts that permission.

**Only a browser is believed about which website it is showing.** Any app can write `webDomain` into its own form, so a wallpaper app could claim to be github.com and be offered that login as a match. `AutofillTarget.identify` accepts the claim only from a package in `TrustedBrowsers` that is also signed with that browser's real certificate, since the name alone can be worn by a sideloaded app. For anyone else the claim is dropped from matching and shown to the user as something VaultKeeper cannot check. The list and certificates come from the one Google publishes for passkeys. Two consequences: a browser missing from the list is matched as an ordinary app, and **every package in it must also be in the manifest's `<queries>`**, or Android hides the browser and the check quietly answers no. `TrustedBrowsersTest` compares the two, and `SignatureBrowserVerifierTest` checks the certificates against the browsers installed on the device.

**The site is that of the page the password box is in**, not the first one named on the screen, so an embedded page is not filled as the page around it. That depends on the browser saying so: Chromium's web view was seen reporting only the main page's site for a box inside an embedded one.

**A believed web domain is used instead of the package, not alongside it**, and matched only on
exact host equality through `CredentialMatching.host` — the same normaliser duplicate detection
uses, so the two features cannot disagree about what "the same site" means, and `dev.example.com`
stays distinct from `prod.example.com`. Two consequences worth knowing: a credential saved with
**no URL will not match in a browser** (the brand-label fallback is package-only, deliberately,
because a domain is a precise signal and a package name is not), and matching by brand label from
a domain was rejected outright — `github.net` would otherwise be offered GitHub credentials.

**The API 33 split is real and unavoidable.** Android 13 deprecated `Dataset.Builder.setValue` in
favour of a `Field`/`Presentations` pair that is itself API 33, against `minSdk 29`. Both spellings
are needed; both live in `AutofillPresentations`, with the `@Suppress("DEPRECATION")` scoped to the
legacy one.

**The dataset row layout is a `RemoteViews`, inflated in the *asking* app's process.** That rules
out Compose, data binding, custom views and theme attributes — everything in
`res/layout/autofill_dataset.xml` is a literal. Its icon is `ic_autofill_badge`, **not** `@mipmap/ic_launcher`: the launcher icon is a 108dp adaptive icon whose background layer is meant to be masked by a launcher, and a RemoteViews masks nothing, so it rendered as an oversized indigo block bleeding out of the row. The badge is a self-contained 24dp tile reusing the same shield path. Keep labels short too — the fill UI sizes to the anchored field and truncates around fourteen characters, which is why the unlock row reads "Unlock vault" rather than "Unlock VaultKeeper". It carries `tools:ignore="UseCompatTextViewDrawableXml"`
because lint asks for an AppCompat attribute this app deliberately does not have and which could
not resolve in another process anyway. **The other app can read the row**, so the one sent back after a pick is labelled with the username it is about to be given, not with the entry's name.

**Testing splits where the framework does.** The matching rules and the field classifier are pure
objects in `domain` with JVM tests; `AutofillStructureParser`'s tree walk has none and never
will, because an `AssistStructure` has no public constructor. `AutofillFieldClassifierTest` pins
the three platform hint strings domain has to hardcode against `android.view.View` — legal in a
test because a `String` constant is inlined at compile time.

**Everything sent to the dropdown passes through the app being filled.** The framework delivers both the response and the activity's reply to that app's own process. The dropdown used to list the matching logins, so any app with a login form could read which accounts the user has, and with the "show everything" fallback that was every site and username in the vault. Earlier still the rows carried passwords. That is why choosing happens inside VaultKeeper. Checked on 2026-12-27 by searching the harness's memory: nothing from the vault in it with the picker open, and after a pick only that one username and password.

Three things about the `PendingIntent` matter: **every extra is always set, even to null**, because the app being filled does the sending and could supply one that was missing; it has a random `identifier`, because Android treats intents differing only in extras as the same one and a second form would cancel the first form's row; and the reply is marked ephemeral so the system does not keep a readable password after the vault locks. The authentication is set on the dataset and not on the response, because only then may the reply be a single dataset.

**`dagger.Lazy` is gone from both entry points and is no longer needed.** It was load-bearing while resolving a repository opened the database, which threw when the vault was locked and killed the process. Injecting `VaultConnection` opens nothing. The rule it stood for still holds in a new form: nothing may open the database except through `VaultConnection`.

**Enabling it is on the Autofill screen, in the list screen's overflow** (`Set up autofill` until it is
on). The screen reads live system state for Android and for Chrome, and has the switch for the offer to
save. There is deliberately **no way for the app to enable
itself**; Android requires the user to pick the service, and `AutofillSetup.enableIntent` only asks.
The menu entry is hidden entirely where the platform reports no autofill support.

**Verified on an emulator on 2026-12-27**, against the throwaway app in `tools/autofill-harness/` — which exists because there was no other way to do it.
An autofill service only runs inside *other* apps, and this one refuses its own package, so the
fill path cannot be exercised from within VaultKeeper. Both branches were driven:

- **Vault locked** — one row reading "Unlock vault", then the real lock screen, then the picker, by
  PIN and by fingerprint. Picking filled both boxes.
- **Vault already unlocked** — "Choose a login", then the picker with no challenge.
- **Apps that lie** — one claiming to show github.com, and one doing it under Firefox's package name
  with the wrong signature. Neither was offered the GitHub login as a match, and both got the warning.
- **Left alone until the lock time** — the picker locks with the vault. The row may still say "Choose a
  login", because Android keeps the old answer; tapping it asks for an unlock.

The harness is `com.github.testharness`, which reverses to `github.com` and so matches a credential
saved with that URL. The fill path was also driven on hardware on 2026-09-02, before the picker.

**Chrome fills from VaultKeeper once the user tells it to, and not before.** This file used to call
Chrome a dead end, which stopped being true with Chrome 135. The setting is *Autofill using another
service*, in Chrome's own settings, and it is off by default; with it off, `dumpsys autofill` reports
`No sessions`. With it on, the row, the picker ("Signing in to localhost, in Chrome") and the fill all
worked with no change here, on an emulator on 2026-12-27 with Chrome 133 and the feature switched on
by flag. An app can read whether it is on, from
`content://com.android.chrome.AutofillThirdPartyModeContentProvider/autofill_third_party_mode`
(column `autofill_third_party_state`; Chrome 159 on the test phone answers 0). `ChromeAutofill`
reads it, and the Autofill screen says which of the four states it is in and opens Chrome's settings.
Saving from a web page works the same way, and was checked on the same emulator.
That Chrome tells Android nothing when the password box is touched, so the row only appears at the
username box. In ordinary apps either box brings it up. Whether current Chrome still does this has not
been checked.

One dead end is recorded so nobody repeats it:

- **The Settings Wi-Fi password field is marked not-autofillable** by the platform, so it raises no
  request either.

Note also that this device has a second user (150, Samsung Pass) that `adb` cannot write settings for — `settings put secure autofill_service` only
takes effect for the user `am get-current-user` reports.

**Saving goes through the app's own form.** Android asks its question, and only a yes brings the login
here. `AutofillSaveActivity` is the lock screen followed by the credential form with the boxes filled
in, so a login that arrives this way passes the same checks as one typed by hand, and there is no second
way of writing to the vault. Updating an entry from here changes its password, and its address if it had
none; the name and group the user chose stay. What is easy to break:

- **The password never goes into an `Intent`**, which the system may write down. `PendingLogins` keeps
  it in memory for up to a minute and the intent carries a random token. If the process dies in between,
  the login is gone and a toast says it was not saved.
- **The service opens the screen itself if Android has not after a second.** Android launches the sender
  from the login screen of the *other app*. That has usually closed by then, and after about ten seconds
  it has been cleared from memory and the launch is dropped with no error: Save is tapped and nothing
  happens. Allowing background starts on the `PendingIntent` does not help: it was tried, and nothing is
  ever launched for it to allow. A bound autofill service may start activities from the background.
- **`SaveInfo` needs `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE`**, or a form that is swapped out without its
  screen closing never asks. A page with only a username gets `FLAG_DELAY_SAVE`, which carries it over to
  the password page of a two-step login.
- **`passwordAuto` is a password.** Android puts that hint on a password box whose app gave none. Until
  2026-12-27 it was taken for a hint about something else, so those apps were neither filled nor saved
  from.
- **The save screen is listed in recents** and has a task of its own. The login exists nowhere else until
  it is saved, so somebody who goes to look something up must be able to come back. It locks like
  everything else, and the login is still there after unlocking.
- **It has no Generate button.** The password is one the other side already knows.

## Updates

The app asks Google Play whether there is a newer version, when the list is on screen after an unlock.
`domain/update/` holds the rule about how often, `update/` everything that touches Google's library, and
`presentation/update/` the ViewModel and the card.

- **The app still cannot go online.** The library binds to the Play Store app on the phone, which does the
  looking up and the downloading. It adds no permission; check the merged release manifest after
  changing its version. It needs no `<queries>` entry either, because Android always lets an app see the
  one that installed it.
- **"No data collected" is no longer ours to say.** Google writes that device details, the app's version and
  its installed parts are collected when this library is used, and that declaring it is up to the developer.
  The Data safety form says so since 2026-12-28: *Other app performance data*, collected and not shared,
  encrypted, not ephemeral, required, for app functionality. Google names no data type for this library, so
  that one is a best fit; sharing, encryption and retention are what its in-app updates guide states. The policy
  and the listing must not claim more than the form does.
- **It is the only thing in the app that is not open source.** To take it out, delete `update/` and
  `UpdateModule`, and what uses them.
- **Google's question at most once a week, whatever the answer was**, and only on the list: never over the
  lock screen, a form or an autofill request. Written down when it is shown, because the vault can lock
  behind it and take the answer along.
- **The flexible kind only.** The immediate kind covers the screen until the update is done, and somebody who
  needs a password now cannot wait for that.
- **A finished download waits for a tap on Restart.** Android has to close the app to replace it.
- **Every failure is silence.** Debug builds, sideloaded builds and phones without the Play Store all answer
  with an error.
- **Only a version that has this can offer the next one.** So nobody on 1.0 is told about 1.1, and the first
  real question comes with version 3. Until two versions with it are on Google Play it can only be tried
  against `FakeAppUpdateManager`, which `PlayAppUpdatesTest` does, or through internal app sharing.
- Checked on an emulator on 2026-12-28: the minified release reaches the real Play Store app and gets its
  answer, which was that there is nothing newer. Google's own question has not been seen yet.

## Conventions

Each source file opens with a `// LEARN:` block explaining the role the file plays and why its layer boundary exists. Keep that up when adding files, and keep it specific — the notes exist to explain non-obvious design choices, not to restate what the code says.
