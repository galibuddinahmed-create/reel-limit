package com.fake.social

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Draws one screen of a pretend Instagram or TikTok, chosen by the "screen" extra. */
class FakeActivity : Activity() {

    private var current = ""
    private lateinit var root: FrameLayout
    private val instagram get() = packageName == "com.instagram.android"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this)
        setContentView(root)
        show(
            savedInstanceState?.getString("screen")
                ?: intent.getStringExtra("screen")
                ?: if (instagram) "feed" else "home"
        )
    }

    // Android redraws apps after a restart (navigation bar, theme): stay on the same screen.
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("screen", current)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("screen")?.let { show(it) }
    }

    @Deprecated("Simple Back for a test app")
    override fun onBackPressed() {
        Log.i(TAG, "back from=$current")
        when (current) {
            "stuck" -> Unit
            "sent", "sent_next" -> show("chat")
            "chat" -> show("inbox")
            "viewer" -> show(if (instagram) "feed" else "profile")
            else -> finish()
        }
    }

    private fun show(screen: String) {
        current = screen
        root.removeAllViews()
        if (instagram) drawInstagram(screen) else drawTikTok(screen)
        Log.i(TAG, "screen=$screen app=$packageName")
    }

    private fun drawInstagram(screen: String) {
        when (screen) {
            "reels", "stuck" -> {
                reel("author_one")
                instagramTabs(R.id.clips_tab)
            }
            "cold_reels" -> {
                reel("author_one")
                instagramTabs(0)
            }
            "feed" -> {
                full(root, R.id.feed_list, Color.DKGRAY)
                instagramTabs(R.id.feed_tab)
            }
            "feed_stale" -> {
                reel("author_one")
                instagramTabs(R.id.feed_tab)
            }
            "viewer" -> reel("author_one")
            "inbox" -> {
                label(root, R.id.direct_inbox_action_bar, "Messages", Gravity.TOP, 56)
                instagramTabs(R.id.direct_tab)
            }
            "chat" -> {
                reel("author_one") // left loaded behind, as the real app does
                val thread = full(root, R.id.thread_fragment, Color.BLACK)
                label(thread, R.id.direct_thread_header, "PRIVATE_NAME", Gravity.TOP, 56)
                label(thread, R.id.thread_message_list, "PRIVATE_MESSAGE see you at eight", Gravity.CENTER, 80)
                label(thread, R.id.row_thread_composer_edittext, "Message…", Gravity.BOTTOM, 56)
            }
            "sent", "sent_next" -> {
                val pager = reel(if (screen == "sent") "author_one" else "author_two")
                label(pager, R.id.reply_bar_edittext, "Reply…", Gravity.BOTTOM, 56)
            }
        }
    }

    private fun drawTikTok(screen: String) {
        when (screen) {
            "home", "stuck" -> {
                video("author_one")
                tiktokTabs("Home")
            }
            "inbox" -> {
                video("author_one") // left loaded behind
                full(root, View.NO_ID, Color.BLACK)
                tiktokTabs("Inbox")
            }
            "profile" -> {
                full(root, View.NO_ID, Color.DKGRAY)
                tiktokTabs("Profile")
            }
            "viewer" -> video("author_one")
            "chat" -> {
                val chat = full(root, View.NO_ID, Color.BLACK)
                label(chat, View.NO_ID, "PRIVATE_MESSAGE see you at eight", Gravity.CENTER, 80)
                label(chat, R.id.ui_slot_input_layout_redesign, "Message...", Gravity.BOTTOM, 56)
            }
            "sent", "sent_next" -> {
                val player = video(if (screen == "sent") "author_one" else "author_two")
                val composer = Button(this).apply {
                    id = R.id.udm
                    text = "Message Friend..."
                    isAllCaps = false
                }
                player.addView(composer, FrameLayout.LayoutParams(MATCH, px(56), Gravity.BOTTOM))
            }
        }
    }

    private fun reel(author: String): FrameLayout {
        val pager = full(root, R.id.clips_viewer_view_pager, Color.rgb(90, 30, 90))
        full(pager, R.id.clips_video_container, Color.TRANSPARENT)
        label(pager, R.id.clips_ufi_component, "Like", Gravity.END or Gravity.CENTER_VERTICAL, 48, width = 64)
        label(pager, R.id.clips_author_username, "PRIVATE_$author", Gravity.BOTTOM, 32, bottom = 80)
        return pager
    }

    private fun video(author: String): FrameLayout {
        val player = full(root, R.id.player_view, Color.rgb(20, 80, 90))
        label(player, R.id.title, "PRIVATE_$author", Gravity.BOTTOM, 32, bottom = 80)
        return player
    }

    private fun instagramTabs(selected: Int) {
        val bar = bar()
        val tabs = listOf(R.id.feed_tab, R.id.clips_tab, R.id.direct_tab, R.id.search_tab, R.id.profile_tab)
        val goTo = listOf("feed", "reels", "inbox", "feed", "feed")
        tabs.forEachIndexed { i, tab ->
            val cell = cell(bar, tab, goTo[i])
            val icon = TextView(this).apply {
                id = R.id.tab_icon
                text = "●"
            }
            cell.addView(icon, FrameLayout.LayoutParams(px(24), px(24), Gravity.CENTER))
            icon.isSelected = tab == selected
        }
    }

    private fun tiktokTabs(selected: String) {
        val bar = bar()
        val names = listOf("Home", "Friends", "", "Inbox", "Profile")
        val goTo = listOf("home", "home", "home", "inbox", "profile")
        names.forEachIndexed { i, name ->
            val cell = cell(bar, View.NO_ID, goTo[i])
            label(cell, View.NO_ID, name, Gravity.BOTTOM, 24)
            cell.isSelected = name == selected
        }
    }

    private fun bar(): LinearLayout = LinearLayout(this).also {
        it.setBackgroundColor(Color.BLACK)
        root.addView(it, FrameLayout.LayoutParams(MATCH, px(56), Gravity.BOTTOM))
    }

    private fun cell(bar: LinearLayout, id: Int, goTo: String): FrameLayout = FrameLayout(this).also { cell ->
        cell.id = id
        cell.isClickable = true
        cell.setOnClickListener {
            Log.i(TAG, "pressed=$goTo")
            if (current != "stuck") show(goTo)
        }
        bar.addView(cell, LinearLayout.LayoutParams(0, MATCH, 1f))
    }

    private fun full(parent: FrameLayout, id: Int, color: Int): FrameLayout = FrameLayout(this).also {
        it.id = id
        it.setBackgroundColor(color)
        parent.addView(it, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun label(
        parent: FrameLayout,
        id: Int,
        text: String,
        gravity: Int,
        height: Int,
        width: Int = 0,
        bottom: Int = 0,
    ) {
        val view = TextView(this).apply {
            this.id = id
            this.text = text
            setTextColor(Color.WHITE)
        }
        val params = FrameLayout.LayoutParams(if (width == 0) MATCH else px(width), px(height), gravity)
        params.bottomMargin = px(bottom)
        parent.addView(view, params)
    }

    private fun px(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val TAG = "FakeSocial"
        const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
    }
}
