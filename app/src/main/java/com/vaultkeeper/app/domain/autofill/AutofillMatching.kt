package com.vaultkeeper.app.domain.autofill

import com.vaultkeeper.app.domain.model.CredentialInfo
import com.vaultkeeper.app.domain.model.CredentialMatching

// LEARN: Which stored credentials may be offered to the app that is asking. This is the security
// boundary of the autofill feature, which is why it is a pure object in domain with no Android on
// its classpath: it is the one part of autofill that can be exhaustively tested on the JVM, and it
// is the part where a mistake hands a password to the wrong app.
//
// Two rules do most of the work.
//
// **A browser's web domain wins outright.** When a browser fills a login form it reports the site
// while keeping its own package name, so Chrome on github.com arrives as packageName
// "com.android.chrome" with webDomain "github.com". Matching the package there would offer
// whatever the user has saved under "Chrome" on every site they visit, so the domain is used
// *instead of* the package rather than alongside it. Only a recognised browser can put a value
// there: AutofillTarget.identify is the one way to make a target, and it checks.
//
// **This object never falls back.** An unrecognised caller gets an empty list here, and that is
// the correct answer to "I do not know who you are" -- matching is a question with a yes or a no,
// and softening it would leave nowhere to state the difference.
//
// The *picker* does fall back, and deliberately: when this returns nothing it lists the whole
// vault under a line saying the app was not matched. That is not this object quietly changing
// its mind, it is a different decision made one layer up, where there is a screen to put the
// warning on. It exists because the package heuristic below misses a predictable class of app --
// ones whose brand is not their second package label, which includes most banking apps -- and a
// password manager that cannot fill your bank is one people stop using. Presenting that list *as
// if it had matched* would be the phishing-shaped mistake; presenting it as "we do not recognise
// this app, choose for yourself" is an informed choice, and is what mainstream managers do.
//
// The honest limitation, stated because it cannot be engineered away here: matching an *app* is a
// heuristic. The real fix is Digital Asset Links -- fetching /.well-known/assetlinks.json from the
// domain and checking it names the app's signing certificate -- and that requires network access.
// This app has no INTERNET permission, which is the single claim the whole product rests on, so
// verification is not merely unimplemented but unavailable by construction. What stands in for it
// is that autofill here never fills anything on its own: VaultKeeper shows which app is asking and
// the user taps the entry they want. A package named com.github.evil can get GitHub entries
// *offered*; it cannot get them filled without the user choosing one, and it is not told what was
// on offer.
object AutofillMatching {

    /** Whether [credential] may be offered to [target]. */
    fun matches(credential: CredentialInfo, target: AutofillTarget): Boolean {
        val domain = target.webDomain?.trim().orEmpty()
        if (domain.isNotEmpty()) return matchesHost(credential, CredentialMatching.host(domain))

        val pkg = PackageIdentity.of(target.packageName)
        return matchesHost(credential, pkg.derivedHost) || matchesBrand(credential, pkg.brand)
    }

    /** [matches] over a whole vault, preserving the caller's ordering. */
    fun <T : CredentialInfo> filter(credentials: List<T>, target: AutofillTarget): List<T> =
        credentials.filter { matches(it, target) }

    /**
     * Host equality, borrowed wholesale from duplicate detection.
     *
     * Reusing [CredentialMatching.host] rather than writing a second normaliser is deliberate: the
     * two features would otherwise be free to disagree about whether "https://www.github.com/login"
     * and "github.com" are the same site, and a vault where the duplicate checker says yes while
     * autofill says no is one the user cannot reason about. It also inherits the restraint that
     * matters most -- nothing below the registrable host is stripped, so dev.example.com and
     * prod.example.com stay different sites and autofill does not undo what grouping is for.
     */
    private fun matchesHost(credential: CredentialInfo, host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        return CredentialMatching.host(credential.siteUrl) == host
    }

    /**
     * The fallback for a credential saved without a URL, which is most of them in practice.
     *
     * Compares the site name against the brand label lifted out of the package name, so the
     * "GitHub" entry a user typed with no URL is still offered to com.github.android. Blank never
     * matches blank, for the same reason it does not in duplicate detection: absence is not
     * evidence of sameness.
     */
    private fun matchesBrand(credential: CredentialInfo, brand: String?): Boolean {
        if (brand.isNullOrBlank()) return false
        return credential.siteName.trim().equals(brand, ignoreCase = true)
    }
}

/**
 * The two things an Android package name can be made to say about a website.
 *
 * Reversing the first two labels of a package is the convention every app store listing follows --
 * com.github.android belongs to github.com, org.mozilla.firefox to mozilla.org -- and it is a
 * convention rather than a rule, which is why the result is only ever one of two independent
 * signals rather than a verdict on its own.
 */
internal data class PackageIdentity(
    /** "github.com" from "com.github.android"; null when the name has too few labels to say. */
    val derivedHost: String?,
    /** "github" from "com.github.android": the label a user would recognise as the product. */
    val brand: String?,
) {
    companion object {
        fun of(packageName: String): PackageIdentity {
            val labels = packageName.trim().lowercase()
                .split('.')
                .filter { it.isNotBlank() }

            return when {
                // A single label says nothing about a domain, but is still the best brand guess.
                labels.size < 2 -> PackageIdentity(null, labels.firstOrNull())
                else -> PackageIdentity(
                    derivedHost = "${labels[1]}.${labels[0]}",
                    brand = labels[1],
                )
            }
        }
    }
}
