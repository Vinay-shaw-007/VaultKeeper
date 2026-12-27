# VaultKeeper

An offline Android password manager. No account, no sync, no server, and no
`INTERNET` permission — not as a policy, but as a property of the manifest that
anyone can verify in ten seconds.

Vault data never leaves the device except through a file the user explicitly
exports and chooses the destination for.

The complete permission list in the merged release manifest is three entries, two
of which come from `androidx.biometric` and one from AndroidX's own plumbing:

```
android.permission.USE_BIOMETRIC
android.permission.USE_FINGERPRINT
com.vinayshaw.vaultkeeper.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION
```

Google Play adds a fourth when it delivers the app, `com.android.vending.CHECK_LICENSE`, for its own
check that the app was installed from the store.

There is nothing there that can reach a network. When the app looks for a newer version of itself, it
asks the Play Store app on the phone, and that is the one that goes online.

## Status

Live on Google Play closed testing as `com.vinayshaw.vaultkeeper`. Release
`1 (1.0)` cleared review on 3 September 2026 and is installable by invited
testers in India. R8 is enabled and verified end to end on hardware, and the
[privacy policy](https://vinay-shaw-007.github.io/vaultkeeper-privacy/) is
published. The copy in `privacy/` is ahead of it and describes the next release.

Google has not granted production access yet, so the closed test goes on. The code on `dev` is version `2 (1.1)`, which
has not been uploaded. `main` is what is in production.

## What it does

- Add, view, edit and delete credentials, with live search and four sort orders
- User-created groups, shown as filter chips and as sectioned, collapsible headers
- Notes and one-time codes (TOTP) on an entry, each encrypted like the password. The key for the
  codes is typed or pasted. There is no QR scanner, because that would need the camera permission
- Duplicate detection on save, with an explanation of *why* two entries matched
- A password generator: 16 characters from a 90-character alphabet (103 bits) unless you choose
  otherwise, from 4 to 64 characters, with a switch for each kind and one to leave out look-alikes
- A check for passwords used more than once and passwords that are easy to guess. It runs on the
  phone, so it can't say whether a password has turned up in a leak
- A reminder on the list when logins are in no backup. It can be switched off
- Encrypted export and import, for moving a vault to a new phone
- Import from another password manager's CSV file: Chrome, Firefox, Bitwarden, LastPass, 1Password,
  KeePassXC, Dashlane, Proton Pass and Apple Passwords, with their notes and one-time codes. Logins
  already in the vault are skipped, what could not be kept is counted, and the unencrypted file can be
  deleted from the same screen
- App lock: PIN or Class 3 fingerprint, locking itself when the app leaves the screen: at
  once, or after 1, 5 or 15 minutes. The PIN can be changed in Settings. Five wrong PINs start a wait that grows from 30 seconds to an hour, and restarting
  the app or the phone does not shorten it
- A five-page first-run introduction
- A question from Google Play when there is a newer version, at most once a week. It downloads in the
  background and is installed when you say so
- An autofill service that fills logins in other apps, behind the same lock. You pick the
  login inside VaultKeeper, so the other app only ever learns the one you chose. It can remember
  that choice and suggest the same login there next time
- Saving a new login from another app or a web page. Android asks, and VaultKeeper shows it to you
  to check before anything is stored

One limit on the autofill worth stating plainly. **Chrome does not ask other
password managers until it is told to**: choose "Autofill using another service" in
Chrome's own settings, and VaultKeeper fills web pages there too. Chrome 135 and later
have that setting, and it is off by default. The Autofill screen reads it and opens the
right page in Chrome.

A password being saved never travels in an `Intent`, which the system is free to write
down. It waits in this app's memory for at most a minute, and the `Intent` carries a
random token.

## How it is protected

The unlock is cryptographic, not cosmetic. There is no "unlocked" boolean the app
decides while the decryption key stays usable regardless.

**Storage.** The Room database is opened through SQLCipher, so the file is
encrypted at rest. On top of that, each password, note and one-time code key is
separately encrypted with AES-256-GCM before it is written, so it stays sealed even
while the vault is open and the rest of the row is readable.

**The passphrase is wrapped, never derived.** An Android Keystore key cannot
export its own bytes — `getEncoded()` returns null by design. So the 32-byte
SQLCipher passphrase is generated once from `SecureRandom` and stored twice, under
two independent wrappings:

```
passphrase_by_pin = masterKey.encrypt( PBKDF2(pin, salt).encrypt(passphrase) )
passphrase_by_bio = authBoundPublicKey.encrypt(passphrase)
```

Unlocking *is* the decryption. A wrong PIN fails AES-GCM's authentication tag and
yields nothing. The unwrapped passphrase exists only in memory, and the database
cannot be opened without it.

**The PIN path is wrapped twice on purpose.** PBKDF2 over a 4-digit PIN is 10,000
possibilities and would fall to an offline attack instantly. The outer
device-bound Keystore layer means a stolen file — a cloud backup, a forensic image
— cannot be attacked at all, which forces guessing onto the device, where the
persisted lockout applies.

**Biometric enrolment costs a shortcut, never data.** The biometric wrapping uses
an auth-bound key *pair*, so enrolment happens silently with the public half and
only unwrapping needs a fingerprint. If fingerprints change, Android destroys that
key — and the PIN wrapping is an independent copy of the same passphrase, so the
vault still opens.

**Exports are keyed far more expensively than the app is**, because the file
leaves the device and every on-device protection stops applying. PBKDF2-HMAC-SHA256
at 600,000 iterations, a 12-character minimum passphrase, AES-256-GCM with the
plaintext header bound in as additional authenticated data.

**Other deliberate choices.** Android backup is off, so the vault is never uploaded
to Google's cloud. `FLAG_SECURE` blocks screenshots and keeps vault content out of
the recents thumbnail. Root detection gates the activity. Copied passwords are
wiped from the clipboard after 30 seconds, including while another app is in front;
if Android has stopped VaultKeeper by then, it can take up to a minute or so.

## Building

Requires a `local.properties` with `sdk.dir` (or `ANDROID_HOME` set). Run from the
repository root; PowerShell uses `.\gradlew.bat`.

| Task | Command |
| --- | --- |
| Debug APK | `.\gradlew.bat assembleDebug` |
| Install on a device | `.\gradlew.bat installDebug` (installs `com.vinayshaw.vaultkeeper.debug`) |
| Unit tests (JVM) | `.\gradlew.bat testDebugUnitTest` |
| Instrumented tests (needs a device) | `.\gradlew.bat connectedDebugAndroidTest` |
| Lint | `.\gradlew.bat lintDebug` |
| Everything | `.\gradlew.bat build` |

Two traps worth knowing before you hit them:

- **`build` does not compile the instrumented tests.** After changing an entity, a
  DAO, or anything `app/src/androidTest` touches, run
  `.\gradlew.bat compileDebugAndroidTestKotlin` as well — and run it *after* any
  deletion, since a green compile only proves the code that exists agrees with itself.
- **Uninstalling takes the vault with it** — database, wrapped passphrase and
  Keystore entries, whose master key is non-exportable and does not come back.
  `connectedDebugAndroidTest` does exactly that as ordinary AGP teardown. The
  debug build type carries `applicationIdSuffix = ".debug"`, so it can only ever
  remove `com.vinayshaw.vaultkeeper.debug`, never a release install sitting beside
  it — which is the point of the suffix.

Every push to `dev` or `main` is built, tested and linted by GitHub Actions, from
`.github/workflows/build.yml`. It has no secrets, so its release build is unsigned.

Release builds need signing properties in `~/.gradle/gradle.properties`; without
them the build still succeeds and simply produces an unsigned APK.

## Layout

Single Gradle module, MVVM over three layers, with the dependency arrow pointing
inward — presentation depends on domain, data depends on domain, domain depends on
neither.

The Kotlin namespace is `com.vaultkeeper.app` and the applicationId is
`com.vinayshaw.vaultkeeper`. They differ deliberately: the first is the compile-time
package every source file declares, the second is the install identity Google Play
binds to, and only the second had to move when the original name turned out to be
taken. Nothing in the app hardcodes its own package — the autofill code reads
`context.packageName` — so the change touched one line of build configuration and
no source at all. That is also why the third permission above is prefixed
`com.vinayshaw.vaultkeeper` while every class is still `com.vaultkeeper.app`.

```
domain/        models, repository interfaces, use-cases, CSV reading, one-time codes, password
               rules, export and autofill contracts
data/          Room entities, DAOs, database and its migrations, repository implementations
presentation/  navigation, lock, credential list/form/detail, backup, CSV import, groups,
               password check, settings, autofill, onboarding
security/      Keystore, passphrase wrapping, PIN, biometrics, clipboard, export codec
autofill/      the autofill service, its unlock and save activities, structure parsing, browser
               and app checks
di/            Hilt modules
```

The repository *interface* lives in `domain` and its implementation in `data`, so
use-cases compile and test with no Room or SQLCipher on the classpath.

## Documentation

`CLAUDE.md` is the detailed engineering reference: the full crypto design and the
reasoning behind it, the AGP 9 build conventions, the platform constraints that
shaped each decision, and the things that have already gone wrong once.

## Licence

Proprietary — all rights reserved. See [LICENSE](LICENSE).

The libraries it is built with keep their own licences. They are listed in the app
under Settings, from `OpenSourceNotices.kt` and the texts in `app/src/main/res/raw`.
