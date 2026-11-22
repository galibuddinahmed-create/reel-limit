package com.gahmed.reellimit

import com.gahmed.reellimit.detect.Reading
import com.gahmed.reellimit.detect.Surface

/**
 * "Play that one only": a video opened from a chat is free. Swiping on to another ends that, until
 * the user is back in the chat and opens one again.
 */
class SentVideoTracker {

    private var lastInChat: Long? = null
    private var watching = false
    private var exempt = false
    private var startedAt = 0L
    private var firstKey: Int? = null
    private var differentKeySeen = 0
    private var firstPage: Int? = null

    fun update(reading: Reading, now: Long): Surface {
        when (reading.surface) {
            Surface.MESSAGES -> {
                endVideo()
                lastInChat = if (reading.inChat) now else null
                return Surface.MESSAGES
            }
            Surface.OTHER -> {
                // Comments, a share sheet or loading can sit over the video without ending it.
                if (reading.tabBar) reset()
                return Surface.OTHER
            }
            else -> Unit
        }

        if (reading.surface == Surface.SHORT_VIDEO && reading.tabBar) {
            reset() // one of the main tabs can't be a video someone sent
            return Surface.SHORT_VIDEO
        }

        if (!watching) {
            watching = true
            startedAt = now
            exempt = reading.surface == Surface.SENT_VIDEO ||
                lastInChat?.let { now - it <= FROM_CHAT_MS } == true
        }
        if (exempt) followKey(reading.videoKey, now)
        return if (exempt) Surface.SENT_VIDEO else Surface.SHORT_VIDEO
    }

    private fun followKey(key: Int?, now: Long) {
        if (key == null) return
        val first = firstKey
        when {
            first == null || (key != first && now - startedAt < SETTLE_MS) -> firstKey = key
            key == first -> differentKeySeen = 0
            // Seen twice in a row, so it isn't a half-finished swipe that springs back.
            else -> if (++differentKeySeen >= 2) exempt = false
        }
    }

    /** The video pager reported which page it's on. */
    fun onPage(page: Int, now: Long) {
        if (!exempt || page < 0) return
        val first = firstPage
        when {
            now - startedAt < SETTLE_MS -> firstPage = page
            first == null -> if (page == 0) firstPage = 0 else exempt = false
            page != first -> exempt = false
        }
    }

    private fun endVideo() {
        watching = false
        exempt = false
        firstKey = null
        firstPage = null
        differentKeySeen = 0
    }

    fun reset() {
        endVideo()
        lastInChat = null
    }

    private companion object {
        const val FROM_CHAT_MS = 2_500L
        const val SETTLE_MS = 800L
    }
}
