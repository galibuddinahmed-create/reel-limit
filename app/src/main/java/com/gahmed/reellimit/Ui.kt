package com.gahmed.reellimit

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.format.DateTimeFormatter

inline fun <reified T : Any> Context.systemService(): T = getSystemService(T::class.java) as T

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

fun Context.toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

fun Context.tryStart(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (e: Exception) {
    false
}

fun Context.installedVersion(packageName: String): String? = try {
    packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
} catch (e: PackageManager.NameNotFoundException) {
    null
}

/**
 * Android 15+ draws every app behind the status and navigation bars.
 * Pad the screen's content so nothing hides underneath them.
 */
fun View.padForSystemBars() {
    if (Build.VERSION.SDK_INT < 35) return
    val left = paddingLeft
    val top = paddingTop
    val right = paddingRight
    val bottom = paddingBottom
    setOnApplyWindowInsetsListener { view, insets ->
        val bars = insets.getInsets(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
        )
        view.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom)
        insets
    }
    requestApplyInsets()
}

/** A scrolling screen built in code, redrawn every second while it shows. */
abstract class ColumnActivity : Activity() {

    protected lateinit var column: LinearLayout
        private set

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    protected fun buildColumn() {
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
        }
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            addView(column)
        }
        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(tick)
        tick.run()
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    protected open fun refresh() {}

    protected fun <T : View> place(view: T, topDp: Int = 0): T {
        column.addView(
            view,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(topDp) },
        )
        return view
    }

    protected fun title(text: String): TextView = place(TextView(this).apply {
        this.text = text
        textSize = 24f
        setTextColor(getColor(R.color.ink))
        setTypeface(typeface, Typeface.BOLD)
    })

    protected fun section(text: String): TextView = place(TextView(this).apply {
        this.text = text
        textSize = 18f
        setTextColor(getColor(R.color.ink))
        setTypeface(typeface, Typeface.BOLD)
    }, 28)

    protected fun body(text: String = "", topDp: Int = 6): TextView = place(TextView(this).apply {
        this.text = text
        textSize = 16f
        setTextColor(getColor(R.color.ink))
    }, topDp)

    protected fun note(text: String = "", topDp: Int = 4): TextView = place(TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(getColor(R.color.ink_secondary))
    }, topDp)

    protected fun button(text: String, topDp: Int = 6, onClick: () -> Unit): Button = place(Button(this).apply {
        this.text = text
        isAllCaps = false
        setOnClickListener { onClick() }
    }, topDp)

    protected fun switchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit): Switch =
        place(Switch(this).apply {
            this.text = text
            textSize = 16f
            minHeight = dp(52)
            isChecked = checked
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }, 6)
}

fun TextView.showIf(message: String?) {
    visibility = if (message == null) View.GONE else View.VISIBLE
    if (message != null && text.toString() != message) text = message
}

object Times {

    /** "12:04", or "1:02:03" from an hour up. Rounds up, so 0:00 means truly used up. */
    fun countdown(ms: Long): String {
        val seconds = (ms + 999) / 1000
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        val s = seconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun minutesLeft(ms: Long): Long = (ms + 59_999) / 60_000

    /** "18 min", "1 h 5 min", or seconds under a minute. */
    fun watched(ms: Long): String {
        val minutes = ms / 60_000
        return when {
            ms < 60_000 -> "${ms / 1000} sec"
            minutes < 60 -> "$minutes min"
            minutes % 60 == 0L -> "${minutes / 60} h"
            else -> "${minutes / 60} h ${minutes % 60} min"
        }
    }

    private val shortDay = DateTimeFormatter.ofPattern("EEE")
    private val longDay = DateTimeFormatter.ofPattern("EEE d MMM")

    fun shortDay(day: Long): String = LocalDate.ofEpochDay(day).format(shortDay)

    fun longDay(day: Long): String = LocalDate.ofEpochDay(day).format(longDay)
}
