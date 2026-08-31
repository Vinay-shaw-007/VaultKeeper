package com.vaultkeeper.app.domain.model

// LEARN: Group names are free text the user types, which is the whole reason this file exists.
// Without a single place to clean them, a vault accumulates "Prod", "prod ", "prod" and
// "Production" as four distinct groups that all look like one on screen -- and because the group
// is stored as the name itself (see Credential.group), there is no id to fall back on that would
// have quietly held them together.
//
// Both halves of the problem are handled here rather than in the form's ViewModel, because import
// is a second way credentials arrive carrying group names, and a rule that lives in a screen is a
// rule the other entry point silently skips. It is a plain object with no dependencies, so both
// callers get it for free and it is testable on the JVM.
object CredentialGroups {

    /**
     * Turns raw user input into what should be stored: trimmed, internal runs of whitespace
     * collapsed, and blank reduced to null.
     *
     * Blank must become null rather than "" so that "no group" has exactly one representation. Two
     * spellings of absence would split the ungrouped rows into two buckets that render identically.
     */
    fun normalise(raw: String?): String? =
        raw?.replace(WHITESPACE, " ")?.trim()?.ifBlank { null }

    /**
     * [normalise], then adopt the casing of an existing group that differs only in case.
     *
     * So typing "prod" when the vault already holds "Prod" joins that group instead of forking a
     * second one beside it. The stored casing is whichever spelling was used first; nothing here
     * rewrites the existing rows, because a user who deliberately renames a group should not have
     * the change undone by the next person to type the old spelling.
     */
    fun canonicalise(raw: String?, existing: List<String>): String? {
        val normalised = normalise(raw) ?: return null
        return existing.firstOrNull { it.equals(normalised, ignoreCase = true) } ?: normalised
    }

    private val WHITESPACE = Regex("""\s+""")
}
