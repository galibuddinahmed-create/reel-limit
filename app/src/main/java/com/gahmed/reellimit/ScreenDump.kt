package com.gahmed.reellimit

import com.gahmed.reellimit.detect.Reading
import com.gahmed.reellimit.detect.Screen
import com.gahmed.reellimit.detect.Surface

/**
 * One screen of a "Screen check" file: view names, kinds, positions and states. It's built from
 * [Screen], which holds no wording, and it leaves out the author hash too.
 */
object ScreenDump {

    private val UNSAFE = Regex("[^A-Za-z0-9_.$]")

    fun format(app: String, version: String, screen: Screen, reading: Reading, treatedAs: Surface): String =
        buildString {
            append("=== ").append(app).append(' ').append(version.replace(UNSAFE, ""))
            append(" read=").append(reading.surface).append(" treatedAs=").append(treatedAs)
            append(" chat=").append(reading.inChat).append(" tabBar=").append(reading.tabBar)
            append(" size=").append(screen.width).append('x').append(screen.height)
            append(" activity=").append(screen.activity?.substringAfterLast('.')?.replace(UNSAFE, "") ?: "?")
            append('\n')
            screen.nodes.forEachIndexed { i, n ->
                append(i).append('<').append(n.parent).append(' ')
                append(n.cls.replace(UNSAFE, "")).append(' ')
                append(n.id ?: "-")
                append(" [").append(n.left).append(',').append(n.top).append(',')
                append(n.right).append(',').append(n.bottom).append(']')
                if (!n.visible) append(" hidden")
                if (n.selected) append(" selected")
                if (n.clickable) append(" clickable")
                if (n.editable) append(" editable")
                if (n.label != null) append(" label=").append(n.label)
                append('\n')
            }
        }

    /** The same for two captures of one layout, so it's only saved once. */
    fun signature(screen: Screen, treatedAs: Surface): Int {
        val shape = screen.nodes
            .filter { it.visible && (it.id != null || it.selected) }
            .map { "${it.id}:${it.selected}" }
            .toSet()
        return 31 * shape.hashCode() + treatedAs.ordinal
    }
}
