package com.vaultkeeper.app.domain.backup

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** [BackupLog] without the preference file. */
class FakeBackupLog(initial: BackupState = BackupState()) : BackupLog {
    override val state = MutableStateFlow(initial)

    override fun update(change: (BackupState) -> BackupState) = state.update(change)
}
