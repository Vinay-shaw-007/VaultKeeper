package com.vaultkeeper.app.autofill

import android.content.Context
import android.content.pm.PackageManager
import com.vaultkeeper.app.domain.autofill.BrowserVerifier
import com.vaultkeeper.app.domain.autofill.TrustedBrowsers

// LEARN: Compares the certificate an installed app is signed with against the one its real publisher
// uses. TrustedBrowsers explains why the name alone is not enough.
//
// hasSigningCertificate rather than reading the certificates and comparing them here: it also
// accepts an app whose publisher has moved to a new key, by following the proof of rotation that
// Android checked when the app was installed. For an app that is missing, or hidden from this one,
// it answers false.
class SignatureBrowserVerifier(private val context: Context) : BrowserVerifier {

    override fun isTrustedBrowser(packageName: String): Boolean =
        TrustedBrowsers.certificatesOf(packageName).any { certificate ->
            context.packageManager.hasSigningCertificate(
                packageName,
                certificate.hexToByteArray(),
                PackageManager.CERT_INPUT_SHA256,
            )
        }
}
