package com.gahmed.reellimit

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.format.DateTimeFormatter

inline fun <reified T : Any> Context.systemService(): T = getSystemService(T::class.java) as T

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

fun Context.dpf(value: Int): Float = value * resources.displayMetrics.density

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

fun Context.roundedRect(
    fillColor: Int,
    radiusDp: Int,
    strokeColor: Int? = null,
    strokeWidthDp: Int = 1,
): GradientDrawable = GradientDrawable().apply {
    cornerRadius = dpf(radiusDp)
    setColor(fillColor)
    if (strokeColor != null) setStroke(dp(strokeWidthDp).coerceAtLeast(1), strokeColor)
}

fun Context.rippleRoundedRect(
    fillColor: Int,
    radiusDp: Int,
    strokeColor: Int? = null,
    strokeWidthDp: Int = 1,
): Drawable {
    val content = roundedRect(fillColor, radiusDp, strokeColor, strokeWidthDp)
    val mask = roundedRect(Color.WHITE, radiusDp)
    return RippleDrawable(ColorStateList.valueOf(getColor(R.color.ripple)), content, mask)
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
            setPadding(dp(16), dp(12), dp(16), dp(28))
        }
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            addView(column)
        }
        setContentView(scroll)
        scroll.padForSystemBars()
        if (Build.VERSION.SDK_INT >= 30) {
            val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val flags = if (night) 0 else WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(
                flags,
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
        }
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

    protected fun <T : View> place(view: T, topDp: Int = 0, parent: LinearLayout = column): T {
        parent.addView(
            view,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(topDp) },
        )
        return view
    }

    protected fun mainHeader(titleText: String, onSettings: () -> Unit): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(6), 0, dp(4))
        }
        bar.addView(
            TextView(this).apply {
                text = titleText
                textSize = 26f
                setTextColor(getColor(R.color.ink))
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        bar.addView(
            iconButton(R.drawable.ic_settings, "Settings", 44, onSettings),
            LinearLayout.LayoutParams(dp(44), dp(44)),
        )
        return place(bar, 0)
    }

    protected fun subHeader(titleText: String): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        bar.addView(
            iconButton(R.drawable.ic_back, "Back", 40) { finish() },
            LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) },
        )
        bar.addView(
            TextView(this).apply {
                text = titleText
                textSize = 22f
                setTextColor(getColor(R.color.ink))
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        return place(bar, 0)
    }

    private fun iconButton(iconRes: Int, description: String, sizeDp: Int, onClick: () -> Unit): FrameLayout {
        val icon = ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(getColor(R.color.ink))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        return FrameLayout(this).apply {
            contentDescription = description
            isClickable = true
            isFocusable = true
            background = rippleRoundedRect(getColor(R.color.surface), 14, getColor(R.color.border))
            addView(icon, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
            setOnClickListener { onClick() }
        }
    }

    protected fun card(
        topDp: Int = 12,
        padH: Int = 18,
        padV: Int = 18,
        parent: LinearLayout = column,
        build: LinearLayout.() -> Unit,
    ): LinearLayout = tintedCard(R.color.surface, R.color.border, topDp, padH, padV, parent, build)

    protected fun tintedCard(
        bgRes: Int,
        strokeRes: Int,
        topDp: Int = 12,
        padH: Int = 18,
        padV: Int = 18,
        parent: LinearLayout = column,
        build: LinearLayout.() -> Unit,
    ): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedRect(getColor(bgRes), 20, getColor(strokeRes))
            setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
        }
        place(container, topDp, parent)
        container.build()
        return container
    }

    protected fun cardTitle(text: String, topDp: Int = 0, parent: LinearLayout = column): TextView =
        place(TextView(this).apply {
            this.text = text
            textSize = 17f
            setTextColor(getColor(R.color.ink))
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }, topDp, parent)

    protected fun bodyText(text: String = "", topDp: Int = 6, parent: LinearLayout = column): TextView =
        place(TextView(this).apply {
            this.text = text
            textSize = 15f
            setTextColor(getColor(R.color.ink))
            setLineSpacing(0f, 1.25f)
        }, topDp, parent)

    protected fun captionText(text: String = "", topDp: Int = 4, parent: LinearLayout = column): TextView =
        place(TextView(this).apply {
            this.text = text
            textSize = 13.5f
            setTextColor(getColor(R.color.ink_secondary))
            setLineSpacing(0f, 1.25f)
        }, topDp, parent)

    protected fun primaryButton(
        text: String,
        topDp: Int = 12,
        parent: LinearLayout = column,
        onClick: () -> Unit,
    ): Button = styledButton(
        label = text,
        fillColor = getColor(R.color.accent_fill),
        strokeColor = null,
        textColor = getColor(R.color.on_accent),
        bold = true,
        topDp = topDp,
        parent = parent,
        onClick = onClick,
    )

    protected fun secondaryButton(
        text: String,
        topDp: Int = 10,
        parent: LinearLayout = column,
        onClick: () -> Unit,
    ): Button = styledButton(
        label = text,
        fillColor = getColor(R.color.surface_subtle),
        strokeColor = getColor(R.color.border),
        textColor = getColor(R.color.ink),
        bold = false,
        topDp = topDp,
        parent = parent,
        onClick = onClick,
    )

    private fun styledButton(
        label: String,
        fillColor: Int,
        strokeColor: Int?,
        textColor: Int,
        bold: Boolean,
        topDp: Int,
        parent: LinearLayout,
        onClick: () -> Unit,
    ): Button {
        val btn = object : Button(this) {
            override fun setEnabled(enabled: Boolean) {
                super.setEnabled(enabled)
                alpha = if (enabled) 1f else 0.42f
            }
        }.apply {
            this.text = label
            isAllCaps = false
            textSize = 15f
            setTextColor(textColor)
            typeface = Typeface.create("sans-serif-medium", if (bold) Typeface.BOLD else Typeface.NORMAL)
            minHeight = dp(48)
            minimumHeight = dp(48)
            stateListAnimator = null
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = rippleRoundedRect(fillColor, 14, strokeColor)
            setOnClickListener { onClick() }
        }
        return place(btn, topDp, parent)
    }

    protected fun pillButton(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(getColor(R.color.accent))
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        background = rippleRoundedRect(getColor(R.color.accent_soft), 999)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    class NavRow(val view: LinearLayout, val subtitle: TextView)

    protected fun navRow(
        iconRes: Int,
        title: String,
        subtitle: String? = null,
        parent: LinearLayout = column,
        onClick: () -> Unit,
    ): NavRow {
        val iconBox = FrameLayout(this).apply {
            background = roundedRect(getColor(R.color.accent_soft), 12)
            addView(
                ImageView(this@ColumnActivity).apply {
                    setImageResource(iconRes)
                    setColorFilter(getColor(R.color.accent))
                },
                FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER),
            )
        }
        val titleView = TextView(this).apply {
            text = title
            textSize = 16f
            setTextColor(getColor(R.color.ink))
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val subtitleView = TextView(this).apply {
            text = subtitle.orEmpty()
            textSize = 13.5f
            setTextColor(getColor(R.color.ink_secondary))
            visibility = if (subtitle.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
        val labels = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(titleView)
            addView(subtitleView, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(2) })
        }
        val chevron = ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron_right)
            setColorFilter(getColor(R.color.ink_muted))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            minimumHeight = dp(52)
            setPadding(dp(4), dp(8), dp(4), dp(8))
            background = rippleRoundedRect(Color.TRANSPARENT, 12)
            addView(iconBox, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(14) })
            addView(labels, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(chevron, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(8) })
            setOnClickListener { onClick() }
        }
        place(row, 0, parent)
        return NavRow(row, subtitleView)
    }

    protected fun styledSwitch(
        title: String,
        subtitle: String? = null,
        checked: Boolean,
        parent: LinearLayout = column,
        onChange: (Boolean) -> Unit,
    ): Switch {
        val titleView = TextView(this).apply {
            text = title
            textSize = 16f
            setTextColor(getColor(R.color.ink))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val labels = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(titleView)
            if (!subtitle.isNullOrEmpty()) {
                addView(
                    TextView(this@ColumnActivity).apply {
                        text = subtitle
                        textSize = 13.5f
                        setTextColor(getColor(R.color.ink_secondary))
                        setLineSpacing(0f, 1.2f)
                    },
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(3) },
                )
            }
        }
        val checkedStates = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val switch = Switch(this).apply {
            isChecked = checked
            thumbTintList = ColorStateList(
                checkedStates,
                intArrayOf(getColor(R.color.on_accent), getColor(R.color.surface)),
            )
            trackTintList = ColorStateList(
                checkedStates,
                intArrayOf(getColor(R.color.accent_fill), getColor(R.color.border)),
            )
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            setPadding(0, dp(4), 0, dp(4))
            addView(labels, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(12)
            })
            addView(switch)
            setOnClickListener { switch.toggle() }
        }
        place(row, 6, parent)
        return switch
    }

    inner class StatusPill {
        private val dot = View(this@ColumnActivity)
        private val labelView = TextView(this@ColumnActivity).apply {
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val view = LinearLayout(this@ColumnActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(6))
            addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(7) })
            addView(labelView)
        }

        private var lastText = ""
        private var lastFg = 0
        private var lastBg = 0

        fun update(label: String, fgColorRes: Int, bgColorRes: Int) {
            if (label == lastText && fgColorRes == lastFg && bgColorRes == lastBg) return
            lastText = label
            lastFg = fgColorRes
            lastBg = bgColorRes
            val fg = getColor(fgColorRes)
            val bg = getColor(bgColorRes)
            labelView.text = label
            labelView.setTextColor(fg)
            dot.background = roundedRect(fg, 999)
            view.background = roundedRect(bg, 999)
        }
    }

    protected fun statusPill(): StatusPill = StatusPill()

    protected fun divider(parent: LinearLayout = column, marginV: Int = 12): View {
        val line = View(this).apply { setBackgroundColor(getColor(R.color.border)) }
        parent.addView(
            line,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1).coerceAtLeast(1)).apply {
                topMargin = dp(marginV)
                bottomMargin = dp(marginV)
            },
        )
        return line
    }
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
