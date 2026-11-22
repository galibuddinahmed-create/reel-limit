package com.gahmed.reellimit

import com.gahmed.reellimit.detect.Surface

/**
 * @param pendingMinutes a higher limit waiting for [pendingDay], or -1
 * @param pauseDay the day the blocker is paused for, or -1
 * @param setupStartedDay the day the blocker first connected during setup, or -1
 * @param shortTest the one-minute test limit, possible only during setup
 */
data class LimitState(
    val minutes: Int = LimitPolicy.DEFAULT_MINUTES,
    val pendingMinutes: Int = -1,
    val pendingDay: Long = -1,
    val pauseDay: Long = -1,
    val setupDone: Boolean = false,
    val setupStartedDay: Long = -1,
    val shortTest: Boolean = false,
)

/**
 * The owner's rule: tightening works at once, loosening (more minutes, pausing) starts tomorrow.
 *
 * During the first setup changes work at once, so the blocker can be tested. That ends for good
 * at "Finish", or by itself at midnight, so it can't be kept open as a loophole.
 */
object LimitPolicy {

    const val DEFAULT_MINUTES = 30
    const val MAX_MINUTES = 240
    const val STEP_MINUTES = 5
    private const val TEST_LIMIT_MS = 60_000L

    fun settle(state: LimitState, today: Long): LimitState {
        var next = state
        if (!next.setupDone && next.setupStartedDay in 0 until today) next = finishSetup(next)
        if (next.pendingMinutes >= 0 && today >= next.pendingDay) {
            next = next.copy(minutes = next.pendingMinutes, pendingMinutes = -1, pendingDay = -1)
        }
        if (next.pauseDay in 0 until today) next = next.copy(pauseDay = -1)
        return next
    }

    fun setMinutes(state: LimitState, minutes: Int, today: Long): LimitState {
        val wanted = minutes.coerceIn(0, MAX_MINUTES)
        return if (!state.setupDone || wanted <= state.minutes) {
            state.copy(minutes = wanted, pendingMinutes = -1, pendingDay = -1)
        } else {
            state.copy(pendingMinutes = wanted, pendingDay = today + 1)
        }
    }

    /** One day off, tomorrow. Asking during a paused day doesn't cut that day short. */
    fun pauseTomorrow(state: LimitState, today: Long): LimitState =
        if (isPaused(state, today)) state else state.copy(pauseDay = today + 1)

    /** Cancelling is tightening, so it works at once, even during the paused day. */
    fun cancelPause(state: LimitState): LimitState = state.copy(pauseDay = -1)

    fun setShortTest(state: LimitState, on: Boolean): LimitState =
        if (state.setupDone) state else state.copy(shortTest = on)

    fun finishSetup(state: LimitState): LimitState = state.copy(setupDone = true, shortTest = false)

    fun limitMs(state: LimitState): Long =
        if (!state.setupDone && state.shortTest) TEST_LIMIT_MS else state.minutes * 60_000L

    fun isPaused(state: LimitState, today: Long): Boolean = state.pauseDay >= 0 && state.pauseDay == today
}

/** What to do about the screen in front. */
class Decision(val counts: Boolean, val blocks: Boolean) {
    companion object {
        fun of(surface: Surface, remainingMs: Long, paused: Boolean): Decision {
            if (surface != Surface.SHORT_VIDEO) return Decision(counts = false, blocks = false)
            val blocks = remainingMs <= 0 && !paused
            return Decision(counts = !blocks, blocks = blocks)
        }
    }
}
