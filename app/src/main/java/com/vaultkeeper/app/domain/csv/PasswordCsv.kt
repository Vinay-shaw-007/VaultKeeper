package com.vaultkeeper.app.domain.csv

import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.model.CredentialMatching
import com.vaultkeeper.app.domain.totp.TotpKey

/** What an exported password list turned out to hold. */
sealed interface PasswordCsvContent {

    data class Logins(
        val credentials: List<Credential>,
        /** Rows left out because there is no password in them: notes, cards, sites that use a passkey. */
        val withoutPassword: Int,
        /** Rows left out because they have more fields than the header names, so which is which is a guess. */
        val unreadable: Int,
        /** Logins that come in without their one-time codes, which are of a kind this app can't make. */
        val withoutCodes: Int,
    ) : PasswordCsvContent

    data class NotPasswords(val reason: String) : PasswordCsvContent
}

// LEARN: Reading the file another password manager writes. There is no standard for it beyond "a
// table with a header", so this goes by the names in the header and not by which program it came
// from. That is how Chrome's own importer does it, and it means a program nobody here has heard of
// works too, provided it calls a password a password.
//
// The names were read from the exporters themselves or from Bitwarden's importers for them on
// 2026-12-27: Chrome, Firefox, Bitwarden, LastPass, 1Password, KeePassXC, Dashlane, Proton Pass and
// Apple Passwords.
//
// What cannot be kept is counted and reported, never quietly dropped. Somebody moving house deletes
// the old copy at the end, and has to know first what did not make the trip.
object PasswordCsv {

    fun read(text: String): PasswordCsvContent {
        val rows = Csv.parse(text)
            ?: return PasswordCsvContent.NotPasswords("This file is damaged. Export it again.")
        val header = rows.firstOrNull()?.map(::plain)
            ?: return PasswordCsvContent.NotPasswords("This file is empty.")

        val columns = Columns(header)
        if (!columns.areALogin) {
            return PasswordCsvContent.NotPasswords(
                "This doesn't look like a list of passwords. Its first line has to name the columns, " +
                    "and one of them has to be \"password\".",
            )
        }

        var withoutPassword = 0
        var unreadable = 0
        var withoutCodes = 0
        val credentials = mutableListOf<Credential>()
        for (row in rows.drop(1)) {
            if (row.drop(header.size).any { it.isNotBlank() }) {
                unreadable++
                continue
            }
            val credential = columns.login(row)
            if (credential == null) {
                withoutPassword++
                continue
            }
            credentials += credential
            if (credential.totp == null && columns.namesACode(row)) withoutCodes++
        }
        return PasswordCsvContent.Logins(
            // The same row twice says nothing the first did not.
            credentials = credentials.distinct(),
            withoutPassword = withoutPassword,
            unreadable = unreadable,
            withoutCodes = withoutCodes,
        )
    }

    /** "login_uri", "Login URI" and "loginUri" are one name. */
    private fun plain(name: String): String = name.lowercase().filter { it.isLetterOrDigit() }

    private class Columns(private val header: List<String>) {
        private val name = first("name", "title", "itemname")
        private val url = first("url", "loginuri", "uri", "loginurl", "urls", "website", "websites", "origin", "hostname")
        private val username = first("username", "loginusername", "user", "login", "loginname", "userid", "account")
        private val email = first("email", "emailaddress")
        private val password = first("password", "loginpassword")
        private val group = first("folder", "grouping", "group", "category")
        private val notes = first("note", "notes", "extra", "comment", "comments")
        private val totp = first("totp", "logintotp", "otpauth", "otpsecret", "otpurl", "otp", "onetimepassword")

        /** KeePassXC writes a group as a path from the top of the database, whose own name comes first. */
        private val groupStartsAtRoot = header.containsAll(listOf("group", "icon", "lastmodified"))

        val areALogin: Boolean get() = password != null && (username ?: email ?: url ?: name) != null

        private fun first(vararg names: String): Int? =
            names.firstNotNullOfOrNull { wanted -> header.indexOf(wanted).takeIf { it >= 0 } }

        private fun List<String>.at(column: Int?): String = column?.let(::getOrNull).orEmpty()

        fun namesACode(row: List<String>): Boolean = row.at(totp).isNotBlank()

        /** The login in [row], or null if it has no password. The password is taken as it stands. */
        fun login(row: List<String>): Credential? {
            val password = row.at(password)
            if (password.isBlank()) return null

            val address = row.at(url).split(BETWEEN_ADDRESSES).map { it.trim() }
                .firstOrNull { it.isNotEmpty() && it !in NO_ADDRESS }
            val app = address?.let(::androidApp)
            val siteUrl = address.takeIf { app == null }
            val username = row.at(username).trim().ifEmpty { row.at(email).trim() }

            return Credential(
                siteName = row.at(name).trim()
                    .ifEmpty { app?.label ?: CredentialMatching.host(siteUrl).orEmpty() },
                siteUrl = siteUrl,
                username = username,
                password = password,
                group = groupName(row.at(group))?.let { CredentialGroup(name = it) },
                links = listOfNotNull(app),
                notes = row.at(notes).replace("\r\n", "\n").trim(),
                totp = TotpKey.parse(row.at(totp)),
            )
        }

        private fun groupName(raw: String): String? {
            // LastPass separates nested folders with a backslash and everybody else with a slash.
            val path = raw.trim().replace('\\', '/')
            return (if (groupStartsAtRoot) path.substringAfter('/', "") else path).ifBlank { null }
        }

        /**
         * Chrome saves a login used in an app under android://<certificate>@<package>/, which is
         * everything a remembered app needs. So it is already suggested in that app after an import.
         */
        private fun androidApp(address: String): AutofillLink? {
            val match = ANDROID_APP.matchEntire(address) ?: return null
            val (certificate, packageName) = match.destructured
            return AutofillLink(packageName, certificate, webHost = "", label = packageName)
        }
    }

    private val ANDROID_APP = Regex("android://([A-Za-z0-9_=-]+)@([A-Za-z0-9_.]+)/?")

    /** An entry can have several addresses, on lines of their own or after commas. The first is kept. */
    private val BETWEEN_ADDRESSES = Regex("""[\r\n]+|,(?=\s*[a-z][a-z0-9+.-]*://)""", RegexOption.IGNORE_CASE)

    /** What programs write when there is no address. "http://sn" is how LastPass marks a note. */
    private val NO_ADDRESS = setOf("http://", "https://", "http://sn", "about:blank")
}
