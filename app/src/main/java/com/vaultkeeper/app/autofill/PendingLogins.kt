package com.vaultkeeper.app.autofill

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

// LEARN: Where a login waits between Android saying "the user tapped Save" and VaultKeeper's screen
// being up to show it. The two are different components, and what normally carries data between them
// is an Intent. Intents go through the system, which is free to write them down, so a password must
// not be in one. This keeps it in this app's own memory and lets the intent carry a random number
// that means nothing to anybody else.
//
// The price is that it is gone if Android kills the app in between. That is the right way round: the
// login was just typed and can be typed again, and the screen says that it was not saved.
//
// One at a time, taken once, and dropped after a minute if nobody comes for it.
class PendingLogins(private val scope: CoroutineScope) {

    private var token: String? = null
    private var login: FilledForm? = null
    private var expiry: Job? = null

    /** Keeps [login] and returns what to ask for it with. */
    @Synchronized
    fun hold(login: FilledForm): String {
        val token = UUID.randomUUID().toString()
        this.token = token
        this.login = login
        expiry?.cancel()
        expiry = scope.launch {
            delay(EXPIRY_MILLIS)
            take(token)
        }
        return token
    }

    @Synchronized
    fun isHeld(token: String): Boolean = token == this.token

    @Synchronized
    fun take(token: String): FilledForm? {
        if (token != this.token) return null
        return login.also {
            this.token = null
            login = null
        }
    }

    private companion object {
        const val EXPIRY_MILLIS = 60_000L
    }
}
