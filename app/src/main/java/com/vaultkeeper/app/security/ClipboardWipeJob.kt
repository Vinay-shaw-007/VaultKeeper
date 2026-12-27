package com.vaultkeeper.app.security

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import androidx.core.content.getSystemService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

// LEARN: The clipboard wipe that does not depend on this process still running. SecureClipboard's
// own timer is a coroutine, and a coroutine in a frozen process does not tick and in a killed one
// does not exist. A job is held by the system, which will wake or restart the app to run it.
//
// JobScheduler rather than the alternatives, because of what each would cost. An exact alarm and a
// foreground service both need a permission, and this app's permission list is short enough to be
// quoted in its store listing. WorkManager needs none but is a library, with a database of its own,
// wrapped around this same class.
//
// It is late by design: the system may batch it, so it can land well after the thirty seconds.
// That is why it is the backstop and not the mechanism.
@AndroidEntryPoint
class ClipboardWipeJobService : JobService() {

    @Inject
    lateinit var clipboard: SecureClipboard

    override fun onStartJob(params: JobParameters): Boolean {
        clipboard.wipe()
        return false // The work is finished; nothing is still running.
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}

/** [ClipboardWipeBackstop] over JobScheduler. */
class JobSchedulerWipeBackstop(private val context: Context) : ClipboardWipeBackstop {

    private val scheduler: JobScheduler?
        get() = context.getSystemService()

    override fun schedule(delayMillis: Long) {
        val service = ComponentName(context, ClipboardWipeJobService::class.java)
        // Latency only, with no deadline to match. Newer Android versions reject a job whose
        // window between the two is shorter than fifteen minutes.
        scheduler?.schedule(
            JobInfo.Builder(JOB_ID, service).setMinimumLatency(delayMillis).build(),
        )
    }

    override fun cancel() {
        scheduler?.cancel(JOB_ID)
    }

    private companion object {
        const val JOB_ID = 1
    }
}
