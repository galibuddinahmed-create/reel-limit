package com.gahmed.reellimit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthTest {

    private val fine = Health.Facts(
        granted = true, connected = true, setupDone = true, notifications = true, batteryUnrestricted = true,
        remainingMs = 17 * 60_000L + 1, limitMs = 30 * 60_000L, paused = false, brokenApps = emptyList(),
    )

    @Test fun `all fine shows minutes left, rounded up`() {
        val r = Health.evaluate(fine)
        assertEquals(Health.Level.OK, r.level)
        assertEquals("⏳ 18 min left today", r.title)
    }

    @Test fun `used up`() = assertEquals("⛔ Video time used up", Health.evaluate(fine.copy(remainingMs = 0)).title)

    @Test fun `paused`() = assertEquals("⏸ Paused for today", Health.evaluate(fine.copy(paused = true)).title)

    @Test fun `switched off or stopped is shown as bad`() {
        assertEquals(Health.Level.BAD, Health.evaluate(fine.copy(granted = false)).level)
        assertEquals(Health.Level.BAD, Health.evaluate(fine.copy(connected = false)).level)
    }

    @Test fun `possibly broken detection is a warning`() {
        val r = Health.evaluate(fine.copy(brokenApps = listOf("TikTok")))
        assertEquals(Health.Level.WARN, r.level)
        assertTrue(r.text.contains("TikTok"))
    }

    @Test fun `countdown rounds up`() {
        assertEquals("0:00", Times.countdown(0))
        assertEquals("0:01", Times.countdown(1))
        assertEquals("30:00", Times.countdown(30 * 60_000L))
        assertEquals("1:00:00", Times.countdown(60 * 60_000L))
    }
}
