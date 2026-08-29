package com.vaultkeeper.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Properties, not values: a generator worth having produces different output every call, so the
 * only meaningful assertions are about the shape and spread of what comes out.
 */
class PasswordGeneratorTest {

    private val generator = PasswordGenerator()

    @Test
    fun `the default password is sixteen characters`() {
        assertEquals(PasswordGenerator.DEFAULT_LENGTH, generator.generate().length)
        assertEquals(24, generator.generate(24).length)
    }

    @Test
    fun `every password contains all four character classes`() {
        // Repeated because the guarantee must hold on every draw, not merely on average.
        repeat(200) {
            val password = generator.generate()
            assertTrue("no uppercase in $password", password.any { it in 'A'..'Z' })
            assertTrue("no lowercase in $password", password.any { it in 'a'..'z' })
            assertTrue("no digit in $password", password.any { it.isDigit() })
            assertTrue("no symbol in $password", password.any { !it.isLetterOrDigit() })
        }
    }

    @Test
    fun `passwords do not repeat`() {
        val generated = List(500) { generator.generate() }

        // A 16-character password from a 90-character alphabet has ~104 bits of entropy, so any
        // collision at this sample size means the generator is not actually random.
        assertEquals(generated.size, generated.toSet().size)
    }

    @Test
    fun `the guaranteed characters are not stuck at the front`() {
        // The four guaranteed characters are appended in class order before shuffling. If the
        // shuffle were missing, position 0 would always be uppercase and position 2 always a digit.
        val firstCharacters = List(200) { generator.generate().first() }

        assertTrue(
            "first character is always uppercase -- the shuffle is not happening",
            firstCharacters.any { it !in 'A'..'Z' },
        )
    }

    @Test
    fun `a length too short to fit every class is rejected`() {
        assertThrows(IllegalArgumentException::class.java) { generator.generate(3) }
    }
}
