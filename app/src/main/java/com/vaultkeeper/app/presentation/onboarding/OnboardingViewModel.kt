package com.vaultkeeper.app.presentation.onboarding

import androidx.lifecycle.ViewModel
import com.vaultkeeper.app.security.PasswordGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import kotlin.math.log2

// LEARN: The only page of onboarding that needs state, and therefore the only reason this
// ViewModel exists. The generator page runs the *real* PasswordGenerator rather than a canned
// string, which is the whole point of the beat -- a demo that shows fake output teaches the user
// nothing about what the app will actually hand them, and a fake would be free to look better
// than the real thing. Being a ViewModel rather than screen state also means the sample survives
// a rotation, so turning the phone mid-onboarding does not silently reroll the password the user
// was reading.
//
// The sample is deliberately not copyable and never stored. It is attached to no site and no
// vault -- there is not even a vault yet at this point in the flow -- so offering to copy it
// would put a password on the clipboard that nothing can ever use.
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val passwordGenerator: PasswordGenerator,
) : ViewModel() {

    // Generated eagerly so the page has something to show on its first frame rather than
    // flashing an empty card while an effect runs.
    private val _samplePassword = MutableStateFlow(passwordGenerator.generate(SAMPLE_LENGTH))

    /** A live sample from the production generator, replaced on every [reroll]. */
    val samplePassword: StateFlow<String> = _samplePassword.asStateFlow()

    fun reroll() {
        _samplePassword.value = passwordGenerator.generate(SAMPLE_LENGTH)
    }

    companion object {

        /** Matches what the credential form generates, so the demo is not a flattering variant. */
        const val SAMPLE_LENGTH: Int = PasswordGenerator.DEFAULT_LENGTH

        /**
         * Entropy of a generated password, in bits, derived from the generator's own alphabet
         * rather than written down as a round number.
         *
         * It is a property of the *process* -- length times log2(alphabet size) -- not of the
         * string that came out, which is why it is a constant and not a function of a password.
         * Scoring the output instead (the way a strength meter scores a human-chosen password)
         * would be actively wrong here: it would report a lower number whenever a random draw
         * happened to look tidy, for a password that is no weaker.
         */
        val SAMPLE_ENTROPY_BITS: Int =
            (SAMPLE_LENGTH * log2(PasswordGenerator.ALPHABET_SIZE.toDouble())).toInt()
    }
}
