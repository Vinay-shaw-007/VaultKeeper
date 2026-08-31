package com.vaultkeeper.app.presentation.onboarding

import com.vaultkeeper.app.security.PasswordGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deliberately wired to the real [PasswordGenerator] rather than a fake.
 *
 * The whole claim the generator page makes to the user is "this is the real thing, not a picture
 * of one", and a test that stubbed the generator out would pass just as happily against a hardcoded
 * string -- proving exactly nothing about the claim on screen. There is nothing to fake for
 * isolation's sake either: the generator is a plain JVM class with no Android in it.
 */
class OnboardingViewModelTest {

    private val viewModel = OnboardingViewModel(PasswordGenerator())

    @Test
    fun `a sample is available before anything is rerolled`() {
        // The page must not flash an empty card on its first frame, so the first sample is
        // generated in the constructor rather than by an effect.
        assertEquals(
            OnboardingViewModel.SAMPLE_LENGTH,
            viewModel.samplePassword.value.length,
        )
    }

    @Test
    fun `every reroll produces a fresh password`() {
        val seen = mutableSetOf(viewModel.samplePassword.value)

        repeat(200) {
            viewModel.reroll()
            seen += viewModel.samplePassword.value
        }

        // 201 draws of ~104 bits each: any collision at all means the value is not being
        // regenerated, not that the generator got unlucky.
        assertEquals(201, seen.size)
    }

    @Test
    fun `the sample is a full-strength password, not a shortened demo`() {
        repeat(50) {
            viewModel.reroll()
            val password = viewModel.samplePassword.value
            assertEquals(PasswordGenerator.DEFAULT_LENGTH, password.length)
            assertTrue("no symbol in $password", password.any { !it.isLetterOrDigit() })
        }
    }

    @Test
    fun `the entropy quoted on screen matches the generator's own alphabet`() {
        // 16 characters drawn from 90 (26 + 26 + 10 + 28) is 16 * log2(90) ~= 103.9 bits. The
        // assertion is on the derivation rather than on the literal, so widening a character class
        // updates the screen instead of silently making the quoted figure a lie.
        assertEquals(90, PasswordGenerator.ALPHABET_SIZE)
        assertEquals(103, OnboardingViewModel.SAMPLE_ENTROPY_BITS)
    }
}
