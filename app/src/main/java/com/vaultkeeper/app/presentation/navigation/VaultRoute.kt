package com.vaultkeeper.app.presentation.navigation

// LEARN: Route strings are centralised so a destination is declared once and referenced by name,
// which is what stops "edit/{id}" in the graph from drifting away from "edit/1" at the call site.
// The pattern constants and the builder functions are separate on purpose: NavHost registers the
// pattern (with the {id} placeholder), while callers navigate with a filled-in path.
// Phase 2 could swap this for Navigation's type-safe routes, which needs the kotlinx-serialization
// plugin — a dependency this phase deliberately does not add.
object VaultRoute {

    const val ARG_ID: String = "id"

    const val LOCK: String = "lock"
    const val LIST: String = "list"
    const val ADD: String = "add"
    const val EDIT: String = "edit/{id}"
    const val DETAIL: String = "detail/{id}"

    fun edit(id: Long): String = "edit/$id"

    fun detail(id: Long): String = "detail/$id"
}
