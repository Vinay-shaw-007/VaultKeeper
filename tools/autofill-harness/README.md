# Autofill test harness

A throwaway app whose only purpose is to be *filled by* VaultKeeper, and to give it logins to save. It is not part of the app
build — `settings.gradle.kts` at the repository root does not include it, and nothing here ships.

## Why it has to exist

An autofill service only ever runs inside **other** apps, and `VaultAutofillService` deliberately
refuses requests from its own package, so there is no way to exercise the fill path from inside
VaultKeeper. The two obvious third-party targets do not replace it:

- **Chrome only asks other password managers when it is told to.** Until "Autofill using another
  service" is chosen in Chrome's settings, `dumpsys autofill` reports `No sessions` with a login form
  focused. With it chosen, VaultKeeper fills web pages, which was checked on 2026-12-27. That tests
  web pages in a browser, not a form in an app.
- **The Settings Wi-Fi password field is marked not-autofillable** by the platform, so it raises no
  request either.

That leaves real apps with real accounts, which is not something to test against. Hence this.

## How it works

The package name is the whole trick. `com.github.testharness` reverses to `github.com` under
`AutofillMatching`'s package heuristic, so a credential stored with the URL `https://github.com`
matches it and one stored for `mail.google.com` does not — which makes the *filtering* observable
rather than just the filling.

The form is two `EditText`s built in code, with `AUTOFILL_HINT_USERNAME` and
`AUTOFILL_HINT_PASSWORD` set explicitly, so the classifier's strongest signal is exercised. There
are no layout or theme resources to get wrong, and nothing is ever submitted anywhere.

Signing in closes the screen, which is what makes Android ask about saving. Other kinds of login are
chosen with an extra, because each of them reaches the service differently:

```
adb shell am start -f 0x10008000 -n com.github.testharness/com.github.testharness.LoginActivity --es form <kind>
```

| `form` | What it is |
| --- | --- |
| none | Username and password, then the screen closes |
| `swap` | The same, but the form is replaced and the screen stays |
| `steps` | Username on one page, password on the next |
| `change` | A change of password: old, new and new again, with **no hints** and no username |

The last one found a real fault. Android marks a password box its app gave no hint with one of its
own, `passwordAuto`, and VaultKeeper took that for a hint about something else.

`-PharnessId=net.one97.testbank` builds the same app as "Test Bank", whose package name leads to no
website. That is the case where nothing matches and the choice has to be remembered.

## Running it

```
cd tools/autofill-harness
cp ../../local.properties .          # or set ANDROID_HOME
cp -r ../../gradle/wrapper gradle/ ; cp ../../gradlew ../../gradlew.bat .
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Make VaultKeeper the provider first, for the user `adb shell am get-current-user` reports:

```
adb shell settings put secure autofill_service \
  com.vinayshaw.vaultkeeper.debug/com.vaultkeeper.app.autofill.VaultAutofillService
```

Then, with a credential saved for `https://github.com`, launch the harness and tap Username.
**Uninstall it when done** — `adb uninstall com.github.testharness`.

The wrapper and `local.properties` are deliberately not committed; copy them from the root as
above. That keeps this directory to five small source files.

## What a passing run looks like

With the vault **locked**: one row reading `Unlock vault` → tapping it opens
`AutofillUnlockActivity` with the real lock screen → PIN or fingerprint → a list inside VaultKeeper
headed by this app's name, with `GitHub` in it → tapping that fills both fields.

With the vault **already unlocked**: the row reads `Choose a login` and the list opens directly.

In both cases only the matching credential is listed, with the rest behind `Show all logins`.

Typing a login that is not in the vault and tapping `Sign in` brings up Android's question. `Save`
opens VaultKeeper, locked if it was locked, with the boxes filled in. Try it once after waiting ten
seconds or more: by then Android has cleared this app away and no longer opens the screen itself.
Signing in with a login VaultKeeper has just filled must *not* ask.
