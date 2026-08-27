package com.vaultkeeper.app.security

// LEARN: A root/tamper signal, kept as its own class because its result is advisory, not a gate: on
// a rooted device another process can read this process memory, so the honest response is to warn
// and disable convenience features (autofill, clipboard copy) rather than refuse to launch —
// detection is defeatable, and blocking merely punishes legitimate power users.
// Modelled as a sealed result so callers must handle "cannot tell" instead of coercing it to false.
class RootDetection {

    fun inspect(): Result =
        TODO("Phase 3: su binary paths, test-keys build tag, Play Integrity verdict")

    sealed interface Result {
        /** No tampering indicators found — still not a guarantee. */
        data object Clean : Result

        /** At least one indicator fired; [reasons] names them for the warning UI. */
        data class Compromised(val reasons: List<String>) : Result

        /** The check could not run; treat with the same caution as [Compromised]. */
        data object Unknown : Result
    }
}
