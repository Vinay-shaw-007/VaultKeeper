package com.vaultkeeper.app.security

import com.vaultkeeper.app.domain.password.CharacterKind
import com.vaultkeeper.app.domain.password.PasswordRecipe
import org.junit.Assert.assertEquals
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
        assertEquals(16, generator.generate().length)
    }

    @Test
    fun `every length is exactly that length`() {
        PasswordRecipe.LENGTHS.forEach { length ->
            assertEquals(length, generator.generate(PasswordRecipe(length = length)).length)
        }
    }

    @Test
    fun `only what was asked for, and some of each`() {
        CharacterKind.entries.forEach { left ->
            val kinds = CharacterKind.entries.toSet() - left
            repeat(50) {
                val password = generator.generate(PasswordRecipe(length = 8, kinds = kinds))
                assertTrue("$left in $password", password.none { it in left.characters })
                kinds.forEach { kind -> assertTrue("no $kind in $password", password.any { it in kind.characters }) }
            }
        }
    }

    @Test
    fun `look-alikes stay out`() {
        val recipe = PasswordRecipe(length = 64, avoidLookAlikes = true)
        repeat(50) { assertTrue(generator.generate(recipe).none { it in "O0oIl1|" }) }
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
    fun `a PIN of four digits really is four digits`() {
        val pin = generator.generate(PasswordRecipe(length = 4, kinds = setOf(CharacterKind.DIGITS)))
        assertTrue(pin, pin.length == 4 && pin.all { it in '0'..'9' })
    }
}
