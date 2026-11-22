package com.gahmed.reellimit

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Time watched on one day. [day] counts days since 1970. */
data class DayUse(val day: Long, val instagramMs: Long = 0, val tiktokMs: Long = 0) {
    val totalMs get() = instagramMs + tiktokMs

    fun plus(target: Target, ms: Long): DayUse = when (target) {
        Target.INSTAGRAM -> copy(instagramMs = instagramMs + ms)
        Target.TIKTOK -> copy(tiktokMs = tiktokMs + ms)
    }
}

/** @param nextResetAt the midnight that ends [today], fixed when the day began */
data class BudgetState(val today: DayUse, val nextResetAt: Long, val history: List<DayUse> = emptyList())

/** The shared daily timer. Plain Kotlin, so it can be unit-tested. */
object Budget {

    private const val KEEP_DAYS = 30

    fun start(now: Long, zone: ZoneId): BudgetState {
        val date = dateOf(now, zone)
        return BudgetState(DayUse(date.toEpochDay()), midnightAfter(date, zone))
    }

    /**
     * Starts a new day only when the date has moved forward and the midnight fixed when the day
     * began has passed. Turning the clock back, or hopping time zones, gives no fresh time.
     */
    fun roll(state: BudgetState, now: Long, zone: ZoneId): BudgetState {
        val date = dateOf(now, zone)
        if (date.toEpochDay() <= state.today.day || now < state.nextResetAt) return state
        return BudgetState(
            today = DayUse(date.toEpochDay()),
            nextResetAt = midnightAfter(date, zone),
            history = (state.history + state.today).takeLast(KEEP_DAYS),
        )
    }

    fun add(state: BudgetState, target: Target, ms: Long): BudgetState =
        if (ms <= 0) state else state.copy(today = state.today.plus(target, ms))

    fun remaining(state: BudgetState, limitMs: Long): Long = (limitMs - state.today.totalMs).coerceAtLeast(0)

    /** The last seven days, oldest first, ending today. Days with nothing watched are zero. */
    fun lastWeek(state: BudgetState): List<DayUse> {
        val known = (state.history + state.today).associateBy { it.day }
        return (6 downTo 0).map { back ->
            val day = state.today.day - back
            known[day] ?: DayUse(day)
        }
    }

    fun encodeHistory(days: List<DayUse>): String =
        days.joinToString(";") { "${it.day},${it.instagramMs},${it.tiktokMs}" }

    fun decodeHistory(saved: String): List<DayUse> = saved.split(';').mapNotNull { entry ->
        val parts = entry.split(',').mapNotNull { it.toLongOrNull() }
        if (parts.size == 3) DayUse(parts[0], parts[1], parts[2]) else null
    }

    private fun dateOf(now: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    private fun midnightAfter(date: LocalDate, zone: ZoneId): Long =
        date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
}

/** The wall clock and the since-boot clock, read together. */
data class ClockAnchor(val wall: Long, val elapsed: Long, val boot: Int)

/** With automatic time switched off, changing the clock by hand doesn't move the timer's clock. */
object TrustedClock {

    class Result(val now: Long, val anchor: ClockAnchor)

    private const val TOLERANCE_MS = 2 * 60_000L

    fun read(anchor: ClockAnchor?, wall: Long, elapsed: Long, boot: Int, automatic: Boolean): Result {
        if (anchor == null || automatic || anchor.boot != boot || elapsed < anchor.elapsed) {
            return Result(wall, ClockAnchor(wall, elapsed, boot))
        }
        // The anchor stays put, so lots of small nudges can't add up to a big one.
        val expected = anchor.wall + (elapsed - anchor.elapsed)
        val honest = wall - expected in -TOLERANCE_MS..TOLERANCE_MS
        return Result(if (honest) wall else expected, anchor)
    }
}
