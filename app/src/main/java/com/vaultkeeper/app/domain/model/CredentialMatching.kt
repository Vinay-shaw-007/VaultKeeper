package com.vaultkeeper.app.domain.model

// LEARN: "Is this the same credential as one I already have?" -- asked in domain rather than in the
// form, because there are three ways a credential enters this vault (the add screen, the edit
// screen and import) and a rule that lives in a screen is a rule the other two silently skip. It is
// the same argument that keeps encryption in the repository and group canonicalisation here.
//
// The rule is: the usernames match, AND either the site names match or the URL hosts match.
//
// Requiring the username on both branches is what keeps this useful. Two entries for github.com
// under different usernames are not a duplicate, they are the normal case -- a personal account and
// a work one. Two entries for the same username on the same site almost always are.
//
// Everything is compared case-insensitively and after trimming, because the difference between
// "Alice" and "alice " is a typing accident, never an intention.

/** One existing credential that a candidate looks like, and what made them look alike. */
data class DuplicateMatch(
    val existing: CredentialInfo,
    val matchedOnSiteName: Boolean,
    val matchedOnHost: Boolean,
    /** It is the login autofill suggests in the app or on the site the candidate came from. */
    val matchedOnPlace: Boolean = false,
) {
    /** Two matched criteria beat one; used to put the most convincing match in front of the user. */
    val strength: Int
        get() = (if (matchedOnSiteName) 1 else 0) + (if (matchedOnHost) 1 else 0)
}

/** The fields the dialog can report as differing. UI supplies the labels; this is the vocabulary. */
enum class CredentialField {
    SITE_NAME,
    SITE_URL,
    USERNAME,
    PASSWORD,
    GROUP,
    NOTES,
    ONE_TIME_CODE,
}

object CredentialMatching {

    /**
     * Whether [candidate] and [existing] are the same credential by the rule above.
     *
     * A blank site name never matches a blank site name, and a missing URL never matches a missing
     * URL. Absence is not evidence of sameness -- treating it as such would make every unnamed
     * entry a duplicate of every other one the moment two shared a username.
     */
    fun isDuplicate(candidate: CredentialInfo, existing: CredentialInfo): Boolean =
        describeMatch(candidate, existing) != null

    /** [isDuplicate], but reporting which criteria fired, for a dialog that has to explain itself. */
    fun describeMatch(candidate: CredentialInfo, existing: CredentialInfo): DuplicateMatch? {
        if (!sameUsername(candidate.username, existing.username)) return null

        val sameName = isSameName(candidate, existing)
        val sameHost = isSameHost(candidate, existing)
        if (!sameName && !sameHost) return null

        return DuplicateMatch(
            existing = existing,
            matchedOnSiteName = sameName,
            matchedOnHost = sameHost,
        )
    }

    /** The rule without its username half: whether both are about the same site. */
    fun isSamePlace(left: CredentialInfo, right: CredentialInfo): Boolean =
        isSameName(left, right) || isSameHost(left, right)

    private fun isSameName(left: CredentialInfo, right: CredentialInfo): Boolean =
        sameText(left.siteName, right.siteName)

    private fun isSameHost(left: CredentialInfo, right: CredentialInfo): Boolean =
        sameText(host(left.siteUrl), host(right.siteUrl))

    /**
     * The registrable part of a URL, for comparison only.
     *
     * "https://www.github.com/login?next=/" and a bare "github.com" are the same site to a user, so
     * the scheme, credentials, port, path, query and a leading "www." all come off. Nothing deeper
     * is stripped, and that restraint is the point: `dev.example.com` and `prod.example.com` must
     * stay different hosts, or this whole feature would fight the grouping one.
     *
     * Hand-parsed rather than via java.net.URI, which returns a null host for the scheme-less
     * "github.com/login" that users actually type, and throws on input containing a space.
     * android.util.Patterns is not an option at all here -- domain stays free of Android.
     */
    fun host(rawUrl: String?): String? {
        var value = rawUrl?.trim()?.lowercase().orEmpty()
        if (value.isEmpty()) return null

        val schemeEnd = value.indexOf("://")
        if (schemeEnd >= 0) value = value.substring(schemeEnd + 3)

        // Path first, then userinfo: an '@' after the first '/' belongs to the path, not to a
        // user:password@host prefix, and cutting in the other order would eat the host.
        value = value.takeWhile { it != '/' && it != '?' && it != '#' }

        val at = value.lastIndexOf('@')
        if (at >= 0) value = value.substring(at + 1)

        val colon = value.indexOf(':')
        if (colon >= 0) value = value.substring(0, colon)

        return value.removePrefix("www.").ifBlank { null }
    }

    /**
     * Which fields differ, so the dialog can say what an update would actually change.
     *
     * A stored password that cannot be read counts as different. Updating the entry would replace
     * it, and is the way to repair it. The fields in [kept] will be left as they are.
     */
    fun changedFields(
        candidate: Credential,
        stored: StoredCredential,
        kept: Set<CredentialField> = emptySet(),
    ): Set<CredentialField> {
        val existing: CredentialInfo = when (stored) {
            is StoredCredential.Readable -> stored.credential
            is StoredCredential.Damaged -> stored.summary
        }
        val existingPassword = (stored as? StoredCredential.Readable)?.credential?.password
        val extras = stored.extras

        return buildSet {
            if (candidate.siteName != existing.siteName) add(CredentialField.SITE_NAME)
            if (candidate.siteUrl != existing.siteUrl) add(CredentialField.SITE_URL)
            if (candidate.username != existing.username) add(CredentialField.USERNAME)
            if (candidate.password != existingPassword) add(CredentialField.PASSWORD)
            // By id. A CredentialGroup also carries how many credentials it holds, which is filled
            // in on some reads and not others, so two copies of one group need not be equal.
            if (candidate.group?.id != existing.group?.id) add(CredentialField.GROUP)
            if (candidate.notes != extras.notes) add(CredentialField.NOTES)
            if (candidate.totp != extras.totp) add(CredentialField.ONE_TIME_CODE)
            addAll(stored.unreadable)
        } - kept
    }

    private val StoredCredential.extras: CredentialExtras
        get() = when (this) {
            is StoredCredential.Readable -> CredentialExtras(credential.notes, credential.totp)
            is StoredCredential.Damaged -> extras
        }

    private fun sameUsername(left: String, right: String): Boolean =
        left.isNotBlank() && left.trim().equals(right.trim(), ignoreCase = true)

    private fun sameText(left: String?, right: String?): Boolean {
        val a = left?.trim().orEmpty()
        val b = right?.trim().orEmpty()
        return a.isNotEmpty() && a.equals(b, ignoreCase = true)
    }
}
