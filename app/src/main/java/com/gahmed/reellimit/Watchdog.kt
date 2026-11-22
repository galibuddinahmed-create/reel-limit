package com.gahmed.reellimit

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

/**
 * Every 15 minutes (and after a reboot) checks that the blocker is still switched on and running,
 * and posts a "Problem" notification if it isn't. An app can't switch accessibility back on itself.
 */
object Watchdog {

    private const val JOB_ID = 1
    private const val PERIOD_MS = 15 * 60_000L

    /** Missed checks in a row before the user is told. */
    private const val CHECKS_BEFORE_WARNING = 2

    fun schedule(context: Context) {
        val scheduler = context.systemService<JobScheduler>()
        if (scheduler.getPendingJob(JOB_ID) != null) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, WatchdogJob::class.java))
            .setPeriodic(PERIOD_MS)
            .setPersisted(true)
            .build()
        try {
            scheduler.schedule(job)
        } catch (e: Exception) {
            // The app still works; it just won't check on itself.
        }
    }

    fun check(context: Context) {
        when {
            !GuardService.accessGranted(context) -> if (Store.status().limits.setupDone) reportSwitchedOff(context)
            !GuardService.connected -> {
                Store.missedChecks += 1
                if (Store.missedChecks >= CHECKS_BEFORE_WARNING) {
                    Notifier.postProblem(
                        context,
                        "Reel Limit isn't running",
                        "Android stopped the blocker. In Settings → Accessibility, switch Reel Limit off and on again.",
                    )
                }
            }
            else -> {
                Store.missedChecks = 0
                Notifier.clearProblem(context)
            }
        }
        WatchService.update(context)
    }

    fun reportSwitchedOff(context: Context) = Notifier.postProblem(
        context,
        "Reel Limit is switched off",
        "Accessibility is off for Reel Limit, so Reels and TikTok aren't limited. Tap to switch it back on.",
    )
}

class WatchdogJob : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        Watchdog.check(this)
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean = false
}
