package com.gahmed.reellimit

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView

class ScreenCheckActivity : ColumnActivity() {

    private lateinit var state: TextView
    private lateinit var toggle: Button
    private lateinit var save: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildColumn()

        title("Screen check")
        body(
            "Use this if Reels or TikTok get through, or if something gets blocked that shouldn't.\n\n" +
                "1. Tap Start.\n" +
                "2. In the app with the problem, visit: the videos, your messages, one chat, a video someone sent, " +
                "and the screen that went wrong. Stay 3 seconds on each.\n" +
                "3. Come back here and tap “Save the file”.\n" +
                "4. Send that file to Claude."
        )
        note(
            "The file holds only the names and positions of buttons and boxes. It has no messages, names, captions " +
                "or pictures.",
            12,
        )
        state = body(topDp = 18)
        toggle = button("Start") {
            if (ScreenRecorder.recording) {
                ScreenRecorder.stop()
            } else if (!GuardService.connected) {
                toast("The blocker has to be switched on first.")
            } else {
                ScreenRecorder.start(this)
            }
            refresh()
        }
        save = button("Save the file") { chooseWhereToSave() }
    }

    override fun refresh() {
        val recording = ScreenRecorder.recording
        val count = ScreenRecorder.count
        state.text = when {
            recording -> "Recording for up to ${ScreenRecorder.MINUTES} minutes: $count screens so far."
            count > 0 -> "Stopped: $count screens recorded."
            else -> "Not recording."
        }
        toggle.text = if (recording) "Stop" else "Start"
        save.isEnabled = ScreenRecorder.fileIn(this).exists()
    }

    private fun chooseWhereToSave() {
        ScreenRecorder.stop()
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TITLE, "reel-limit-screen-check.txt")
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_SAVE)
        } catch (e: Exception) {
            toast("This phone couldn't open the save screen.")
        }
    }

    @Deprecated("Activity results without AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQUEST_SAVE || resultCode != Activity.RESULT_OK || uri == null) return
        try {
            val out = contentResolver.openOutputStream(uri, "wt") ?: return
            out.use { stream -> ScreenRecorder.fileIn(this).inputStream().use { it.copyTo(stream) } }
            toast("Saved. Now send that file to Claude.")
        } catch (e: Exception) {
            toast("Couldn't save the file there. Try another folder.")
        }
    }

    private companion object {
        const val REQUEST_SAVE = 2
    }
}
