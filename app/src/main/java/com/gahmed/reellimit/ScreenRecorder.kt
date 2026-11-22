package com.gahmed.reellimit

import android.content.Context
import android.os.SystemClock
import com.gahmed.reellimit.detect.Reading
import com.gahmed.reellimit.detect.Screen
import com.gahmed.reellimit.detect.Surface
import java.io.File

/**
 * "Screen check": for three minutes, saves the layout of each different Instagram and TikTok
 * screen, without any wording, so detection can be fixed when those apps change.
 */
object ScreenRecorder {

    const val MINUTES = 3
    private const val MAX_SCREENS = 60

    private var file: File? = null
    private var until = 0L
    private val saved = HashSet<Int>()

    var count = 0
        private set

    val recording: Boolean get() = count < MAX_SCREENS && SystemClock.elapsedRealtime() < until

    fun fileIn(context: Context): File = File(context.filesDir, "screen-check.txt")

    @Synchronized
    fun start(context: Context) {
        val target = fileIn(context)
        val versions = Target.allPackages.mapNotNull { pkg -> context.installedVersion(pkg)?.let { "$pkg $it" } }
        target.writeText(
            buildString {
                append("Reel Limit ").append(context.installedVersion(context.packageName)).append('\n')
                append("Android ").append(android.os.Build.VERSION.SDK_INT).append(", ")
                append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL).append('\n')
                versions.forEach { append(it).append('\n') }
                append("View names, positions and states only. No text from the screen.\n\n")
            }
        )
        file = target
        saved.clear()
        count = 0
        until = SystemClock.elapsedRealtime() + MINUTES * 60_000L
    }

    @Synchronized
    fun stop() {
        until = 0
    }

    @Synchronized
    fun capture(target: Target, version: String, screen: Screen, reading: Reading, treatedAs: Surface) {
        val out = file ?: return
        if (!recording || !saved.add(ScreenDump.signature(screen, treatedAs))) return
        out.appendText(ScreenDump.format(target.label, version, screen, reading, treatedAs) + "\n")
        count++
    }
}
