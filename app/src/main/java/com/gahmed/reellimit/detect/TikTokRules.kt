package com.gahmed.reellimit.detect

/**
 * Every TikTok marker the app relies on. TikTok scrambles many view names and changes them between
 * versions, so each is paired with a wording or position fallback. Marker names last checked
 * against public notes for TikTok 47.6.3 (November 2026).
 */
object TikTokRules {

    private val PLAYERS = setOf("player_view", "view_pager_layout_wrapper")
    private val CHAT_INPUTS = setOf("ui_slot_input_layout_redesign")
    private const val SENT_COMPOSER = "udm"
    private const val AUTHOR = "title"
    private val LIVE_ACTIVITY = Regex("Live(Play|Room|Detail|Watch)\\w*Activity$")

    private const val BOTTOM_AREA = 0.75
    private const val TAB_AREA = 0.85
    private const val MAX_LABEL = 70

    private val WORDS = mapOf(
        "home" to Label.HOME,
        "الرئيسية" to Label.HOME,
        "friends" to Label.FRIENDS,
        "الأصدقاء" to Label.FRIENDS,
        "inbox" to Label.INBOX,
        "صندوق الوارد" to Label.INBOX,
        "علبة الوارد" to Label.INBOX,
        "profile" to Label.PROFILE,
        "الملف الشخصي" to Label.PROFILE,
        "shop" to Label.OTHER_TAB,
        "discover" to Label.OTHER_TAB,
    )
    private val TAB_LABELS = WORDS.values.toSet()

    fun isAuthor(id: String?): Boolean = id == AUTHOR

    /** Turns a view's wording into a [Label]. Runs while the screen is read; the wording is never stored. */
    fun labelFor(
        text: CharSequence?,
        description: CharSequence?,
        hint: CharSequence?,
        centerY: Int,
        height: Int,
    ): Label? {
        if (description != null && description.startsWith("Like video", ignoreCase = true)) return Label.VIDEO_CONTROL
        if (centerY < height * BOTTOM_AREA) return null
        for (value in arrayOf(description, text, hint)) {
            // Anything longer is a caption or a message: not looked at.
            if (value == null || value.length > MAX_LABEL) continue
            val word = value.toString().trim().lowercase()
            val tab = WORDS[word.substringBefore(',').trim()]
            if (tab != null && centerY >= height * TAB_AREA) return tab
            val trailsOff = word.endsWith("...") || word.endsWith("…")
            if (trailsOff && (word.startsWith("message") || word.startsWith("send a message"))) return Label.COMPOSER
        }
        return null
    }

    private class Tab(val index: Int, val label: Label)

    fun read(s: Screen): Reading {
        val shown = s.nodes.indices.filter { s.onScreen(it) }

        var tabs = labelledTabs(s, shown)
        if (tabs.map { it.label }.toSet().size < 2) tabs = tabsByPosition(s, shown)
        val tabBar = tabs.isNotEmpty()
        val selected = tabs.firstOrNull { isSelected(s, it.index) }?.label
        val exit = tabs.firstOrNull { it.label == Label.INBOX }?.index
        val tabBarTop = tabs.minOfOrNull { buttonTop(s, it.index) }

        val player = shown.lastOrNull {
            val n = s.nodes[it]
            n.id in PLAYERS && n.width >= s.width * 0.85 && n.height >= s.height * 0.55
        }
        val hasVideo = player != null || shown.any { s.nodes[it].label == Label.VIDEO_CONTROL }
        val sentComposer = shown.any {
            val n = s.nodes[it]
            n.centerY > s.height * BOTTOM_AREA &&
                (n.label == Label.COMPOSER || (n.id == SENT_COMPOSER && n.cls == "Button"))
        }
        val chatInput = shown.lastOrNull { s.nodes[it].id in CHAT_INPUTS }
        // A chat drawn after a player is on top of it. Without a player, the composer alone means a chat.
        val inChat = (chatInput != null && (player == null || chatInput > player)) ||
            (!hasVideo && shown.any { s.nodes[it].label == Label.COMPOSER })
        val authors = shown.filter { isAuthor(s.nodes[it].id) && s.nodes[it].centerY > s.height * 0.45 }
            .mapNotNull { s.nodes[it].key }.toSet()

        fun reading(surface: Surface, chat: Boolean = false): Reading =
            Reading(surface, chat, tabBar, authors.singleOrNull(), exit, tabBarTop)

        when (selected) {
            Label.INBOX -> return reading(Surface.MESSAGES)
            Label.HOME, Label.FRIENDS -> return reading(Surface.SHORT_VIDEO)
            // The For You player stays loaded behind these.
            Label.PROFILE, Label.OTHER_TAB -> return reading(Surface.OTHER)
            else -> Unit
        }

        if (inChat) return reading(Surface.MESSAGES, chat = !tabBar)
        if (s.activity?.let { LIVE_ACTIVITY.containsMatchIn(it) } == true) return reading(Surface.SHORT_VIDEO)
        if (hasVideo) return reading(if (sentComposer && !tabBar) Surface.SENT_VIDEO else Surface.SHORT_VIDEO)
        return reading(Surface.OTHER)
    }

    private fun labelledTabs(s: Screen, shown: List<Int>): List<Tab> = shown.mapNotNull { i ->
        val n = s.nodes[i]
        val label = n.label
        if (label != null && label in TAB_LABELS && n.centerY >= s.height * TAB_AREA) Tab(i, label) else null
    }

    /**
     * For languages whose words aren't known: five equal buttons along the bottom, with one
     * selected, are Home, (Shop or Friends), Create, Inbox and Profile.
     */
    private fun tabsByPosition(s: Screen, shown: List<Int>): List<Tab> {
        val buttons = shown.filter {
            val n = s.nodes[it]
            n.clickable && !n.editable && n.centerY >= s.height * TAB_AREA &&
                n.width >= s.width * 0.15 && n.width <= s.width * 0.25
        }.distinctBy { s.nodes[it].left }.sortedBy { s.nodes[it].left }
        if (buttons.size != 5) return emptyList()
        if (buttons.maxOf { s.nodes[it].top } - buttons.minOf { s.nodes[it].top } > s.height * 0.02) return emptyList()
        if (buttons.none { isSelected(s, it) }) return emptyList()
        return listOf(Tab(buttons[0], Label.HOME), Tab(buttons[3], Label.INBOX), Tab(buttons[4], Label.PROFILE))
    }

    /** The wording is only part of the button: go up to the top of the button around it. */
    private fun buttonTop(s: Screen, index: Int): Int {
        var top = s.nodes[index].top
        var parent = s.nodes[index].parent
        repeat(2) {
            if (parent < 0) return top
            val n = s.nodes[parent]
            if (n.width > s.width * 0.3 || n.centerY < s.height * BOTTOM_AREA) return top
            top = minOf(top, n.top)
            parent = n.parent
        }
        return top
    }

    /** The selected flag can sit on the button, on its icon, or on the cell around it. */
    private fun isSelected(s: Screen, index: Int): Boolean {
        if (s.selectedWithin(index)) return true
        var parent = s.nodes[index].parent
        repeat(2) {
            if (parent < 0 || s.nodes[parent].width > s.width * 0.3) return false
            if (s.selectedWithin(parent)) return true
            parent = s.nodes[parent].parent
        }
        return false
    }
}
