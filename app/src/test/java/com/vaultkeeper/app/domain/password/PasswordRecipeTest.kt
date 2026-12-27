package com.vaultkeeper.app.domain.password

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit test. */
class PasswordRecipeTest {

    @Test
    fun `the usual recipe is worth 103 bits`() {
        // 16 characters out of 90 (26 + 26 + 10 + 28).
        assertEquals(90, PasswordRecipe().alphabets.sumOf { it.length })
        assertEquals(103, PasswordRecipe().entropyBits)
    }

    @Test
    fun `leaving out look-alikes leaves none in`() {
        val characters = PasswordRecipe(avoidLookAlikes = true).alphabets.joinToString("")

        assertTrue("O0oIl1|".none { it in characters })
        assertEquals(83, characters.length)
    }

    @Test
    fun `a card PIN is weak and says so`() {
        assertEquals(13, PasswordRecipe(length = 4, kinds = setOf(CharacterKind.DIGITS)).entropyBits)
    }

    @Test
    fun `a recipe that cannot be followed cannot be made`() {
        assertThrows(IllegalArgumentException::class.java) { PasswordRecipe(length = 3) }
        assertThrows(IllegalArgumentException::class.java) { PasswordRecipe(length = 65) }
        assertThrows(IllegalArgumentException::class.java) { PasswordRecipe(kinds = emptySet()) }
    }
}
