package com.gahmed.reellimit

import android.accessibilityservice.AccessibilityService
import android.content.pm.ApplicationInfo
import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.gahmed.reellimit.detect.Surface

/**
 * When the time is used up: press Messages / Inbox, else go Back, else cover the video.
 *
 * It only acts after seeing the video twice in a row, at most once a second, and goes Back at most
 * twice, so it can't fire in a loop or push the user out of a chat.
 */
class Enforcer(private val service: AccessibilityService, private val overlays: Overlays) {

    class Result(val cover: Cover?, val checkAgainMs: Long)

    private class Episode {
        var firstSeen = 0L
        var lastBlocked = 0L
        var lastTry = 0L
        var attempts = 0
        var backs = 0
        var told = false
    }

    private val episodes = HashMap<Target, Episode>()
    private val debuggable = service.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    fun block(seen: Seen, status: Status, now: Long): Result {
        var episode = episodes[seen.target]
        if (episode == null || now - episode.lastBlocked > EPISODE_GAP_MS) {
            episode = Episode().also { it.firstSeen = now }
            episodes[seen.target] = episode
        }
        episode.lastBlocked = now

        if (seen.pictureInPicture) return Result(coverFor(seen, status), RECHECK_MS)
        if (now - episode.firstSeen < CONFIRM_MS) return Result(null, CONFIRM_MS)

        val gap = if (episode.attempts >= ATTEMPTS_BEFORE_COVER) RETRY_WHEN_COVERED_MS else RETRY_MS
        if (episode.lastTry == 0L || now - episode.lastTry >= gap) {
            episode.lastTry = now
            episode.attempts++
            val acted = leaveVideo(seen, episode)
            if (acted && !episode.told) {
                episode.told = true
                overlays.banner("Today's video time is used up. Messages still work.")
            }
            if (!acted) episode.attempts = ATTEMPTS_BEFORE_COVER
        }

        val stuck = episode.attempts >= ATTEMPTS_BEFORE_COVER && now - episode.firstSeen >= COVER_AFTER_MS
        return Result(if (stuck) coverFor(seen, status) else null, RECHECK_MS)
    }

    /** Called when the app shows something that's allowed. */
    fun allowed(target: Target, now: Long) {
        val episode = episodes[target] ?: return
        // A short gap can just be the screen changing in the middle of leaving.
        if (now - episode.lastBlocked > EPISODE_GAP_MS) episodes.remove(target)
    }

    private fun leaveVideo(seen: Seen, episode: Episode): Boolean {
        val exit = seen.reading.exit
        val screen = seen.screen
        if (exit != null && screen != null && press(screen.nodes[exit].handle as? AccessibilityNodeInfo)) {
            log("pressed messages in ${seen.target}")
            return true
        }
        // Back acts on whichever app has focus, and on TikTok's main screen it would close TikTok.
        val backIsSafe = seen.focused && seen.surface == Surface.SHORT_VIDEO &&
            !(seen.target == Target.TIKTOK && seen.reading.tabBar)
        if (backIsSafe && episode.backs < MAX_BACKS) {
            episode.backs++
            if (service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)) {
                log("pressed back in ${seen.target}")
                return true
            }
        }
        return false
    }

    /** Presses a tab: the clickable view is the node itself, or the cell around it, or inside it. */
    private fun press(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        var current: AccessibilityNodeInfo? = node
        for (level in 0..2) {
            val candidate = current ?: break
            if (candidate.isClickable && candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            current = candidate.parent
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (child.isClickable && child.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        return false
    }

    private fun coverFor(seen: Seen, status: Status): Cover? {
        if (!seen.clearAbove) return null
        val area = Rect(seen.bounds)
        if (!seen.pictureInPicture) {
            // Room at the top for pop-up notifications (the trading alarms' "Stop alarm").
            if (seen.bounds.top < service.dp(TOP_STRIP_DP)) area.top = service.dp(TOP_STRIP_DP)
            // And at the bottom for the app's own buttons, so messages stay reachable.
            val tabs = seen.reading.tabBarTop?.let { seen.bounds.top + it }
            area.bottom = tabs ?: (seen.bounds.bottom - (seen.bounds.height() * BOTTOM_STRIP).toInt())
        }
        if (area.height() <= 0) return null
        log("cover over ${seen.target}")
        return Cover(
            area = area,
            target = seen.target,
            packageName = seen.packageName,
            compact = seen.pictureInPicture,
            limitText = if (status.limitMs == 0L) "Videos are switched off today." else
                "You've used today's ${Times.watched(status.limitMs)} of Reels and TikTok.",
        )
    }

    private fun log(message: String) {
        if (debuggable) Log.d("ReelLimit", "action $message")
    }

    private companion object {
        const val CONFIRM_MS = 200L
        const val RECHECK_MS = 400L
        const val RETRY_MS = 1_000L
        const val RETRY_WHEN_COVERED_MS = 1_500L
        const val COVER_AFTER_MS = 1_800L
        const val EPISODE_GAP_MS = 2_500L
        const val ATTEMPTS_BEFORE_COVER = 2
        const val MAX_BACKS = 2
        const val TOP_STRIP_DP = 120
        const val BOTTOM_STRIP = 0.14
    }
}
