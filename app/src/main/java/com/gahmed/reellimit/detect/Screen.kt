package com.gahmed.reellimit.detect

/** What kind of screen an app is showing. */
enum class Surface {
    /** Inbox or chat. Never blocked, never counted. */
    MESSAGES,

    /** A video opened from a chat. Allowed and free, until the user swipes on from it. */
    SENT_VIDEO,

    /** Reels, or any TikTok video. Counts, and is blocked when the time is used up. */
    SHORT_VIDEO,

    /** Anything else, and anything not recognised. Never blocked, so messages can't be blocked by mistake. */
    OTHER,
}

/** The only things ever learned from on-screen wording. The wording itself is thrown away. */
enum class Label { HOME, FRIENDS, INBOX, PROFILE, OTHER_TAB, COMPOSER, VIDEO_CONTROL }

/**
 * One view, without any of its text.
 *
 * @param id resource name without the package, e.g. "clips_tab"
 * @param key hash of a video's author, only for telling one video from the next
 * @param parent index of the parent in [Screen.nodes], -1 for the root
 * @param handle the live accessibility node, for clicking; null in tests
 */
class UiNode(
    val id: String?,
    val cls: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val visible: Boolean,
    val selected: Boolean,
    val clickable: Boolean,
    val editable: Boolean,
    val label: Label?,
    val key: Int?,
    val parent: Int,
    val handle: Any? = null,
) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2
}

/**
 * One window's views in paint order: a parent comes before its children, and whatever is drawn
 * later (so on top) comes later in the list.
 */
class Screen(val nodes: List<UiNode>, val width: Int, val height: Int, val activity: String? = null) {

    /** For each node, the index just after its last descendant. */
    private val ends = IntArray(nodes.size) { it + 1 }.also { ends ->
        for (i in nodes.indices.reversed()) {
            val parent = nodes[i].parent
            if (parent >= 0) ends[parent] = maxOf(ends[parent], ends[i])
        }
    }

    fun subtree(index: Int): IntRange = index until ends[index]

    fun onScreen(index: Int): Boolean {
        val n = nodes[index]
        return n.visible && n.width > 0 && n.height > 0 &&
            n.centerX in 0 until width && n.centerY in 0 until height
    }

    fun selectedWithin(index: Int): Boolean = subtree(index).any { nodes[it].selected }

    /**
     * Whether a later, nearly full-screen view with content of its own is painted over [index].
     * Instagram keeps the Reels player "visible" behind chats, stories and other screens, so being
     * visible doesn't mean being in front.
     *
     * @param sameFamily ids that belong with [index]: a layer containing one isn't covering it
     */
    fun covered(index: Int, sameFamily: (String) -> Boolean): Boolean {
        val target = nodes[index]
        for (j in ends[index] until nodes.size) {
            if (!onScreen(j)) continue
            val n = nodes[j]
            if (n.width < width * 0.85 || n.height < height * 0.70) continue
            if (target.centerX !in n.left until n.right || target.centerY !in n.top until n.bottom) continue

            var content = 0
            var related = false
            for (k in subtree(j)) {
                val id = nodes[k].id
                if (id != null && sameFamily(id)) {
                    related = true
                    break
                }
                if ((id != null || nodes[k].label != null) && onScreen(k)) content++
            }
            if (!related && content >= MIN_CONTENT) return true
        }
        return false
    }

    private companion object {
        /** An empty see-through layer doesn't hide anything. */
        const val MIN_CONTENT = 3
    }
}

/**
 * What the rules made of a screen.
 *
 * @param inChat an open conversation (not the inbox list)
 * @param tabBar the app's bottom buttons are on screen
 * @param exit the Messages or Inbox button to press when the time is used up
 * @param tabBarTop where the "Time's up" cover must stop, so the bottom buttons stay usable
 */
class Reading(
    val surface: Surface,
    val inChat: Boolean = false,
    val tabBar: Boolean = false,
    val videoKey: Int? = null,
    val exit: Int? = null,
    val tabBarTop: Int? = null,
)
