package com.gahmed.reellimit

import com.gahmed.reellimit.detect.InstagramRules
import com.gahmed.reellimit.detect.Label
import com.gahmed.reellimit.detect.Screen
import com.gahmed.reellimit.detect.ScreenReader
import com.gahmed.reellimit.detect.Surface
import com.gahmed.reellimit.detect.TikTokRules
import com.gahmed.reellimit.detect.UiNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val W = 1000
private const val H = 2000

/** Builds a screen; children are added in paint order. */
private class Build {
    val nodes = mutableListOf<UiNode>()
    private var parent = -1

    init {
        add(id = null)
    }

    fun add(
        id: String?,
        left: Int = 0,
        top: Int = 0,
        right: Int = W,
        bottom: Int = H,
        selected: Boolean = false,
        clickable: Boolean = false,
        label: Label? = null,
        key: Int? = null,
        visible: Boolean = true,
        cls: String = "FrameLayout",
        children: Build.() -> Unit = {},
    ) {
        val index = nodes.size
        nodes += UiNode(id, cls, left, top, right, bottom, visible, selected, clickable, false, label, key, parent)
        val before = parent
        parent = index
        children()
        parent = before
        if (index == 0) parent = 0
    }

    fun reelsPlayer(sent: Boolean = false) = add("clips_viewer_view_pager") {
        add("clips_video_container")
        add("clips_author_username", 40, 1600, 400, 1660, key = 7)
        add("clips_ufi_component", 880, 900, 990, 1500)
        if (sent) add("reply_bar_edittext", 20, 1850, 980, 1980)
    }

    fun chat() = add("thread_fragment") {
        add("direct_thread_header", 0, 80, W, 220)
        add("thread_message_list", 0, 220, W, 1830)
        add("row_thread_composer_edittext", 0, 1830, W, 1980)
    }

    fun instagramTabs(selected: String?) {
        listOf("feed_tab", "clips_tab", "direct_tab", "search_tab", "profile_tab").forEachIndexed { i, tab ->
            add(tab, i * 200, 1860, (i + 1) * 200, H, clickable = true) {
                // Instagram puts the selected flag on the icon inside the tab.
                add("tab_icon", i * 200 + 60, 1890, i * 200 + 140, 1970, selected = tab == selected)
            }
        }
    }

    fun tiktokTabs(selected: Label?) {
        val tabs = listOf(Label.HOME, Label.FRIENDS, null, Label.INBOX, Label.PROFILE)
        tabs.forEachIndexed { i, label ->
            add(null, i * 200, 1860, (i + 1) * 200, H, selected = label != null && label == selected, clickable = true) {
                add(null, i * 200 + 20, 1940, i * 200 + 180, 1990, label = label, cls = "TextView")
            }
        }
    }
}

private fun screen(activity: String? = null, block: Build.() -> Unit) =
    Screen(Build().apply(block).nodes, W, H, activity)

class InstagramRulesTest {

    private fun read(activity: String? = null, block: Build.() -> Unit) = InstagramRules.read(screen(activity, block))

    @Test fun `Reels tab is video and points to the Messages tab`() {
        val s = screen { reelsPlayer(); instagramTabs("clips_tab") }
        val r = InstagramRules.read(s)
        assertEquals(Surface.SHORT_VIDEO, r.surface)
        assertEquals("direct_tab", s.nodes[r.exit!!].id)
        assertEquals(1860, r.tabBarTop)
    }

    @Test fun `Reels after a cold start with no tab selected is video`() =
        assertEquals(Surface.SHORT_VIDEO, read { reelsPlayer(); instagramTabs(null) }.surface)

    @Test fun `Reel opened from feed, Explore or a profile is video`() {
        val r = read { reelsPlayer() }
        assertEquals(Surface.SHORT_VIDEO, r.surface)
        assertNull(r.exit)
    }

    @Test fun `a see-through layer over Reels doesn't hide them`() =
        assertEquals(Surface.SHORT_VIDEO, read { reelsPlayer(); add("empty_overlay") }.surface)

    @Test fun `feed, search and profile are open`() {
        for (tab in listOf("feed_tab", "search_tab", "profile_tab")) {
            assertEquals(tab, Surface.OTHER, read { add("recycler_view"); instagramTabs(tab) }.surface)
        }
    }

    @Test fun `old Reels player behind the feed is not video`() =
        assertEquals(Surface.OTHER, read { reelsPlayer(); instagramTabs("feed_tab") }.surface)

    @Test fun `inbox is messages`() {
        val r = read { add("direct_inbox_action_bar", 0, 80, W, 220); instagramTabs("direct_tab") }
        assertEquals(Surface.MESSAGES, r.surface)
        assertFalse(r.inChat)
    }

    @Test fun `old Reels player behind a chat is messages`() {
        val r = read { reelsPlayer(); chat() }
        assertEquals(Surface.MESSAGES, r.surface)
        assertTrue(r.inChat)
    }

    @Test fun `chat over a selected Reels tab is messages`() =
        assertEquals(Surface.MESSAGES, read { reelsPlayer(); instagramTabs("clips_tab"); chat() }.surface)

    @Test fun `a shared Reel inside the chat doesn't make it video`() {
        val r = read {
            reelsPlayer()
            add("thread_fragment") {
                add("thread_message_list", 0, 220, W, 1830) { add("clips_video_container", 100, 400, 700, 1300) }
                add("row_thread_composer_edittext", 0, 1830, W, 1980)
            }
        }
        assertEquals(Surface.MESSAGES, r.surface)
    }

    @Test fun `old Reels player behind a story is not video`() {
        val r = read {
            reelsPlayer()
            instagramTabs("clips_tab")
            add("reel_viewer_root") {
                add("reel_viewer_progress_bar", 0, 60, W, 80)
                add("reel_viewer_title", 0, 80, 500, 160)
                add("reel_viewer_timestamp", 500, 80, 700, 160)
            }
        }
        assertEquals(Surface.OTHER, r.surface)
    }

    @Test fun `Reel sent in a chat is a sent video`() {
        assertEquals(Surface.SENT_VIDEO, read { reelsPlayer(sent = true) }.surface)
        assertEquals(Surface.SENT_VIDEO, read { chat(); reelsPlayer(sent = true) }.surface)
        assertEquals(Surface.SENT_VIDEO, read("com.instagram.modal.TransparentModalActivity") { reelsPlayer() }.surface)
    }

    @Test fun `unknown screen is open`() = assertEquals(Surface.OTHER, read { add("something_new") }.surface)
}

class TikTokRulesTest {

    private fun read(activity: String? = null, block: Build.() -> Unit) = TikTokRules.read(screen(activity, block))

    @Test fun `For You is video and points to Inbox`() {
        val s = screen { add("player_view"); tiktokTabs(Label.HOME) }
        val r = TikTokRules.read(s)
        assertEquals(Surface.SHORT_VIDEO, r.surface)
        assertEquals(Label.INBOX, s.nodes[r.exit!!].label)
        assertEquals(1860, r.tabBarTop) // the button's top, not its label's
    }

    @Test fun `For You is video even if the player's name changes`() =
        assertEquals(Surface.SHORT_VIDEO, read { add("x7q"); tiktokTabs(Label.HOME) }.surface)

    @Test fun `Friends is video`() =
        assertEquals(Surface.SHORT_VIDEO, read { add("x7q"); tiktokTabs(Label.FRIENDS) }.surface)

    @Test fun `cold start with no tab selected is video`() =
        assertEquals(Surface.SHORT_VIDEO, read { add("player_view"); tiktokTabs(null) }.surface)

    @Test fun `inbox is messages even with the player loaded behind`() =
        assertEquals(Surface.MESSAGES, read { add("player_view"); tiktokTabs(Label.INBOX) }.surface)

    @Test fun `profile tab is open`() =
        assertEquals(Surface.OTHER, read { add("player_view"); tiktokTabs(Label.PROFILE) }.surface)

    @Test fun `chat is messages`() {
        val r = read { add("ui_slot_input_layout_redesign", 0, 1840, W, 1990) }
        assertEquals(Surface.MESSAGES, r.surface)
        assertTrue(r.inChat)
    }

    @Test fun `chat over a loaded player is messages`() {
        val r = read { add("player_view"); add("ui_slot_input_layout_redesign", 0, 1840, W, 1990) }
        assertEquals(Surface.MESSAGES, r.surface)
    }

    @Test fun `chat known only by its wording is messages`() =
        assertEquals(Surface.MESSAGES, read { add("q1z", 0, 1840, W, 1990, label = Label.COMPOSER) }.surface)

    @Test fun `video from a chat is a sent video, by name or by wording`() {
        assertEquals(Surface.SENT_VIDEO, read { add("player_view"); add("udm", 0, 1880, W, 1990, cls = "Button") }.surface)
        assertEquals(Surface.SENT_VIDEO, read { add("player_view"); add("zz", 0, 1880, W, 1990, label = Label.COMPOSER) }.surface)
    }

    @Test fun `profile and search videos are video`() {
        assertEquals(Surface.SHORT_VIDEO, read { add("player_view") }.surface)
        assertEquals(Surface.SHORT_VIDEO, read { add("q", 880, 900, 990, 1000, label = Label.VIDEO_CONTROL) }.surface)
    }

    @Test fun `a small inline player isn't video`() =
        assertEquals(Surface.OTHER, read { add("player_view", 100, 400, 600, 1000) }.surface)

    @Test fun `LIVE is video`() =
        assertEquals(Surface.SHORT_VIDEO, read("com.ss.android.ugc.aweme.live.LivePlayActivity") { add("a") }.surface)

    @Test fun `tab bar is found by position in an unknown language`() {
        fun tabs(selected: Int) = screen {
            for (i in 0 until 5) add(null, i * 200, 1860, (i + 1) * 200, H, selected = i == selected, clickable = true)
        }
        val home = tabs(0)
        val r = TikTokRules.read(home)
        assertEquals(Surface.SHORT_VIDEO, r.surface)
        assertEquals(600, home.nodes[r.exit!!].left)
        assertEquals(Surface.MESSAGES, TikTokRules.read(tabs(3)).surface)
    }

    @Test fun `wording becomes labels only where it should`() {
        fun label(text: String?, desc: String? = null, y: Int = 1950) = TikTokRules.labelFor(text, desc, null, y, H)
        assertEquals(Label.HOME, label("Home"))
        assertEquals(Label.INBOX, label(null, "Inbox, 3 new notifications"))
        assertEquals(Label.INBOX, label("صندوق الوارد"))
        assertEquals(Label.COMPOSER, label("Message Carol..."))
        assertEquals(Label.VIDEO_CONTROL, label(null, "Like video. 12K likes", y = 900))
        assertNull(label("Home", y = 600)) // a caption higher up
        assertNull(label("Message us")) // an advert's button
        assertNull(label("are you home yet?"))
    }
}

class PrivacyTest {

    @Test fun `view names that could hold content are dropped`() {
        assertEquals("clips_tab", ScreenReader.entryName("com.instagram.android:id/clips_tab"))
        assertNull(ScreenReader.entryName("com.instagram.android:id/chat with Sam"))
        assertNull(ScreenReader.entryName("dinner at 8?"))
        assertNull(ScreenReader.entryName(null))
    }

    @Test fun `Screen check holds no wording and no author hash`() {
        val secret = "Meet me at 8"
        val s = screen { add("clips_author_username", 40, 1600, 400, 1660, key = secret.hashCode()) }
        val text = ScreenDump.format("Instagram", "454.0.0", s, InstagramRules.read(s), Surface.OTHER)
        assertFalse(text.contains(secret))
        assertFalse(text.contains(secret.hashCode().toString()))
        assertTrue(text.contains("clips_author_username"))
    }
}
