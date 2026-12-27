package com.vaultkeeper.app.domain.csv

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.totp.TotpKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit test: one sample per program people arrive from, with the header that program writes.
 *
 * The headers are not made up. They were read from each exporter's source or documentation on
 * 2026-12-27, so a test that fails here means a file somebody really has can no longer be read.
 */
class PasswordCsvTest {

    private fun read(text: String) = PasswordCsv.read(text) as PasswordCsvContent.Logins

    private fun Credential.brief() = listOf(siteName, siteUrl, username, password, group?.name)

    @Test
    fun `Chrome`() {
        val logins = read(
            """
            name,url,username,password,note
            github.com,https://github.com/login,alice,"p,w""1",
            example.com,https://example.com/,bob,hunter2,remember this
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                listOf("github.com", "https://github.com/login", "alice", "p,w\"1", null),
                listOf("example.com", "https://example.com/", "bob", "hunter2", null),
            ),
            logins.credentials.map { it.brief() },
        )
        assertEquals(listOf("", "remember this"), logins.credentials.map { it.notes })
    }

    @Test
    fun `a login Chrome saved in an app is suggested in that app`() {
        val login = read(
            "name,url,username,password,note\n" +
                ",android://aBc-_123==@com.example.bank/,alice,hunter2,\n",
        ).credentials.single()

        assertNull(login.siteUrl)
        assertEquals("com.example.bank", login.siteName)
        val link = login.links.single()
        assertEquals("com.example.bank", link.packageName)
        assertEquals("aBc-_123==", link.certificate)
        assertEquals("", link.webHost)
    }

    @Test
    fun `Firefox`() {
        val login = read(
            "\"url\",\"username\",\"password\",\"httpRealm\",\"formActionOrigin\",\"guid\"," +
                "\"timeCreated\",\"timeLastUsed\",\"timePasswordChanged\"\r\n" +
                "\"https://www.github.com\",\"alice\",\"hunter2\",\"\",\"https://github.com\"," +
                "\"{1}\",\"1700000000000\",\"1700000000000\",\"1700000000000\"\r\n",
        ).credentials.single()

        // It has no names, so the site is the name.
        assertEquals(listOf("github.com", "https://www.github.com", "alice", "hunter2", null), login.brief())
    }

    @Test
    fun `Bitwarden`() {
        val logins = read(
            """
            folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp
            Work,1,login,GitHub,,,0,"https://github.com,https://gist.github.com",alice,hunter2,otpauth://totp/x?secret=JBSWY3DPEHPK3PXP&digits=8
            ,,note,Wifi,the password is on the fridge,,0,,,,
            """.trimIndent(),
        )

        assertEquals(
            listOf("GitHub", "https://github.com", "alice", "hunter2", "Work"),
            logins.credentials.single().brief(),
        )
        assertEquals(1, logins.withoutPassword)
        assertEquals(TotpKey("JBSWY3DPEHPK3PXP", digits = 8), logins.credentials.single().totp)
        assertEquals(0, logins.withoutCodes)
    }

    @Test
    fun `LastPass`() {
        val logins = read(
            """
            url,username,password,totp,extra,name,grouping,fav
            https://github.com,alice,hunter2,,,GitHub,Work\Code,0
            http://sn,,,,secret note,Wifi,,0
            http://,bob,letmein,,,Safe,,0
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                listOf("GitHub", "https://github.com", "alice", "hunter2", "Work/Code"),
                listOf("Safe", null, "bob", "letmein", null),
            ),
            logins.credentials.map { it.brief() },
        )
        assertEquals(1, logins.withoutPassword)
    }

    @Test
    fun `1Password`() {
        val login = read(
            """
            Title,Url,Username,Password,OTPAuth,Favorite,Archived,Tags,Notes
            GitHub,https://github.com,alice,hunter2,,false,false,work,
            """.trimIndent(),
        ).credentials.single()

        assertEquals(listOf("GitHub", "https://github.com", "alice", "hunter2", null), login.brief())
    }

    @Test
    fun `KeePassXC`() {
        val logins = read(
            "\"Group\",\"Title\",\"Username\",\"Password\",\"URL\",\"Notes\",\"TOTP\",\"Icon\"," +
                "\"Last Modified\",\"Created\"\n" +
                "\"Passwords\",\"GitHub\",\"alice\",\"hunter2\",\"https://github.com\",\"\",\"\",\"0\",\"\",\"\"\n" +
                "\"Passwords/Work/Code\",\"Jira\",\"bob\",\"letmein\",\"\",\"\",\"\",\"0\",\"\",\"\"\n",
        )

        // "Passwords" is the database itself and not a group anybody made.
        assertEquals(listOf(null, "Work/Code"), logins.credentials.map { it.group?.name })
    }

    @Test
    fun `Dashlane`() {
        val login = read(
            """
            username,username2,username3,title,password,note,url,category,otpUrl
            alice,,,GitHub,hunter2,,https://github.com,Work,
            """.trimIndent(),
        ).credentials.single()

        assertEquals(listOf("GitHub", "https://github.com", "alice", "hunter2", "Work"), login.brief())
    }

    @Test
    fun `Proton Pass keeps an email apart from a username`() {
        val logins = read(
            """
            type,name,url,email,username,password,note,totp,createTime,modifyTime,vault
            login,GitHub,https://github.com,alice@example.com,,hunter2,,,1,1,Personal
            login,Wiki,https://wiki.example.com,alice@example.com,alice,letmein,,,1,1,Personal
            """.trimIndent(),
        )

        assertEquals(listOf("alice@example.com", "alice"), logins.credentials.map { it.username })
    }

    @Test
    fun `Apple Passwords`() {
        val login = read(
            "Title,URL,Username,Password,Notes,OTPAuth\r\nGitHub (alice),https://github.com/,alice,hunter2,,\r\n",
        ).credentials.single()

        assertEquals(listOf("GitHub (alice)", "https://github.com/", "alice", "hunter2", null), login.brief())
    }

    @Test
    fun `a password keeps its spaces and a username loses them`() {
        val login = read("name,username,password\nSite, alice , hunter2 ").credentials.single()

        assertEquals("alice", login.username)
        assertEquals(" hunter2 ", login.password)
    }

    @Test
    fun `a note keeps its lines and a bare key is a key`() {
        val login = read(
            "url,username,password,totp,extra\r\nhttps://a.com,x,y,jbsw y3dp ehpk 3pxp,\"one\r\ntwo\r\n\"\r\n",
        ).credentials.single()

        assertEquals("one\ntwo", login.notes)
        assertEquals(TotpKey("JBSWY3DPEHPK3PXP"), login.totp)
    }

    @Test
    fun `codes this app cannot make are counted and the login still comes in`() {
        val logins = read(
            "url,username,password,totp\n" +
                "https://steam.com,x,y,steam://JBSWY3DPEHPK3PXP\n" +
                "https://a.com,x,y,otpauth://hotp/x?secret=JBSWY3DPEHPK3PXP&counter=1\n" +
                "https://b.com,x,y,\n",
        )

        assertEquals(3, logins.credentials.size)
        assertEquals(2, logins.withoutCodes)
        assertTrue(logins.credentials.all { it.totp == null })
    }

    @Test
    fun `the same row twice is one login`() {
        assertEquals(
            1,
            read("url,username,password\nhttps://a.com,x,y\nhttps://a.com,x,y").credentials.size,
        )
    }

    @Test
    fun `a row with more fields than the header is left out and counted`() {
        // An unquoted comma somewhere in it. Any reading of it would be a guess at a password.
        val logins = read("url,username,password\nhttps://a.com,x,y,z\nhttps://b.com,x,y")

        assertEquals(listOf("https://b.com"), logins.credentials.map { it.siteUrl })
        assertEquals(1, logins.unreadable)
    }

    @Test
    fun `a row with empty fields left over is fine`() {
        assertEquals(1, read("url,username,password\nhttps://a.com,x,y,,").credentials.size)
    }

    @Test
    fun `files that are something else say so`() {
        listOf(
            "",
            "date,amount\n2026-01-01,12",
            "password\nhunter2",
            "https://github.com,alice,hunter2",
            "url,username,password\nhttps://a.com,x,\"never closed",
        ).forEach { text ->
            assertTrue(text, PasswordCsv.read(text) is PasswordCsvContent.NotPasswords)
        }
    }
}
