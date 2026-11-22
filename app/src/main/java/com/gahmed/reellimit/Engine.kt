package com.gahmed.reellimit

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.pm.ApplicationInfo
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.gahmed.reellimit.detect.InstagramRules
import com.gahmed.reellimit.detect.Reading
import com.gahmed.reellimit.detect.Screen
import com.gahmed.reellimit.detect.ScreenReader
import com.gahmed.reellimit.detect.Surface
import com.gahmed.reellimit.detect.TikTokRules

/** One watched app as it is on screen right now. */
class Seen(
    val target: Target,
    val packageName: String,
    val bounds: Rect,
    val screen: Screen?,
    val reading: Reading,
    val surface: Surface,
    val focused: Boolean,
    val pictureInPicture: Boolean,
    /** Nothing from another app (or the notification shade) is above it, so it's safe to draw over. */
    val clearAbove: Boolean,
)

/**
 * While Instagram or TikTok is on screen, looks every half second: works out the kind of screen,
 * runs the timer and, when the time is used up, has [Enforcer] move the user to messages.
 *
 * The rest of the time the screen is on, it checks every two seconds which app is in front: an app
 * that has just started doesn't always send events, so waiting for them would let videos through.
 *
 * Everything here runs on one background thread. Of any other app's window only the package name
 * is read, to know when Instagram or TikTok is no longer in front.
 */
class Engine(private val service: AccessibilityService) {

    private val thread = HandlerThread("reel-limit").apply { start() }
    private val handler = Handler(thread.looper)
    private val overlays = Overlays(service)
    private val enforcer = Enforcer(service, overlays)
    private val power = service.systemService<PowerManager>()
    private val keyguard = service.systemService<KeyguardManager>()
    private val debuggable = service.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    private val trackers = Target.entries.associateWith { SentVideoTracker() }
    private val lastSeen = HashMap<Target, Long>()
    private val activities = HashMap<Target, String>()
    private val versions = HashMap<String, Pair<Long, String>>()

    private var counting: Target? = null
    private var countedAt = 0L
    private var lastScan = 0L
    private var tracking = false
    private var emptyScans = 0
    private var notifiedMinutes = -1L

    private val scanTask = Runnable { safeScan() }
    private var scanDueAt = Long.MAX_VALUE

    fun poke() {
        handler.post { scanIn(0) }
    }

    fun onEvent(event: AccessibilityEvent) {
        val type = event.eventType
        val target = Target.of(event.packageName?.toString())
        val className = event.className?.toString()
        val scrolledTo = if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED && target != null) event.fromIndex else -1
        val sideways = scrolledTo >= 0 && Build.VERSION.SDK_INT >= 28 &&
            event.scrollDeltaX !in -1..0 // -1 means "not given"
        val source = if (scrolledTo >= 0 && !sideways) event.source else null

        handler.post {
            if (target != null && type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && className != null &&
                className.endsWith("Activity")
            ) {
                activities[target] = className
            }
            if (target != null && source != null) {
                try {
                    if (isVideoPager(target, source)) {
                        trackers.getValue(target).onPage(scrolledTo, SystemClock.elapsedRealtime())
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "couldn't read a scroll", e)
                }
            }
            val sinceScan = SystemClock.elapsedRealtime() - lastScan
            val soon = type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                type == AccessibilityEvent.TYPE_WINDOWS_CHANGED
            if (target != null || tracking) scanIn(if (soon) 50 else (MIN_GAP_MS - sinceScan).coerceAtLeast(0))
        }
    }

    private fun isVideoPager(target: Target, source: AccessibilityNodeInfo): Boolean {
        val ids = listOfNotNull(
            ScreenReader.entryName(source.viewIdResourceName),
            ScreenReader.entryName(source.parent?.viewIdResourceName),
        )
        return when (target) {
            Target.INSTAGRAM -> ids.any { it in InstagramRules.PAGERS }
            Target.TIKTOK -> {
                val bounds = Rect().also { source.getBoundsInScreen(it) }
                val tall = bounds.height() >= service.resources.displayMetrics.heightPixels * 0.75
                tall && (source.className?.contains("ViewPager") == true || ids.any { it.contains("pager") })
            }
        }
    }

    /** An earlier request wins, so a stream of events can't keep putting a scan off. */
    private fun scanIn(delayMs: Long) {
        val due = SystemClock.uptimeMillis() + delayMs
        if (due >= scanDueAt) return
        scanDueAt = due
        handler.removeCallbacks(scanTask)
        handler.postAtTime(scanTask, due)
    }

    private fun safeScan() {
        scanDueAt = Long.MAX_VALUE
        try {
            scan()
        } catch (e: Exception) {
            // Never leave a cover up, and never crash: Android would switch the blocker off.
            Log.w(TAG, "scan failed", e)
            overlays.show(null, null)
            counting = null
            scanIn(if (tracking) TICK_MS else IDLE_TICK_MS)
        }
    }

    private fun scan() {
        val now = SystemClock.elapsedRealtime()
        lastScan = now

        val before = Store.status()
        val wasCounting = counting
        counting = null
        wasCounting?.let { Store.addWatched(it, (now - countedAt).coerceIn(0, MAX_STEP_MS)) }

        val screenOn = power.isInteractive
        if (!screenOn || keyguard.isKeyguardLocked) {
            stopWatching(wasCounting != null)
            tracking = false
            // With the screen off, SCREEN_ON starts it again.
            if (screenOn) scanIn(IDLE_TICK_MS)
            return
        }

        freshenCache()
        val seen = look(now)
        val status = Store.status()

        if (seen.isEmpty()) {
            stopWatching(wasCounting != null)
            // A window is briefly unreadable while it changes, so keep looking quickly for a moment.
            if (tracking && ++emptyScans >= EMPTY_SCANS_BEFORE_IDLE) tracking = false
            scanIn(if (tracking) TICK_MS else IDLE_TICK_MS)
            return
        }
        tracking = true
        emptyScans = 0

        var cover: Cover? = null
        var countdown: Countdown? = null
        var next = TICK_MS

        for (s in seen) {
            val decision = Decision.of(s.surface, status.remainingMs, status.paused)
            if (decision.blocks) {
                val result = enforcer.block(s, status, now)
                if (result.cover != null) cover = result.cover
                next = minOf(next, result.checkAgainMs)
            } else {
                enforcer.allowed(s.target, now)
                // One timer for both, so split screen doesn't count twice.
                if (decision.counts && counting == null) {
                    counting = s.target
                    countedAt = now
                    if (!status.paused && Store.showCountdown && s.clearAbove && !s.pictureInPicture) {
                        countdown = Countdown(Times.countdown(status.remainingMs), s.bounds)
                    }
                }
            }
            if (debuggable) {
                Log.d(
                    TAG,
                    "scan app=${s.target} read=${s.reading.surface} surface=${s.surface} blocks=${decision.blocks} " +
                        "used=${status.budget.today.totalMs} left=${status.remainingMs}",
                )
            }
        }

        overlays.show(countdown, cover)
        if (wasCounting != null && counting == null) Store.flush()
        if (counting != null && !status.paused) warn(before.remainingMs, status.remainingMs)

        val minutes = Times.minutesLeft(status.remainingMs)
        if (minutes != notifiedMinutes) {
            notifiedMinutes = minutes
            WatchService.refresh(service)
        }
        scanIn(next)
    }

    private fun warn(before: Long, after: Long) {
        for (minutes in WARN_AT_MINUTES) {
            val at = minutes * 60_000L
            if (before > at && after in 1..at) {
                overlays.banner(if (minutes == 1) "1 minute of videos left today" else "$minutes minutes of videos left today")
            }
        }
    }

    private fun stopWatching(wasCounting: Boolean) {
        overlays.show(null, null)
        if (wasCounting) Store.flush()
        val minutes = Times.minutesLeft(Store.status().remainingMs)
        if (minutes != notifiedMinutes) {
            notifiedMinutes = minutes
            WatchService.refresh(service)
        }
    }

    /**
     * Android caches windows and views, and only refreshes them on events from Instagram and
     * TikTok. Without this the app wouldn't notice the user leaving for another app.
     */
    private fun freshenCache() {
        if (Build.VERSION.SDK_INT >= 33) {
            service.clearCache()
        } else {
            service.serviceInfo?.let { service.serviceInfo = it } // clears the cache on older Android
        }
    }

    private fun look(now: Long): List<Seen> {
        class Win(val info: AccessibilityWindowInfo, val bounds: Rect, val root: AccessibilityNodeInfo?, val pkg: String?) {
            val target = Target.of(pkg)
        }

        val all = service.windows.sortedByDescending { it.layer }
        val shadeLayer = all.filter { it.type == AccessibilityWindowInfo.TYPE_SYSTEM && it.isFocused }.maxOfOrNull { it.layer }

        val apps = all.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.map { info ->
            val bounds = Rect().also { info.getBoundsInScreen(it) }
            val root = if (Build.VERSION.SDK_INT >= 33) {
                info.getRoot(AccessibilityNodeInfo.FLAG_PREFETCH_ANCESTORS) // nothing from inside the window
            } else {
                info.root
            }
            Win(info, bounds, root, root?.packageName?.toString())
        }.filter { !it.bounds.isEmpty }

        val result = mutableListOf<Seen>()
        for (target in Target.entries) {
            val mine = apps.filter { it.target == target }
            if (mine.isEmpty()) continue
            val main = mine.maxBy { area(it.bounds) }

            var obscured = false
            var clearAbove = shadeLayer == null || shadeLayer < main.info.layer
            for (other in apps.takeWhile { it !== main }) {
                if (other.target == target) continue
                val overlap = Rect(other.bounds)
                if (!overlap.intersect(main.bounds)) continue
                clearAbove = false
                if (area(overlap) > area(main.bounds) / 2) obscured = true
            }
            if (obscured) continue

            if (now - (lastSeen[target] ?: now) > FORGET_AFTER_MS) trackers.getValue(target).reset()
            lastSeen[target] = now
            val pkg = main.pkg ?: continue

            if (main.info.isInPictureInPictureMode) {
                // Instagram's floating window is a video call. TikTok's is a video.
                if (target == Target.TIKTOK) {
                    result += Seen(
                        target, pkg, main.bounds, null, Reading(Surface.SHORT_VIDEO), Surface.SHORT_VIDEO,
                        focused = false, pictureInPicture = true, clearAbove = clearAbove,
                    )
                }
                continue
            }

            // A chat or sent Reel can be its own window over the main one; the top one known wins.
            var picked: Pair<Win, Pair<Screen, Reading>>? = null
            for (win in mine) {
                val root = win.root ?: continue
                val screen = ScreenReader.read(root, target, win.bounds, activities[target])
                val reading = when (target) {
                    Target.INSTAGRAM -> InstagramRules.read(screen)
                    Target.TIKTOK -> TikTokRules.read(screen)
                }
                if (picked == null || reading.surface != Surface.OTHER) picked = win to (screen to reading)
                if (reading.surface != Surface.OTHER) break
            }
            val (win, found) = picked ?: continue
            val (screen, reading) = found
            val surface = trackers.getValue(target).update(reading, now)

            val version = version(pkg, now)
            Store.noteScan(target, version, reading.surface != Surface.OTHER || reading.tabBar)
            if (ScreenRecorder.recording) ScreenRecorder.capture(target, version, screen, reading, surface)

            result += Seen(
                target, pkg, win.bounds, screen, reading, surface,
                focused = mine.any { it.info.isFocused || it.info.isActive },
                pictureInPicture = false,
                clearAbove = clearAbove,
            )
        }
        return result
    }

    private fun version(pkg: String, now: Long): String {
        versions[pkg]?.let { (at, version) -> if (now - at < VERSION_CACHE_MS) return version }
        val version = service.installedVersion(pkg) ?: "?"
        versions[pkg] = now to version
        return version
    }

    private fun area(r: Rect): Long = r.width().toLong() * r.height()

    fun shutdown() {
        handler.removeCallbacksAndMessages(null)
        handler.post {
            Store.flush()
            thread.quit()
        }
        overlays.destroy()
    }

    private companion object {
        const val TAG = "ReelLimit"
        const val TICK_MS = 500L
        const val MIN_GAP_MS = 350L
        const val MAX_STEP_MS = 3_000L
        const val EMPTY_SCANS_BEFORE_IDLE = 4
        const val IDLE_TICK_MS = 2_000L
        const val FORGET_AFTER_MS = 30_000L
        const val VERSION_CACHE_MS = 30_000L
        val WARN_AT_MINUTES = listOf(5, 1)
    }
}
