package com.gahmed.reellimit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        assertEquals("Active", r.badge)
        assertEquals("18 min left today", r.title)
        assertEquals("18 min left", r.notificationTitle)
        assertNull(r.notificationText)
    }

    @Test fun `test mode shows concise badge and notification`() {
        val r = Health.evaluate(fine.copy(setupDone = false, remainingMs = 60_000L))
        assertEquals("Test mode", r.badge)
        assertEquals("Test mode · 1 min left", r.notificationTitle)
        assertNull(r.notificationText)
    }

    @Test fun `used up`() {
        val r = Health.evaluate(fine.copy(remainingMs = 0))
        assertEquals("Limit reached", r.badge)
        assertEquals("Video time used up", r.title)
        assertEquals("Limit reached", r.notificationTitle)
        assertNull(r.notificationText)
    }

    @Test fun `paused`() {
        val r = Health.evaluate(fine.copy(paused = true))
        assertEquals("Paused today", r.badge)
        assertEquals("Paused for today", r.title)
        assertEquals("Paused today", r.notificationTitle)
        assertNull(r.notificationText)
    }

    @Test fun `switched off or stopped is shown as bad`() {
        val off = Health.evaluate(fine.copy(granted = false))
        assertEquals(Health.Level.BAD, off.level)
        assertEquals("Blocker off", off.badge)
        assertEquals("Blocker is off", off.notificationTitle)
        assertNotNull(off.notificationText)

        val stopped = Health.evaluate(fine.copy(connected = false))
        assertEquals(Health.Level.BAD, stopped.level)
        assertEquals("Blocker stopped", stopped.badge)
        assertEquals("Blocker stopped", stopped.notificationTitle)
        assertNotNull(stopped.notificationText)
    }

    @Test fun `possibly broken detection is a warning`() {
        val r = Health.evaluate(fine.copy(brokenApps = listOf("TikTok")))
        assertEquals(Health.Level.WARN, r.level)
        assertTrue(r.text.contains("TikTok"))
        assertEquals("Check detection (TikTok)", r.notificationTitle)
        assertNotNull(r.notificationText)
    }

    @Test fun `countdown rounds up`() {
        assertEquals("0:00", Times.countdown(0))
        assertEquals("0:01", Times.countdown(1))
        assertEquals("30:00", Times.countdown(30 * 60_000L))
        assertEquals("1:00:00", Times.countdown(60 * 60_000L))
    }
}
