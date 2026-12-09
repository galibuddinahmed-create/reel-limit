package com.gahmed.reellimit

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class ScreenCheckActivity : ColumnActivity() {

    private lateinit var dot: View
    private lateinit var state: TextView
    private lateinit var toggle: Button
    private lateinit var save: Button
    private var lastRecording: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildColumn()

        subHeader("Screen check")

        card(topDp = 12) {
            cardTitle("How to run Screen check", parent = this)
            bodyText(
                "Use this if Reels or TikTok get through, or if something gets blocked that shouldn't.\n\n" +
                    "1. Tap Start.\n" +
                    "2. In the app with the problem, visit: the videos, your messages, one chat, a video someone sent, " +
                    "and the screen that went wrong. Stay 3 seconds on each.\n" +
                    "3. Come back here and tap “Save the file”.\n" +
                    "4. Send that file to Claude.",
                topDp = 8,
                parent = this,
            )
            tintedCard(R.color.accent_soft, R.color.accent_soft, topDp = 14, padH = 14, padV = 12, parent = this) {
                captionText(
                    "The file holds only the names and positions of buttons and boxes. No messages, names, captions, " +
                        "or pictures are ever saved.",
                    topDp = 0,
                    parent = this,
                ).setTextColor(getColor(R.color.ink))
            }
        }

        card(topDp = 12) {
            val statusRow = LinearLayout(this@ScreenCheckActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            dot = View(this@ScreenCheckActivity)
            state = TextView(this@ScreenCheckActivity).apply {
                textSize = 15f
                setTextColor(getColor(R.color.ink))
            }
            statusRow.addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(10) })
            statusRow.addView(state, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            place(statusRow, 0, parent = this)

            toggle = primaryButton("Start", topDp = 14, parent = this) {
                if (ScreenRecorder.recording) {
                    ScreenRecorder.stop()
                } else if (!GuardService.connected) {
                    toast("The blocker has to be switched on first.")
                } else {
                    ScreenRecorder.start(this@ScreenCheckActivity)
                }
                refresh()
            }
            save = secondaryButton("Save the file", topDp = 10, parent = this) { chooseWhereToSave() }
        }
    }

    override fun refresh() {
        val recording = ScreenRecorder.recording
        val count = ScreenRecorder.count
        if (lastRecording != recording) {
            lastRecording = recording
            dot.background = roundedRect(
                getColor(if (recording) R.color.problem else R.color.ink_muted),
                999,
            )
        }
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
