package com.vaultkeeper.app.domain.autofill

// LEARN: What is handed to the app being filled: these two, and not the entry they came from. The
// entry has a name, notes and a one-time code key, which are none of that app's business, and the
// surest way not to pass them on is for the code that does the passing never to have them.
data class PickedLogin(val username: String, val password: String)
