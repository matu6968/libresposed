package io.github.matu6968.libresposed

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import io.github.matu6968.libresposed.utils.BootGuard
import io.github.matu6968.libresposed.utils.LocalState
import io.github.matu6968.libresposed.utils.PrefManager

/** Schedules [BootCheckJob]; a receiver alone only gets ~10s, the check needs up to ~2 minutes. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }
        val job = JobInfo.Builder(BootCheckJob.JOB_ID, ComponentName(context, BootCheckJob::class.java))
            .setExpedited(true)
            .build()
        context.getSystemService(JobScheduler::class.java)?.schedule(job)
    }
}

/** Runs [BootGuard] after boot so a spoofed MAC that can't connect doesn't leave Wi-Fi broken. */
class BootCheckJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            try {
                if (PrefManager.awaitLoaded(PREFS_TIMEOUT_MS)) {
                    BootGuard.run()?.let { LocalState.setBootFallback(this, it) }
                }
            } finally {
                jobFinished(params, false)
            }
        }.start()
        return true
    }

    // If stopped early, the device is left either on the spoofed MAC (as before) or on the
    // permanent one; both are consistent, so there's nothing to retry.
    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        const val JOB_ID = 1001
        private const val PREFS_TIMEOUT_MS = 20_000L
    }
}
