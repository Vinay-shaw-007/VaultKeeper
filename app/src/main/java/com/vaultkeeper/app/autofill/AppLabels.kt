package com.vaultkeeper.app.autofill

import android.content.Context
import android.content.pm.PackageManager

/**
 * The name of an app, as its icon is labelled, or null if it cannot be seen.
 *
 * Android hides most other apps from this one. It makes an exception for an app that has opened one of
 * its screens and is waiting for the answer, which an app being filled does and an app being saved
 * from does not.
 */
internal fun Context.labelOf(packageName: String): String? = try {
    packageManager.getApplicationInfo(packageName, 0).loadLabel(packageManager).toString()
} catch (_: PackageManager.NameNotFoundException) {
    null
}
