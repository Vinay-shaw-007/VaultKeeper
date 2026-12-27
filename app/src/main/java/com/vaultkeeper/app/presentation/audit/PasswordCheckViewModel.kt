package com.vaultkeeper.app.presentation.audit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.domain.password.AuditReport
import com.vaultkeeper.app.domain.password.PasswordAudit
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.security.VaultSession
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PasswordCheckState(
    /** The last finished check, or null if there has been none since the vault was opened. */
    val report: AuditReport? = null,
    /** How far the current check has got, from 0 to 1, or null if none is running. */
    val progress: Float? = 0f,
)

// LEARN: The check follows the vault, so there is no button to run it again. Fix one entry, come
// back, and it has moved off the list, for the price of reading that one password.
//
// What it has worked out must not outlive the vault being open. This ViewModel does, because a lock
// keeps the vault's screens for the moment it opens again, so it watches the session itself: on a
// lock the report and everything behind it are dropped, even if the user had gone on from here to
// another screen, and after the next unlock the check starts from nothing.
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PasswordCheckViewModel @Inject constructor(
    private val repository: CredentialRepository,
    private val audit: PasswordAudit,
    session: VaultSession,
) : ViewModel() {

    private var lastReport: AuditReport? = null

    val state: StateFlow<PasswordCheckState> = session.unlocked
        .flatMapLatest { open -> if (open) check() else flowOf(PasswordCheckState()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(CACHE_TIMEOUT_MILLIS),
            initialValue = PasswordCheckState(),
        )

    init {
        viewModelScope.launch {
            session.unlocked.collect { open ->
                if (!open) {
                    lastReport = null
                    audit.forget()
                }
            }
        }
    }

    // Conflated, because progress is only worth drawing at the speed somebody can watch it.
    private fun check(): Flow<PasswordCheckState> = channelFlow {
        repository.observeAll().collectLatest { entries ->
            val report = audit.check(entries) { trySend(PasswordCheckState(lastReport, it)) }
            lastReport = report
            send(PasswordCheckState(report, progress = null))
        }
    }.conflate()

    private companion object {
        const val CACHE_TIMEOUT_MILLIS = 5_000L
    }
}
