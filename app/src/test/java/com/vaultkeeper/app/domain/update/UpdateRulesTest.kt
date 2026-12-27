package com.vaultkeeper.app.domain.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit test: how often somebody may be asked about an update. */
class UpdateRulesTest {

    private val day = 24 * 60 * 60 * 1_000L
    private val now = 1_000 * day

    @Test
    fun `asks somebody who was never asked`() = assertTrue(UpdateRules.mayAsk(null, now))

    @Test
    fun `then leaves them alone for a week`() {
        assertFalse(UpdateRules.mayAsk(now, now))
        assertFalse(UpdateRules.mayAsk(now - 7 * day + 1, now))
        assertTrue(UpdateRules.mayAsk(now - 7 * day, now))
    }

    @Test
    fun `a clock that was set back does not silence it for good`() =
        assertTrue(UpdateRules.mayAsk(now + 400 * day, now))
}
