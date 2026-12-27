package com.vaultkeeper.app.security

import android.app.Activity
import android.view.View
import android.view.WindowManager

// LEARN: What every window that can show something from the vault asks of Android, in one place, so
// that a new activity has one thing to call and nothing to remember.
//
// FLAG_SECURE buys two things. The OS refuses to screenshot or screen-record the app, and, the one
// that actually leaks otherwise, vault content is not captured into the recents thumbnail, which is a
// picture of decrypted passwords sitting in system storage for anyone who picks up an unlocked phone.
//
// It is deliberately *not* gated on BuildConfig.DEBUG. Gating would mean the build under development
// behaves differently from the one users run, so anything the flag breaks (an OEM quirk, screen
// mirroring, Cast) would surface only after release. The cost is that store screenshots cannot be
// captured while it is set. Retaking the ones in playstore/screenshots/ means removing it for a while.
//
// The second line keeps this app's own boxes away from the phone's autofill service. The form for a
// new entry is a username above a password, which is what a login page looks like, so with Google's
// service switched on Android would offer to store what is typed here in a Google account. Refusing
// inside VaultAutofillService is not enough: that is only asked when it is the service chosen.
fun Activity.protectVaultWindow() {
    window.setFlags(
        WindowManager.LayoutParams.FLAG_SECURE,
        WindowManager.LayoutParams.FLAG_SECURE,
    )
    window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
}
