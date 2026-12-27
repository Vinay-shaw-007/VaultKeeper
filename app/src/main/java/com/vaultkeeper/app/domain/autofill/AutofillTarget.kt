package com.vaultkeeper.app.domain.autofill

// LEARN: Who is asking to be filled, reduced to the two things that decide whose password may go in.
// The Android side hands over an AssistStructure -- a tree of view nodes carrying sizes, ids, text
// and autofill hints -- and none of that belongs in domain, which stays free of Android so the
// matching rules below it can be tested on the JVM.
//
// It carries no field ids, because *which* boxes get filled is a question for the Android layer,
// while *whose password may go in them* is a security question that belongs here.
//
// The constructor is private so that a website can only get in here through [identify], which asks
// whether the app is entitled to name one. AutofillMatching believes this type completely, and what
// it must never be given is a claim nobody checked.
@ConsistentCopyVisibility
data class AutofillTarget private constructor(
    /** The app asking. Always present, and supplied by Android rather than by the app. */
    val packageName: String,

    /** The site a recognised browser is showing, or null for everything that is not a browser. */
    val webDomain: String?,

    /**
     * The site an app that is *not* a recognised browser says it is showing.
     *
     * Never matched on. It is kept so the user can be told what was claimed and why nothing was
     * suggested for it. Plenty of honest apps end up here: any app with a web page inside it does.
     */
    val unverifiedDomain: String?,

    /** Whether the app is a recognised browser, which says nothing by itself about who is asking. */
    val isBrowser: Boolean,

    /**
     * Who signed the app, newest first, or empty if Android would not say.
     *
     * More than one when its developer has moved to a new key. Android checked the chain between
     * them when the app was installed, so each is as good as the others.
     */
    val certificates: List<String>,
) {
    companion object {
        /** Works out who is asking. [claimedDomain] is whatever the app wrote into its own form. */
        fun identify(
            packageName: String,
            claimedDomain: String?,
            browsers: BrowserVerifier,
            signers: AppSigners,
        ): AutofillTarget {
            val claim = claimedDomain?.trim()?.ifEmpty { null }
            val trusted = browsers.isTrustedBrowser(packageName)
            return AutofillTarget(
                packageName = packageName,
                webDomain = claim.takeIf { trusted },
                unverifiedDomain = claim.takeUnless { trusted },
                isBrowser = trusted,
                certificates = signers.certificatesOf(packageName),
            )
        }
    }
}

/** Whether the app installed under a package name really is the browser of that name. */
fun interface BrowserVerifier {
    fun isTrustedBrowser(packageName: String): Boolean
}

/**
 * Reads who signed an installed app, newest certificate first.
 *
 * Each is the SHA-512 of the certificate in URL-safe Base64 with padding. The choice is Google's:
 * it is how Chrome writes an app down when it exports passwords, so a login imported from there can
 * be compared with an app on this phone.
 */
fun interface AppSigners {
    fun certificatesOf(packageName: String): List<String>
}
