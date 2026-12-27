package com.vaultkeeper.app.autofill

import android.content.Context
import android.content.pm.PackageManager
import com.vaultkeeper.app.domain.autofill.AppSigners
import java.security.MessageDigest
import java.util.Base64

// LEARN: Reads who signed an installed app, which is what a remembered login is tied to.
//
// Android hides other apps from this one, and makes an exception for an app that has opened one of
// its screens and is waiting for the answer. An app being filled does that. An app being saved from
// does not, so there the usual answer is that nobody knows. See AutofillLink for what becomes of it.
class InstalledAppSigners(private val context: Context) : AppSigners {

    override fun certificatesOf(packageName: String): List<String> {
        val signing = try {
            context.packageManager
                .getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } ?: return emptyList()

        // Signed by several developers at once, which is rare and is not the same as having changed
        // keys. All of them together are the identity, so matching just one must not be enough.
        if (signing.hasMultipleSigners()) {
            return listOf(
                signing.apkContentsSigners.map { digest(it.toByteArray()) }.sorted().joinToString("+"),
            )
        }
        // The history runs from the oldest key to the one in use.
        return signing.signingCertificateHistory.orEmpty().map { digest(it.toByteArray()) }.reversed()
    }

    private fun digest(certificate: ByteArray): String =
        Base64.getUrlEncoder().encodeToString(MessageDigest.getInstance("SHA-512").digest(certificate))
}
