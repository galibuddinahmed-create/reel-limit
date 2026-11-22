package com.gahmed.reellimit

import android.content.Context
import android.os.PowerManager

/**
 * Answers "is the blocker working, and how long is left?" for the permanent notification and the
 * main screen. [evaluate] is plain Kotlin so it can be unit-tested; [report] gathers the facts.
 */
object Health {

    enum class Level { OK, WARN, BAD }

    class Report(val level: Level, val title: String, val text: String, val problems: List<String>)

    data class Facts(
        val granted: Boolean,
        val connected: Boolean,
        val setupDone: Boolean,
        val notifications: Boolean,
        val batteryUnrestricted: Boolean,
        val remainingMs: Long,
        val limitMs: Long,
        val paused: Boolean,
        val brokenApps: List<String>,
    )

    fun evaluate(f: Facts): Report {
        val problems = mutableListOf<String>()
        if (f.brokenApps.isNotEmpty()) {
            problems += "${f.brokenApps.joinToString(" and ")} may have changed in an update, so blocking might not " +
                "work there. Open Settings → Screen check and send the file to Claude."
        }
        if (!f.batteryUnrestricted) {
            problems += "Battery optimisation is on, so the phone may stop the blocker. See the Phone setup guide."
        }
        if (!f.notifications) {
            problems += "Notifications are off, so you won't be warned if the blocker stops. See the Phone setup guide."
        }

        if (!f.granted) {
            val text = if (f.setupDone) "Accessibility is switched off, so nothing is blocked. Tap to fix."
            else "Finish the phone setup to switch it on."
            return Report(Level.BAD, "❌ Blocker is off", text, problems)
        }
        if (!f.connected) {
            return Report(
                Level.BAD, "⚠️ Blocker isn't running",
                "In Accessibility, switch Reel Limit off and on again.",
                problems,
            )
        }

        val title = when {
            f.paused -> "⏸ Paused for today"
            f.remainingMs <= 0 -> "⛔ Video time used up"
            else -> "⏳ ${Times.minutesLeft(f.remainingMs)} min left today"
        }
        val text = when {
            f.brokenApps.isNotEmpty() -> "⚠️ Detection may need fixing for ${f.brokenApps.joinToString(" and ")}."
            !f.setupDone -> "Test mode: tap to finish setup."
            f.paused -> "Reels and TikTok aren't blocked until midnight."
            f.remainingMs <= 0 -> "Messages still work. Videos are back at midnight."
            else -> "Reels and TikTok share ${Times.watched(f.limitMs)} a day. Messages don't count."
        }
        return Report(if (problems.isEmpty()) Level.OK else Level.WARN, title, text, problems)
    }

    fun report(context: Context): Report {
        val status = Store.status()
        return evaluate(
            Facts(
                granted = GuardService.accessGranted(context),
                connected = GuardService.connected,
                setupDone = status.limits.setupDone,
                notifications = Notifier.notificationsAllowed(context),
                batteryUnrestricted = context.systemService<PowerManager>()
                    .isIgnoringBatteryOptimizations(context.packageName),
                remainingMs = status.remainingMs,
                limitMs = status.limitMs,
                paused = status.paused,
                brokenApps = Store.detectionMayBeBroken().map { it.label },
            )
        )
    }
}
