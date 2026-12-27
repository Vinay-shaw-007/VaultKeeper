package com.vaultkeeper.app.presentation.navigation

// LEARN: Route strings are centralised so a destination is declared once and referenced by name,
// which is what stops "edit/{id}" in the graph from drifting away from "edit/1" at the call site.
// The pattern constants and the builder functions are separate on purpose: NavHost registers the
// pattern (with the {id} placeholder), while callers navigate with a filled-in path.
// Navigation's type-safe routes would be a possible swap now that the kotlinx-serialization plugin
// is present (added for the export format), but the graph deliberately still uses strings —
// migrating is a real change to every call site, not a free upgrade.
object VaultRoute {

    const val ARG_ID: String = "id"

    /**
     * First-run introduction, shown ahead of [SET_PIN] and never again.
     *
     * No stored "already seen" flag decides this: LockedGraph starts here exactly when no PIN
     * exists, so a vault existing *is* the record that
     * onboarding happened. It reveals nothing -- it is composed before any key exists -- which is
     * why it is the one destination allowed to sit ahead of the lock.
     */
    const val ONBOARDING: String = "onboarding"

    /** First-run only, and reached only through [ONBOARDING]. */
    const val SET_PIN: String = "set_pin"

    const val LOCK: String = "lock"
    const val LIST: String = "list"
    const val ADD: String = "add"
    const val EDIT: String = "edit/{id}"
    const val DETAIL: String = "detail/{id}"

    /**
     * Backup and restore. Reachable only from LIST, i.e. only after an unlock.
     *
     * Being downstream of the lock is the structural half of the guarantee; the export flow also
     * re-authenticates before it writes anything, because this is the one destination that can put
     * every password into a file that leaves the device.
     */
    const val BACKUP: String = "backup"

    /**
     * Managing groups. Reachable only from LIST, so it too sits behind the unlock.
     *
     * It holds no passwords -- a group is a name and a count -- but the count alone leaks how much
     * is in the vault, and there is no reason for any destination in this app to be reachable
     * before the vault is open.
     */
    const val GROUPS: String = "groups"

    /** Moving in from another password manager. Behind the unlock because it writes to the vault. */
    const val IMPORT_CSV: String = "import_csv"

    /** Filling in other apps: switching it on, in Android and in Chrome, and what it offers. */
    const val AUTOFILL: String = "autofill"

    /** Finds passwords used twice or easy to guess. Behind the unlock because it reads them all. */
    const val CHECK_PASSWORDS: String = "check_passwords"

    /** Change the PIN, when to lock, the privacy policy and the licences. */
    const val SETTINGS: String = "settings"

    /**
     * Changing the PIN. Behind the unlock like everything else here, and it asks again anyway: an
     * open vault only proves that its owner was there a while ago.
     */
    const val CHANGE_PIN: String = "change_pin"

    const val LICENCES: String = "licences"

    fun edit(id: Long): String = "edit/$id"

    fun detail(id: Long): String = "detail/$id"
}
