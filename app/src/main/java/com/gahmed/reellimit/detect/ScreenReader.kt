package com.gahmed.reellimit.detect

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.gahmed.reellimit.Target

/** Copies a window's views into a [Screen], keeping the structure and dropping all wording. */
object ScreenReader {

    private const val MAX_NODES = 1200
    private const val MAX_DEPTH = 80

    /** View names are developer-chosen words. Anything else could hold content, so it's dropped. */
    private val SAFE_ID = Regex("[A-Za-z0-9_]{1,80}")

    private class Raw(val info: AccessibilityNodeInfo) {
        val children = mutableListOf<Raw>()
    }

    /**
     * Positions in the result are relative to [window], so the rules work the same in split screen.
     */
    fun read(root: AccessibilityNodeInfo, target: Target, window: Rect, activity: String?): Screen {
        var budget = MAX_NODES

        // Topmost first, so if the limit is hit it's the hidden bottom layers that get cut off.
        fun gather(raw: Raw, depth: Int) {
            if (depth >= MAX_DEPTH) return
            val children = (0 until raw.info.childCount)
                .mapNotNull { raw.info.getChild(it) }
                .sortedBy { it.drawingOrder }
            for (child in children.asReversed()) {
                if (budget <= 0) return
                budget--
                val node = Raw(child)
                raw.children += node
                if (child.isVisibleToUser) gather(node, depth + 1)
            }
        }

        val top = Raw(root)
        gather(top, 0)

        val nodes = ArrayList<UiNode>()
        val rect = Rect()
        fun flatten(raw: Raw, parent: Int) {
            val index = nodes.size
            nodes += toNode(raw.info, target, window, parent, rect)
            for (child in raw.children.asReversed()) flatten(child, index)
        }
        flatten(top, -1)
        return Screen(nodes, window.width(), window.height(), activity)
    }

    private fun toNode(info: AccessibilityNodeInfo, target: Target, window: Rect, parent: Int, rect: Rect): UiNode {
        info.getBoundsInScreen(rect)
        rect.offset(-window.left, -window.top)
        val id = entryName(info.viewIdResourceName)
        val visible = info.isVisibleToUser
        var label: Label? = null
        var key: Int? = null
        if (visible) {
            when (target) {
                // Instagram works on view names alone. Its wording is never looked at.
                Target.INSTAGRAM -> if (InstagramRules.isAuthor(id)) key = info.text?.toString()?.hashCode()
                Target.TIKTOK -> {
                    label = TikTokRules.labelFor(info.text, info.contentDescription, info.hintText, rect.centerY(), window.height())
                    if (TikTokRules.isAuthor(id)) key = info.text?.toString()?.hashCode()
                }
            }
        }
        return UiNode(
            id = id,
            cls = info.className?.toString()?.substringAfterLast('.') ?: "",
            left = rect.left,
            top = rect.top,
            right = rect.right,
            bottom = rect.bottom,
            visible = visible,
            selected = info.isSelected,
            clickable = info.isClickable,
            editable = info.isEditable,
            label = label,
            key = key,
            parent = parent,
            handle = info,
        )
    }

    fun entryName(fullId: String?): String? {
        if (fullId == null || !fullId.contains(":id/")) return null
        return fullId.substringAfter(":id/").takeIf { SAFE_ID.matches(it) }
    }
}
