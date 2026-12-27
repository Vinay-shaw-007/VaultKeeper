package com.vaultkeeper.app.domain.password

import com.vaultkeeper.app.domain.model.CredentialMatching
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.repository.CredentialRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** What is worth changing. Entries, never passwords. */
data class AuditReport(
    /** How many passwords were read. */
    val checked: Int = 0,
    /** Logins that share a password, one list for each password shared, the largest first. */
    val reused: List<List<CredentialSummary>> = emptyList(),
    val weak: List<CredentialSummary> = emptyList(),
    val unreadable: List<CredentialSummary> = emptyList(),
    /** False if reuse was checked and strength could not be. */
    val strengthChecked: Boolean = true,
) {
    val clean: Boolean get() = reused.isEmpty() && weak.isEmpty() && unreadable.isEmpty() && strengthChecked
}

// LEARN: Finds passwords used more than once and passwords that are easy to guess. Together those are
// how accounts are actually lost: a small site leaks its list, and the same pair is tried everywhere.
//
// Whether a password has turned up in a leak is the obvious third question, and it is not asked. It
// takes a server that knows the leaks, and this app cannot reach one.
//
// To find reuse, every password has to be compared with every other, and that must not mean keeping
// them all in memory. So each is read, turned into a keyed fingerprint and dropped. The key is random
// and lives as long as this object: a fingerprint says "the same as that one" and nothing else, to
// anyone. The fingerprints are kept so that fixing one entry re-reads one entry, because reading the
// whole vault takes 150 ms a password on some phones. forget() drops them, and is called on a lock.
class PasswordAudit(
    private val repository: CredentialRepository,
    private val strength: PasswordStrength,
    private val dispatcher: CoroutineDispatcher,
) {
    private class Checked(
        val updatedAt: Long,
        /** Null if the password would not open. */
        val fingerprint: String?,
        /** Null if its strength could not be judged. */
        val weak: Boolean?,
    )

    private val known = HashMap<Long, Checked>()
    private var key = newKey()

    /** One check at a time, and no forgetting in the middle of one. */
    private val mutex = Mutex()

    /**
     * Checks [entries], reading only the passwords that are new or changed since the last time.
     *
     * [onProgress] is told how much of that is done, from 0 to 1, from a background thread.
     */
    suspend fun check(entries: List<CredentialSummary>, onProgress: (Float) -> Unit = {}): AuditReport =
        withContext(dispatcher) {
            mutex.withLock {
                known.keys.retainAll(entries.mapTo(HashSet()) { it.id })
                val toRead = entries.filter { known[it.id]?.updatedAt != it.updatedAtEpochMillis }
                toRead.forEachIndexed { index, entry ->
                    ensureActive()
                    known[entry.id] = read(entry)
                    onProgress((index + 1f) / toRead.size)
                }
                report(entries)
            }
        }

    /** Drops everything that was worked out from a password. */
    suspend fun forget() = mutex.withLock {
        known.clear()
        key = newKey()
    }

    private suspend fun read(entry: CredentialSummary): Checked {
        val password = repository.getPassword(entry.id)
        return Checked(
            updatedAt = entry.updatedAtEpochMillis,
            fingerprint = password?.let(::fingerprint),
            weak = password?.let {
                try {
                    strength.isWeak(it, listOfNotNull(entry.username, entry.siteName, CredentialMatching.host(entry.siteUrl)))
                } catch (_: StrengthUnavailable) {
                    null
                }
            },
        )
    }

    private fun report(entries: List<CredentialSummary>): AuditReport {
        val readable = entries.filter { known[it.id]?.fingerprint != null }
        return AuditReport(
            checked = readable.size,
            reused = readable.groupBy { known[it.id]?.fingerprint }.values
                .filter(::isReuse)
                .sortedByDescending { it.size },
            weak = readable.filter { known[it.id]?.weak == true },
            unreadable = entries.filter { known[it.id]?.fingerprint == null },
            strengthChecked = readable.none { known[it.id]?.weak == null },
        )
    }

    /** One account stored twice has one password because it is one account. That is not reuse. */
    private fun isReuse(sharing: List<CredentialSummary>): Boolean =
        sharing.any { !CredentialMatching.isDuplicate(it, sharing.first()) && it !== sharing.first() }

    private fun fingerprint(password: String): String =
        Mac.getInstance(MAC).run {
            init(SecretKeySpec(key, MAC))
            doFinal(password.toByteArray()).toString(Charsets.ISO_8859_1)
        }

    private fun newKey() = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)

    private companion object {
        const val MAC = "HmacSHA256"
        const val KEY_BYTES = 32
    }
}
