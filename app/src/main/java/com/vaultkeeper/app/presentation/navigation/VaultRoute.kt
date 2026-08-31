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
     * No stored "already seen" flag decides this: MainActivity sends a launch here on exactly the
     * condition that would otherwise send it to SET_PIN, so a vault existing *is* the record that
     * onboarding happened. It reveals nothing -- it is composed before any key exists -- which is
     * why it is the one destination allowed to sit ahead of the lock.
     */
    const val ONBOARDING: String = "onboarding"

    /** First-run only. Which of SET_PIN and LOCK opens the app is decided in MainActivity. */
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

    fun edit(id: Long): String = "edit/$id"

    fun detail(id: Long): String = "detail/$id"
}
