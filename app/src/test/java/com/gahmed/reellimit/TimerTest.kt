package com.gahmed.reellimit

import com.gahmed.reellimit.detect.Reading
import com.gahmed.reellimit.detect.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

private const val MIN = 60_000L
private val HOME_ZONE: ZoneId = ZoneId.of("Asia/Dubai")

private fun at(text: String, zone: ZoneId = HOME_ZONE): Long =
    LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

class BudgetTest {

    private val evening = Budget.start(at("2026-11-22T22:00"), HOME_ZONE)

    @Test fun `both apps share one timer`() {
        var s = Budget.add(evening, Target.INSTAGRAM, 12 * MIN)
        s = Budget.add(s, Target.TIKTOK, 8 * MIN)
        assertEquals(10 * MIN, Budget.remaining(s, 30 * MIN))
        assertEquals(12 * MIN, s.today.instagramMs)
        assertEquals(8 * MIN, s.today.tiktokMs)
        assertEquals(0L, Budget.remaining(s, 5 * MIN))
    }

    @Test fun `resets at midnight and not before`() {
        val used = Budget.add(evening, Target.TIKTOK, 30 * MIN)
        assertEquals(used, Budget.roll(used, at("2026-11-22T23:59:59"), HOME_ZONE))
        val next = Budget.roll(used, at("2026-11-23T00:00"), HOME_ZONE)
        assertEquals(0L, next.today.totalMs)
        assertEquals(listOf(used.today), next.history)
    }

    @Test fun `turning the clock back gives nothing`() {
        val used = Budget.add(evening, Target.TIKTOK, 30 * MIN)
        assertEquals(used, Budget.roll(used, at("2026-11-21T09:00"), HOME_ZONE))
    }

    @Test fun `hopping time zones gives nothing`() {
        val used = Budget.add(evening, Target.TIKTOK, 30 * MIN)
        val east = ZoneId.of("Pacific/Kiritimati") // already tomorrow there
        assertEquals(used, Budget.roll(used, at("2026-11-22T22:05"), east))
        val west = ZoneId.of("America/New_York") // still the same date after midnight at home
        assertEquals(used, Budget.roll(used, at("2026-11-23T00:30"), west))
    }

    @Test fun `history survives saving`() {
        val days = listOf(DayUse(20_000, 5, 6), DayUse(20_001, 0, 9))
        assertEquals(days, Budget.decodeHistory(Budget.encodeHistory(days)))
        assertEquals(emptyList<DayUse>(), Budget.decodeHistory(""))
    }

    @Test fun `last week has seven days with gaps as zero`() {
        val s = evening.copy(history = listOf(DayUse(evening.today.day - 2, 4, 4)))
        val week = Budget.lastWeek(s)
        assertEquals(7, week.size)
        assertEquals(8L, week[4].totalMs)
        assertEquals(0L, week[5].totalMs)
        assertEquals(evening.today, week[6])
    }
}

class TrustedClockTest {

    private val anchor = ClockAnchor(wall = 1_000_000_000, elapsed = 50_000, boot = 4)

    @Test fun `clock set ahead by hand is ignored`() {
        val r = TrustedClock.read(anchor, anchor.wall + 1440 * MIN, 50_000 + MIN, 4, automatic = false)
        assertEquals(anchor.wall + MIN, r.now)
    }

    @Test fun `small nudges don't add up`() {
        var a = anchor
        var now = 0L
        for (step in 1..10) {
            val r = TrustedClock.read(a, anchor.wall + step * MIN, 50_000, 4, automatic = false)
            a = r.anchor
            now = r.now
        }
        assertEquals(anchor.wall, now)
    }

    @Test fun `automatic time is trusted`() {
        val wall = anchor.wall + 500 * MIN
        assertEquals(wall, TrustedClock.read(anchor, wall, 60_000, 4, automatic = true).now)
    }

    @Test fun `a reboot starts again from the phone's clock`() {
        val wall = anchor.wall + 90 * MIN
        val r = TrustedClock.read(anchor, wall, 9_000, 5, automatic = false)
        assertEquals(wall, r.now)
        assertEquals(5, r.anchor.boot)
    }
}

class LimitPolicyTest {

    private val today = 20_779L
    private val set = LimitState(minutes = 30, setupDone = true, setupStartedDay = today - 5)

    @Test fun `lowering works at once`() {
        assertEquals(15, LimitPolicy.setMinutes(set, 15, today).minutes)
    }

    @Test fun `raising waits for tomorrow`() {
        val s = LimitPolicy.setMinutes(set, 45, today)
        assertEquals(30, LimitPolicy.settle(s, today).minutes)
        assertEquals(45, LimitPolicy.settle(s, today + 1).minutes)
    }

    @Test fun `lowering cancels a waiting raise`() {
        val s = LimitPolicy.setMinutes(LimitPolicy.setMinutes(set, 45, today), 20, today)
        assertEquals(20, LimitPolicy.settle(s, today + 1).minutes)
    }

    @Test fun `pausing is tomorrow only`() {
        val s = LimitPolicy.pauseTomorrow(set, today)
        assertFalse(LimitPolicy.isPaused(s, today))
        assertTrue(LimitPolicy.isPaused(LimitPolicy.settle(s, today + 1), today + 1))
        assertFalse(LimitPolicy.isPaused(LimitPolicy.settle(s, today + 2), today + 2))
        assertFalse(LimitPolicy.isPaused(LimitPolicy.cancelPause(s), today + 1))
    }

    @Test fun `setup allows instant changes and a short test`() {
        val setup = LimitState(setupStartedDay = today)
        assertEquals(90, LimitPolicy.setMinutes(setup, 90, today).minutes)
        assertEquals(MIN, LimitPolicy.limitMs(LimitPolicy.setShortTest(setup, true)))
    }

    @Test fun `setup closes for good`() {
        val done = LimitPolicy.finishSetup(LimitState(shortTest = true))
        assertEquals(30 * MIN, LimitPolicy.limitMs(done))
        assertFalse(LimitPolicy.setShortTest(done, true).shortTest)
        assertTrue(LimitPolicy.settle(LimitState(setupStartedDay = today), today + 1).setupDone)
    }
}

class DecisionTest {

    @Test fun `every row of the promised table`() {
        for (surface in Surface.entries) {
            for (remaining in listOf(0L, MIN)) {
                val d = Decision.of(surface, remaining, paused = false)
                val video = surface == Surface.SHORT_VIDEO
                assertEquals("$surface blocks", video && remaining == 0L, d.blocks)
                assertEquals("$surface counts", video && remaining > 0L, d.counts)
            }
        }
    }

    @Test fun `paused never blocks`() {
        assertFalse(Decision.of(Surface.SHORT_VIDEO, 0, paused = true).blocks)
        assertTrue(Decision.of(Surface.SHORT_VIDEO, 0, paused = true).counts)
    }
}

class SentVideoTrackerTest {

    private val tracker = SentVideoTracker()
    private val chat = Reading(Surface.MESSAGES, inChat = true)
    private fun sent(key: Int?) = Reading(Surface.SENT_VIDEO, videoKey = key)

    @Test fun `first plays, swiping on doesn't`() {
        tracker.update(chat, 0)
        assertEquals(Surface.SENT_VIDEO, tracker.update(sent(1), 500))
        assertEquals(Surface.SENT_VIDEO, tracker.update(sent(1), 3_000))
        tracker.update(sent(2), 3_500)
        assertEquals(Surface.SHORT_VIDEO, tracker.update(sent(2), 4_000))
        // Swiping back doesn't earn it back.
        assertEquals(Surface.SHORT_VIDEO, tracker.update(sent(1), 5_000))
    }

    @Test fun `a swipe that springs back is fine`() {
        tracker.update(sent(1), 0)
        tracker.update(sent(2), 2_000)
        tracker.update(sent(1), 2_500)
        assertEquals(Surface.SENT_VIDEO, tracker.update(sent(2), 3_000))
    }

    @Test fun `page change ends it`() {
        tracker.update(sent(null), 0)
        tracker.onPage(0, 200)
        tracker.onPage(1, 4_000)
        assertEquals(Surface.SHORT_VIDEO, tracker.update(sent(null), 4_100))
    }

    @Test fun `back to the chat allows the next sent one`() {
        tracker.update(sent(1), 0)
        tracker.onPage(2, 2_000)
        tracker.update(chat, 3_000)
        assertEquals(Surface.SENT_VIDEO, tracker.update(sent(9), 4_000))
    }

    @Test fun `unmarked video straight from a chat is sent`() {
        tracker.update(chat, 1_000)
        assertEquals(Surface.SENT_VIDEO, tracker.update(Reading(Surface.SHORT_VIDEO), 1_800))
    }

    @Test fun `a video from the inbox list or a main tab is not`() {
        tracker.update(Reading(Surface.MESSAGES, inChat = false), 1_000)
        assertEquals(Surface.SHORT_VIDEO, tracker.update(Reading(Surface.SHORT_VIDEO), 1_500))
        tracker.update(chat, 2_000)
        assertEquals(Surface.SHORT_VIDEO, tracker.update(Reading(Surface.SHORT_VIDEO, tabBar = true), 2_500))
    }

    @Test fun `comments over a sent video keep it free`() {
        tracker.update(sent(1), 0)
        tracker.update(Reading(Surface.OTHER), 1_000)
        assertEquals(Surface.SENT_VIDEO, tracker.update(sent(1), 9_000))
    }
}
