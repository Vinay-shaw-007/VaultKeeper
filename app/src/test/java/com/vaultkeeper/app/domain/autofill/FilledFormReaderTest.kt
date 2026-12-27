package com.vaultkeeper.app.domain.autofill

import com.vaultkeeper.app.domain.autofill.AutofillFieldKind.IGNORED
import com.vaultkeeper.app.domain.autofill.AutofillFieldKind.PASSWORD
import com.vaultkeeper.app.domain.autofill.AutofillFieldKind.USERNAME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** JVM unit test: which login was just typed, for the shapes that sign-in forms really come in. */
class FilledFormReaderTest {

    private fun screen(vararg fields: Pair<AutofillFieldKind, String>, site: String? = null) = FilledScreen(
        fields = fields.map { (kind, text) -> FilledField(kind, site, text) },
        domains = setOfNotNull(site),
    )

    private fun read(vararg screens: FilledScreen) = FilledFormReader.read(screens.toList())

    @Test
    fun `one screen with both`() {
        assertEquals(
            FilledLogin("alice", "hunter2", webDomain = null),
            read(screen(IGNORED to "search", USERNAME to " alice ", PASSWORD to "hunter2")),
        )
    }

    @Test
    fun `the username from the screen before`() {
        assertEquals(
            FilledLogin("alice", "hunter2", webDomain = null),
            read(screen(USERNAME to "alice"), screen(PASSWORD to "hunter2")),
        )
    }

    @Test
    fun `a corrected username counts and not the first try`() {
        assertEquals(
            "alice",
            read(screen(USERNAME to "alcie"), screen(USERNAME to "alice"), screen(PASSWORD to "hunter2"))
                ?.username,
        )
    }

    @Test
    fun `signing up types the password twice`() {
        assertEquals(
            "hunter2",
            read(screen(USERNAME to "alice", PASSWORD to "hunter2", PASSWORD to "hunter2"))?.password,
        )
    }

    @Test
    fun `changing a password saves the new one`() {
        assertEquals("new", read(screen(PASSWORD to "old", PASSWORD to "new", PASSWORD to "new"))?.password)
        assertEquals("new", read(screen(PASSWORD to "new", PASSWORD to "new", PASSWORD to "old"))?.password)
        assertEquals("new", read(screen(PASSWORD to "old", PASSWORD to "new"))?.password)
    }

    @Test
    fun `spaces around a password are part of it`() {
        assertEquals(" hunter2 ", read(screen(PASSWORD to " hunter2 "))?.password)
    }

    @Test
    fun `no password means nothing to save`() {
        assertNull(read(screen(USERNAME to "alice")))
        assertNull(read(screen(USERNAME to "alice", PASSWORD to "")))
        assertNull(read())
    }

    @Test
    fun `bullets are not a password`() {
        assertNull(read(screen(USERNAME to "alice", PASSWORD to "•••••••")))
    }

    @Test
    fun `a username from another site is not this one's`() {
        assertEquals(
            FilledLogin("", "hunter2", "bank.com"),
            read(
                screen(USERNAME to "alice", site = "shop.com"),
                screen(PASSWORD to "hunter2", site = "bank.com"),
            ),
        )
    }
}
