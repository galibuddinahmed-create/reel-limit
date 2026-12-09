package com.gahmed.reellimit

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import java.time.ZoneId

/** Everything about today, as one consistent reading. */
class Status(val budget: BudgetState, val limits: LimitState) {
    val today: Long get() = budget.today.day
    val limitMs: Long get() = LimitPolicy.limitMs(limits)
    val remainingMs: Long get() = Budget.remaining(budget, limitMs)
    val paused: Boolean get() = LimitPolicy.isPaused(limits, today)
}

/**
 * The timer and the rules, saved between launches. Shared by the blocker's thread and the screens,
 * so every entry point is synchronized.
 */
object Store {

    private const val SAVE_EVERY_MS = 5_000L

    /** Scans of a new app version without one familiar screen before saying detection may be broken. */
    private const val UNRECOGNISED_LIMIT = 180

    private lateinit var app: Context
    private lateinit var sp: SharedPreferences
    private lateinit var budget: BudgetState
    private lateinit var limits: LimitState
    private var anchor: ClockAnchor? = null
    private var lastSaved = 0L
    private val unrecognised = HashMap<Target, Int>()

    @Synchronized
    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        sp = app.getSharedPreferences("reel_limit", Context.MODE_PRIVATE)

        if (sp.contains(K_ANCHOR_WALL)) {
            anchor = ClockAnchor(sp.getLong(K_ANCHOR_WALL, 0), sp.getLong(K_ANCHOR_ELAPSED, 0), sp.getInt(K_ANCHOR_BOOT, 0))
        }
        budget = if (sp.contains(K_DAY)) {
            BudgetState(
                today = DayUse(sp.getLong(K_DAY, 0), sp.getLong(K_INSTAGRAM, 0), sp.getLong(K_TIKTOK, 0)),
                nextResetAt = sp.getLong(K_RESET_AT, 0),
                history = Budget.decodeHistory(sp.getString(K_HISTORY, "").orEmpty()),
            )
        } else {
            Budget.start(now(), ZoneId.systemDefault())
        }
        limits = LimitState(
            minutes = sp.getInt(K_MINUTES, LimitPolicy.DEFAULT_MINUTES),
            pendingMinutes = sp.getInt(K_PENDING_MINUTES, -1),
            pendingDay = sp.getLong(K_PENDING_DAY, -1),
            pauseDay = sp.getLong(K_PAUSE_DAY, -1),
            setupDone = sp.getBoolean(K_SETUP_DONE, false),
            setupStartedDay = sp.getLong(K_SETUP_STARTED, -1),
            shortTest = sp.getBoolean(K_SHORT_TEST, false),
        )
        refresh()
        save()
    }

    @Synchronized
    fun status(): Status {
        refresh()
        return Status(budget, limits)
    }

    @Synchronized
    fun addWatched(target: Target, ms: Long) {
        refresh()
        budget = Budget.add(budget, target, ms)
        if (SystemClock.elapsedRealtime() - lastSaved >= SAVE_EVERY_MS) save()
    }

    /** Saves now, so a restart loses nothing. */
    @Synchronized
    fun flush() = save()

    @Synchronized
    fun change(edit: (LimitState, today: Long) -> LimitState) {
        refresh()
        limits = edit(limits, budget.today.day)
        save()
    }

    /** Setup's day starts when the blocker first connects. */
    fun markBlockerStarted() = change { state, today ->
        if (state.setupDone || state.setupStartedDay >= 0) state else state.copy(setupStartedDay = today)
    }

    /** Only once: ends setup and wipes the minutes spent testing. */
    @Synchronized
    fun finishSetup() {
        refresh()
        if (limits.setupDone) return
        limits = LimitPolicy.finishSetup(limits)
        budget = budget.copy(today = DayUse(budget.today.day))
        save()
    }

    @Synchronized
    fun resetDuringSetup() {
        refresh()
        if (limits.setupDone) return
        budget = budget.copy(today = DayUse(budget.today.day))
        save()
    }

    var showCountdown: Boolean
        get() = sp.getBoolean(K_COUNTDOWN, true)
        set(value) = sp.edit().putBoolean(K_COUNTDOWN, value).apply()

    var missedChecks: Int
        get() = sp.getInt(K_MISSED, 0)
        set(value) = sp.edit().putInt(K_MISSED, value).apply()

    var notificationPermissionAsked: Boolean
        get() = sp.getBoolean(K_ASKED, false)
        set(value) = sp.edit().putBoolean(K_ASKED, value).apply()

    var foregroundKeepAlive: Boolean
        get() = sp.getBoolean(K_KEEP_ALIVE, false)
        set(value) = sp.edit().putBoolean(K_KEEP_ALIVE, value).apply()

    // --- Has an Instagram or TikTok update broken detection? -----------------------------

    @Synchronized
    fun noteScan(target: Target, version: String, recognised: Boolean) {
        if (sp.getString(K_GOOD_VERSION + target.name, null) == version) return
        if (recognised) {
            unrecognised.remove(target)
            sp.edit().putString(K_GOOD_VERSION + target.name, version).remove(K_STALE + target.name).apply()
            return
        }
        val count = (unrecognised[target] ?: 0) + 1
        unrecognised[target] = count
        if (count == UNRECOGNISED_LIMIT) sp.edit().putBoolean(K_STALE + target.name, true).apply()
    }

    fun detectionMayBeBroken(): List<Target> = Target.entries.filter { sp.getBoolean(K_STALE + it.name, false) }

    // -------------------------------------------------------------------------------------

    private fun now(): Long {
        val resolver = app.contentResolver
        val result = TrustedClock.read(
            anchor = anchor,
            wall = System.currentTimeMillis(),
            elapsed = SystemClock.elapsedRealtime(),
            boot = Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, 0),
            automatic = Settings.Global.getInt(resolver, Settings.Global.AUTO_TIME, 1) == 1,
        )
        anchor = result.anchor
        return result.now
    }

    private fun refresh() {
        val rolled = Budget.roll(budget, now(), ZoneId.systemDefault())
        val settled = LimitPolicy.settle(limits, rolled.today.day)
        val changed = rolled != budget || settled != limits
        budget = rolled
        limits = settled
        if (changed) save()
    }

    private fun save() {
        lastSaved = SystemClock.elapsedRealtime()
        sp.edit().apply {
            putLong(K_DAY, budget.today.day)
            putLong(K_INSTAGRAM, budget.today.instagramMs)
            putLong(K_TIKTOK, budget.today.tiktokMs)
            putLong(K_RESET_AT, budget.nextResetAt)
            putString(K_HISTORY, Budget.encodeHistory(budget.history))
            putInt(K_MINUTES, limits.minutes)
            putInt(K_PENDING_MINUTES, limits.pendingMinutes)
            putLong(K_PENDING_DAY, limits.pendingDay)
            putLong(K_PAUSE_DAY, limits.pauseDay)
            putBoolean(K_SETUP_DONE, limits.setupDone)
            putLong(K_SETUP_STARTED, limits.setupStartedDay)
            putBoolean(K_SHORT_TEST, limits.shortTest)
            anchor?.let {
                putLong(K_ANCHOR_WALL, it.wall)
                putLong(K_ANCHOR_ELAPSED, it.elapsed)
                putInt(K_ANCHOR_BOOT, it.boot)
            }
        }.apply()
    }

    private const val K_DAY = "day"
    private const val K_INSTAGRAM = "instagram_ms"
    private const val K_TIKTOK = "tiktok_ms"
    private const val K_RESET_AT = "reset_at"
    private const val K_HISTORY = "history"
    private const val K_MINUTES = "minutes"
    private const val K_PENDING_MINUTES = "pending_minutes"
    private const val K_PENDING_DAY = "pending_day"
    private const val K_PAUSE_DAY = "pause_day"
    private const val K_SETUP_DONE = "setup_done"
    private const val K_SETUP_STARTED = "setup_started"
    private const val K_SHORT_TEST = "short_test"
    private const val K_ANCHOR_WALL = "anchor_wall"
    private const val K_ANCHOR_ELAPSED = "anchor_elapsed"
    private const val K_ANCHOR_BOOT = "anchor_boot"
    private const val K_COUNTDOWN = "countdown"
    private const val K_MISSED = "missed_checks"
    private const val K_ASKED = "notifications_asked"
    private const val K_KEEP_ALIVE = "foreground_keep_alive"
    private const val K_GOOD_VERSION = "good_version_"
    private const val K_STALE = "stale_"
}
