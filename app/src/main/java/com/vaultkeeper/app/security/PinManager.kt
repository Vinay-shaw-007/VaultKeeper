package com.vaultkeeper.app.security

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.crypto.Cipher
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** What became of one PIN. */
sealed interface PinResult {

    /** The vault is open. */
    data object Unlocked : PinResult

    /** [attemptsLeft] more wrong PINs until the next wait. */
    data class Wrong(val attemptsLeft: Int) : PinResult

    /** There is a wait to serve: this PIN either started it or was not looked at because of it. */
    data object LockedOut : PinResult
}

// LEARN: What changed here, and why. This class used to store a PBKDF2 *hash* of the PIN and
// compare against it -- so "unlocked" was a boolean the app decided, while the key that could
// decrypt the vault was usable regardless. An attacker who skipped the UI decrypted everything.
//
// Now there is no hash to compare. The PIN derives a key that unwraps the vault passphrase, so a
// correct PIN and a readable vault are the same event: unlocking *is* the decryption. A wrong PIN
// fails AES-GCM's authentication tag and there is nothing to bypass, because there was never a
// boolean to flip. Verification comes free from authenticated encryption.
//
// LEARN: The lockout is in here, rather than in a ViewModel, because a PIN is asked for in more than
// one place: the lock screen, the lock screen autofill shows, and the prompt before an export. It
// used to live in LockViewModel, so the export prompt could be guessed at without limit by anyone
// holding an unlocked phone. Behind this door there is no way to try a PIN that skips it.
//
// The Keystore layer already makes guessing impossible anywhere but on this phone, so these waits
// are what decides how long guessing takes. They grow, and serving one forgives nothing: only
// unlocking the vault clears the count. With a flat 30 seconds, all million six-digit PINs could be
// tried in about 69 days; with these it takes over 20 years. Someone who has mistyped five times
// waits 30 seconds, as before.
//
// A fingerprint still works during a wait. It is a separate and stronger key, it cannot be used to
// guess the PIN, and without it anybody who picked up the phone could shut the owner out for an
// hour by typing nonsense.
class PinManager(
    private val passphraseProvider: VaultPassphraseProvider,
    private val store: VaultKeyStore,
    private val session: VaultSession,
    /** Time since boot, sleep included. Not the time of day, which Settings can change. */
    private val elapsedMillis: () -> Long,
) {

    /** One PIN at a time, so that two callers cannot both spend the last attempt. */
    private val checking = Mutex()

    /** True once a vault exists. Cheap enough for the main thread -- one preference read. */
    fun isPinSet(): Boolean = passphraseProvider.hasVault()

    /** Wrong PINs since the vault was last opened, surviving process death. */
    val failedAttempts: Int
        get() = store.readFailedAttempts()

    /** How many more wrong PINs there can be before the next wait. */
    val attemptsLeft: Int
        get() = ATTEMPTS_PER_ROUND - failedAttempts % ATTEMPTS_PER_ROUND

    /**
     * Creates the vault behind [raw] and opens the session.
     *
     * @return false, having created nothing, if [raw] is shorter than [MIN_PIN_LENGTH] or the
     *   phone could not store the new key.
     */
    suspend fun setPin(raw: String): Boolean {
        if (raw.length < MIN_PIN_LENGTH) return false

        val passphrase = passphraseProvider.createVault(raw) ?: return false
        forgetFailures()
        openSession(passphrase)
        return true
    }

    /**
     * Makes [raw] the PIN of the vault that is open now.
     *
     * It does not ask who is there. That is for the caller to do first, through [verifyPin] or a
     * fingerprint, because an open vault only proves that its owner was here a while ago.
     *
     * @return false if [raw] is too short, the vault is locked, or the change could not be stored.
     *   The old PIN then still works.
     */
    suspend fun changePin(raw: String): Boolean {
        if (raw.length < MIN_PIN_LENGTH) return false

        // Not while a PIN is being checked: the check reads the record and the salt one after the
        // other, and would take a mix of old and new for a wrong PIN.
        return checking.withLock {
            val passphrase = session.copyPassphrase() ?: return@withLock false
            try {
                passphraseProvider.changePin(passphrase, raw)
            } finally {
                passphrase.fill(0)
            }
        }
    }

    /**
     * Attempts to unlock with [raw]; on success the vault passphrase is held for this process.
     *
     * The raw PIN is a parameter and nothing else -- it is never assigned to a field, so it cannot
     * outlive this call.
     */
    suspend fun verifyPin(raw: String): PinResult = checking.withLock {
        // Before the PIN is looked at, so that a right one is refused too. Otherwise the wait would
        // not slow anybody down: the correct guess would always work.
        if (lockoutRemainingMillis() > 0) return@withLock PinResult.LockedOut

        val passphrase = passphraseProvider.unlockWithPin(raw)
            ?: return@withLock recordFailure()
        forgetFailures()

        // Repairs the biometric path whenever it is missing -- a fingerprint enrolled after setup,
        // a key invalidated by an enrolment change, or a record an older build wrote that can no
        // longer be unwrapped. Wrapping needs no prompt, so this is silent.
        passphraseProvider.ensureBiometricEnrolled(passphrase)
        openSession(passphrase)
        PinResult.Unlocked
    }

    /**
     * How long until a PIN will be looked at again; 0 when one can be tried now.
     *
     * The clock starts from zero when the phone boots, so after a restart the stored time can be
     * further away than any wait is long. The wait then starts over. It cannot come out shorter
     * that way, because the phone has been on for less time than has really passed.
     */
    fun lockoutRemainingMillis(): Long {
        val lockedUntil = store.readLockedUntil()
        if (lockedUntil == 0L) return 0L

        val attempts = failedAttempts
        val now = elapsedMillis()
        val remaining = lockedUntil - now
        val full = waitAfter(attempts)
        return when {
            remaining <= 0L -> {
                // Served. Forgotten now, or the next restart would bring it back.
                store.writeFailures(attempts, lockedUntil = 0L)
                0L
            }

            remaining > full -> {
                store.writeFailures(attempts, lockedUntil = now + full)
                full
            }

            else -> remaining
        }
    }

    /** The seconds left of the current wait, once a second, ending with 0. */
    fun lockoutCountdown(): Flow<Int> = flow {
        while (true) {
            val remaining = lockoutRemainingMillis()
            emit(((remaining + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).toInt())
            if (remaining == 0L) return@flow
            // Until the number changes, and then ask the clock again: a delay does not run while
            // the phone is asleep, so counting the delays would come out too long.
            delay((remaining - 1) % MILLIS_PER_SECOND + 1)
        }
    }

    /** Whether there is a copy of the key that a fingerprint could open. */
    val hasBiometricUnlock: Boolean get() = passphraseProvider.hasBiometricUnlock()

    /** A locked Cipher for BiometricPrompt, or null when biometric unlock is unavailable. */
    suspend fun biometricUnlockCipher(): Cipher? = passphraseProvider.biometricUnlockCipher()

    /**
     * Completes a biometric unlock using the cipher the prompt authenticated.
     *
     * The cipher only works because the Keystore saw a Class 3 match, so this cannot succeed on a
     * "the callback said yes" basis alone -- the hardware had to cooperate.
     */
    suspend fun completeBiometricUnlock(authenticatedCipher: Cipher): Boolean {
        val passphrase = passphraseProvider.unlockWithBiometric(authenticatedCipher)

        if (passphrase == null) {
            // The fingerprint matched but the record would not unwrap, so that record is unusable
            // and will stay unusable. Discarding it stops the UI offering a path that cannot work
            // and lets the next PIN unlock write a fresh one.
            passphraseProvider.discardBiometricUnlock()
            return false
        }
        forgetFailures()
        openSession(passphrase)
        return true
    }

    // Always the last step of an unlock. The lock screen is taken off the display the moment the
    // session opens, and its ViewModel is cancelled with it, so anything after this might not run.
    // The session keeps its own copy, which leaves this one free to be wiped.
    private fun openSession(passphrase: ByteArray) {
        session.unlock(passphrase)
        passphrase.fill(0)
    }

    private fun recordFailure(): PinResult {
        val attempts = failedAttempts + 1
        val wait = waitAfter(attempts)
        store.writeFailures(attempts, lockedUntil = if (wait == 0L) 0L else elapsedMillis() + wait)
        return if (wait == 0L) PinResult.Wrong(attemptsLeft) else PinResult.LockedOut
    }

    private fun forgetFailures() = store.writeFailures(attempts = 0, lockedUntil = 0L)

    companion object {
        /** Wrong PINs before each wait. */
        const val ATTEMPTS_PER_ROUND: Int = 5

        /** The wait after each round of wrong PINs. The last one repeats. */
        private val WAITS = listOf(30.seconds, 1.minutes, 5.minutes, 15.minutes, 1.hours)

        private const val MILLIS_PER_SECOND = 1_000L

        /** The wait that [attempts] wrong PINs in a row have earned, or 0 if that is mid-round. */
        internal fun waitAfter(attempts: Int): Long {
            if (attempts <= 0 || attempts % ATTEMPTS_PER_ROUND != 0) return 0L
            val round = attempts / ATTEMPTS_PER_ROUND
            return WAITS[(round - 1).coerceAtMost(WAITS.lastIndex)].inWholeMilliseconds
        }

        /**
         * The shortest PIN a *new* vault may be created with. [setPin] refuses anything shorter
         * and the creation screen keeps its confirm button disabled until it is reached.
         *
         * Six rather than four because this is the one number in the app an attacker's cost scales
         * directly off. The Keystore layer already makes an offline attack impossible, so guessing
         * has to happen on the device, five at a time with a wait after each five. All 10,000
         * four-digit PINs take about 83 days that way. Six digits is a hundred times as many. The
         * cost falls entirely on the attacker: a user types two extra digits once per unlock, and
         * usually not even that, because the fingerprint path is the one they actually use.
         */
        const val MIN_PIN_LENGTH: Int = 6

        /**
         * The shortest PIN the *unlock* paths will submit, which is deliberately not the same
         * number.
         *
         * A minimum is a policy about PINs being created, and the vault does not store the length
         * of the PIN that already exists -- only a blob that a correct PIN unwraps. So raising
         * [MIN_PIN_LENGTH] cannot re-key a vault created under an older, lower minimum; it can
         * only refuse to submit the PIN that vault actually has. Gating the keypad on the new
         * policy would therefore lock the owner out of their own data permanently, with no error
         * that explains why and no recovery short of wiping the vault -- the precise failure this
         * codebase refuses everywhere else (the undo window, import's merge, ON DELETE SET NULL,
         * the absent fallbackToDestructiveMigration).
         *
         * So the unlock paths keep the original floor. It costs nothing: a wrong PIN of any length
         * fails GCM's authentication tag exactly as it always did and still burns a strike, so
         * this widens what may be *typed*, never what may be *accepted*.
         *
         * It governs the confirm button and nothing else. The dots on the lock screen show
         * [MIN_PIN_LENGTH], because they are the only thing telling the user how long a PIN should
         * be, and showing the floor there made a freshly created six-digit PIN look like the change
         * had not taken.
         */
        const val MIN_UNLOCK_PIN_LENGTH: Int = 4

        /**
         * Where every keypad stops taking digits. One number for all of them, because a PIN made on
         * a keypad that allowed more than the lock screen does could never be typed again.
         */
        const val MAX_PIN_LENGTH: Int = 12
    }
}
