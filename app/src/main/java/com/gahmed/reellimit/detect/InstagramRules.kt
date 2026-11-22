package com.gahmed.reellimit.detect

/**
 * Every Instagram marker the app relies on. If an Instagram update breaks detection, this is the
 * file to change (get the new names from a Screen check file). Marker names last checked against
 * public notes for Instagram 451–454 (November 2026).
 */
object InstagramRules {

    private const val REELS_TAB = "clips_tab"
    private const val MESSAGES_TAB = "direct_tab"
    private val TABS = setOf("feed_tab", REELS_TAB, MESSAGES_TAB, "search_tab", "profile_tab")

    val PAGERS = setOf("clips_viewer_view_pager", "clips_view_pager")

    /** Only there when the Reel was opened from a chat. */
    private val SENT = setOf("clips_sent_by", "reply_bar_edittext", "reply_bar_container_scroll_view")

    /** A Reel sent in a chat opens in this activity. */
    private const val SENT_REEL_ACTIVITY = "TransparentModalActivity"

    private val CHAT = setOf(
        "row_thread_composer_edittext",
        "row_thread_composer_container",
        "direct_thread_header",
        "direct_thread_toolbar",
        "thread_message_list",
    )
    private val INBOX = setOf("direct_inbox_action_bar", "direct_inbox_recycler_view")
    private val MESSAGES = CHAT + INBOX

    private const val AUTHOR = "clips_author_username"

    /** The view whose text tells one Reel from the next. Only its hash is kept. */
    fun isAuthor(id: String?): Boolean = id == AUTHOR

    private fun reelsFamily(id: String): Boolean = (id.startsWith("clips_") && id != REELS_TAB) || id in SENT

    fun read(s: Screen): Reading {
        val shown = s.nodes.indices.filter { s.nodes[it].id != null && s.onScreen(it) }

        fun lastInFront(ids: Set<String>, family: (String) -> Boolean): Int? =
            shown.lastOrNull { s.nodes[it].id in ids && !s.covered(it, family) }

        val tabs = shown.filter {
            val n = s.nodes[it]
            n.id in TABS && n.centerY > s.height * 0.75 && !s.covered(it) { id -> id in TABS }
        }
        val tabBar = tabs.isNotEmpty()
        val selectedTab = tabs.firstOrNull { s.selectedWithin(it) }?.let { s.nodes[it].id }
        val exit = tabs.firstOrNull { s.nodes[it].id == MESSAGES_TAB }
        val tabBarTop = tabs.minOfOrNull { s.nodes[it].top }
        val authors = shown.filter { isAuthor(s.nodes[it].id) }.mapNotNull { s.nodes[it].key }.toSet()

        fun reading(surface: Surface, inChat: Boolean = false): Reading =
            Reading(surface, inChat, tabBar, authors.singleOrNull(), exit, tabBarTop)

        // While the tab bar shows, the selected tab is the surest sign.
        if (selectedTab == REELS_TAB) return reading(Surface.SHORT_VIDEO)
        if (selectedTab == MESSAGES_TAB) return reading(Surface.MESSAGES)

        if (lastInFront(MESSAGES) { it in MESSAGES } != null) {
            return reading(Surface.MESSAGES, inChat = !tabBar && shown.any { s.nodes[it].id in CHAT })
        }

        // Another tab is selected, so any Reels player is left over from earlier.
        if (selectedTab != null) return reading(Surface.OTHER)

        if (lastInFront(PAGERS, ::reelsFamily) != null) {
            val sent = shown.any { s.nodes[it].id in SENT } ||
                (!tabBar && s.activity?.endsWith(SENT_REEL_ACTIVITY) == true)
            return reading(if (sent) Surface.SENT_VIDEO else Surface.SHORT_VIDEO)
        }
        return reading(Surface.OTHER)
    }
}
