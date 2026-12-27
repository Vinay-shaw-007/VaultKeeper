package com.vaultkeeper.app.domain.autofill

import com.vaultkeeper.app.domain.model.CredentialMatching

// LEARN: A place a login has been used before, remembered because the user picked it there.
//
// AutofillMatching guesses the website behind an app from its package name, and the guess misses a
// whole class of apps, most banks among them. This is the answer that needs no guessing: the user
// chose this login for this app, so offer it there again.
//
// What is remembered has to be the app itself and not its name. A package name belongs to whoever
// installs it first on a phone, so after the real app is removed another one can turn up wearing
// it. The certificate is what the other one cannot copy, which is why it is part of the link.
//
// It is not always known at first. Android hides other apps from this one until they open one of its
// screens, which the app being filled does and the app being *saved from* does not. Being allowed to
// see every app would solve that, and is more than a password manager should know about a phone. So a
// login saved from a hidden app is remembered by package name alone, which is what AutofillMatching
// goes by for everybody else, and AutofillLinkRepository.recognise adds the certificate the first
// time it is picked there.
//
// A website is remembered without a browser, because it is the same site in all of them. That is
// only safe because AutofillTarget accepts a site from recognised browsers alone. An app that
// merely says it is showing a site is remembered as that app *and* that site, so an app that turns
// out to be a small browser does not have one login offered on every page it opens.
data class AutofillLink(
    /** Empty for a website. */
    val packageName: String,
    /** Who signed the app, as in [AutofillTarget.certificates]. Empty for a website or if unknown. */
    val certificate: String,
    /** Empty for an app that was not showing a site. */
    val webHost: String,
    /** What it was called when it was remembered. For showing to the user, never for matching. */
    val label: String,
) {
    val isWebsite: Boolean get() = packageName.isEmpty()

    /** Whether [target] is the place this was made for. */
    fun leadsTo(target: AutofillTarget): Boolean {
        val place = target.place ?: return false
        if (packageName != place.packageName || webHost != place.webHost) return false
        // Only two that are both known can disagree.
        val unknown = certificate.isEmpty() || target.certificates.isEmpty()
        return isWebsite || unknown || certificate in target.certificates
    }

    companion object {
        /** A link to [target], or null for a browser that is not showing a site. */
        fun to(target: AutofillTarget, appName: String?): AutofillLink? {
            val place = target.place ?: return null
            return AutofillLink(
                packageName = place.packageName,
                certificate = if (place.packageName.isEmpty()) "" else target.certificates.firstOrNull().orEmpty(),
                webHost = place.webHost,
                label = if (place.packageName.isEmpty()) place.webHost else appName ?: place.packageName,
            )
        }
    }
}

/** The part of a link that can be looked up. The certificate is compared afterwards. */
data class LinkedPlace(val packageName: String, val webHost: String)

/** Where [this] is, or null for a browser that is not showing a site. */
val AutofillTarget.place: LinkedPlace?
    get() = when {
        // A browser is only ever as identifiable as the page in it.
        isBrowser -> CredentialMatching.host(webDomain)?.let { LinkedPlace(packageName = "", webHost = it) }
        else -> LinkedPlace(packageName, CredentialMatching.host(unverifiedDomain).orEmpty())
    }
