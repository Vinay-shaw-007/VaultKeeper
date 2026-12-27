package com.vaultkeeper.app.presentation.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** JVM unit test: the wording under the PIN dots, on screen and out loud. */
class PinStatusTest {

    @Test
    fun `a wait is shown to the second`() {
        assertEquals("Too many wrong PINs. Try again in 27s.", PinStatus.lockedOut(27).text)
        assertEquals("Too many wrong PINs. Try again in 4m 10s.", PinStatus.lockedOut(250).text)
        assertEquals("Too many wrong PINs. Try again in 60m 0s.", PinStatus.lockedOut(3_600).text)
    }

    @Test
    fun `a five-minute wait is announced five times and not three hundred`() {
        val spoken = (300 downTo 1).map { PinStatus.lockedOut(it).spoken }.distinct()

        assertEquals(
            listOf("5 minutes.", "4 minutes.", "3 minutes.", "2 minutes.", "1 minute.", "less than a minute.")
                .map { "Too many wrong PINs. Try again in $it" },
            spoken,
        )
    }

    @Test
    fun `one attempt is not one attempts`() {
        assertEquals("Incorrect PIN. 1 attempt left.", PinStatus.wrongPin(1).text)
        assertEquals("Incorrect PIN. 2 attempts left.", PinStatus.wrongPin(2).text)
    }
}
