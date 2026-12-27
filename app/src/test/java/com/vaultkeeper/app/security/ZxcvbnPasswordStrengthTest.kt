package com.vaultkeeper.app.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit test against the real library, because which passwords it calls weak is the point. */
class ZxcvbnPasswordStrengthTest {

    private val strength = ZxcvbnPasswordStrength()

    @Test
    fun `what people really type is weak, whatever classes of character are in it`() {
        listOf("password", "P@ssw0rd1", "qwertyuiop", "Summer2026!", "19870412", "aaaaaaaaaaaa", "a").forEach {
            assertTrue(it, strength.isWeak(it, emptyList()))
        }
    }

    @Test
    fun `random passwords and long phrases are not`() {
        val generator = PasswordGenerator()
        repeat(50) {
            val password = generator.generate()
            assertFalse(password, strength.isWeak(password, emptyList()))
        }
        assertFalse(strength.isWeak("correct horse battery staple", emptyList()))
    }

    @Test
    fun `a password made from the login it protects is weak`() {
        val password = "krzyzanowskafjordbank"

        assertFalse(strength.isWeak(password, emptyList()))
        assertTrue(strength.isWeak(password, listOf("krzyzanowska@mail.test", "Fjordbank")))
    }

    @Test(timeout = 10_000)
    fun `a very long one does not hang the check`() {
        strength.isWeak("ab1".repeat(5_000), listOf("ab"))
    }
}
