package com.gahmed.reellimit

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

data class Countdown(val text: String, val window: Rect)

data class Cover(
    val area: Rect,
    val target: Target,
    val packageName: String,
    val compact: Boolean,
    val limitText: String,
)

/**
 * The countdown, the short messages and the "Time's up" cover. These are accessibility overlays,
 * so they need no "display over other apps" permission. Safe to call from any thread.
 */
class Overlays(private val service: AccessibilityService) {

    private val main = Handler(Looper.getMainLooper())
    private val windows = service.systemService<WindowManager>()
    private val audio = service.systemService<AudioManager>()

    private var countdownView: TextView? = null
    private var countdownWindow: Rect? = null
    private var coverView: View? = null
    private var coverShown: Cover? = null
    private var bannerView: View? = null
    private val hideBanner = Runnable { removeBanner() }
    private var destroyed = false

    private val quiet = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        .setOnAudioFocusChangeListener({ }, main)
        .build()

    fun show(countdown: Countdown?, cover: Cover?) {
        main.post {
            if (destroyed) return@post
            setCountdown(countdown)
            setCover(cover)
        }
    }

    fun banner(text: String) {
        main.post {
            if (destroyed) return@post
            removeBanner()
            val view = pill(text, 15f)
            if (add(view, floating(y = service.dp(130)))) {
                bannerView = view
                main.postDelayed(hideBanner, BANNER_MS)
            }
        }
    }

    fun destroy() {
        main.post {
            setCountdown(null)
            setCover(null)
            removeBanner()
            destroyed = true
        }
    }

    private fun setCountdown(value: Countdown?) {
        val existing = countdownView
        if (value != null && existing != null && countdownWindow == value.window) {
            if (existing.text.toString() != value.text) existing.text = value.text
            return
        }
        existing?.let { remove(it) }
        countdownView = null
        countdownWindow = null
        if (value == null) return
        val view = pill(value.text, 14f).apply { tag = "countdown" }
        if (add(view, floating(y = value.window.top + service.dp(100)))) {
            countdownView = view
            countdownWindow = value.window
        }
    }

    private fun setCover(value: Cover?) {
        if (value == coverShown) return
        val hadCover = coverView != null
        coverView?.let { remove(it) }
        coverView = null
        coverShown = null

        if (value != null) {
            val view = coverContent(value)
            val params = params(value.area.width(), value.area.height(), touchable = true).apply {
                gravity = Gravity.TOP or Gravity.START
                x = value.area.left
                y = value.area.top
                title = "ReelLimitCover"
            }
            if (add(view, params)) {
                coverView = view
                coverShown = value
                // Pauses the video's sound.
                if (!hadCover) audio.requestAudioFocus(quiet)
            }
        }
        if (hadCover && coverView == null) audio.abandonAudioFocusRequest(quiet)
    }

    private fun coverContent(cover: Cover): View {
        val column = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(18, 18, 22))
            setPadding(service.dp(24), service.dp(8), service.dp(24), service.dp(8))
        }
        fun line(text: String, size: Float, bold: Boolean = false) {
            column.addView(TextView(service).apply {
                this.text = text
                textSize = size
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                if (bold) setTypeface(typeface, Typeface.BOLD)
                setPadding(0, 0, 0, service.dp(10))
            })
        }
        fun action(text: String, onClick: () -> Unit) {
            column.addView(
                Button(service).apply {
                    this.text = text
                    isAllCaps = false
                    setOnClickListener { onClick() }
                },
                LinearLayout.LayoutParams(service.dp(240), LinearLayout.LayoutParams.WRAP_CONTENT),
            )
        }

        line("Time's up", if (cover.compact) 14f else 28f, bold = true)
        if (cover.compact) return column
        line(cover.limitText, 16f)
        line(
            if (cover.target == Target.INSTAGRAM) "Your messages still work."
            else "Your messages still work: tap Inbox below.",
            16f,
        )
        if (cover.target == Target.INSTAGRAM) action("Open messages") { openInstagramInbox(cover.packageName) }
        action("Go back") { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) }
        action("Leave ${cover.target.label}") { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) }
        return column
    }

    private fun openInstagramInbox(pkg: String) {
        val inbox = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/direct/inbox/"))
            .setPackage(pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!service.tryStart(inbox)) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }

    private fun pill(text: String, size: Float) = TextView(service).apply {
        this.text = text
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD)
        setPadding(service.dp(14), service.dp(6), service.dp(14), service.dp(6))
        background = GradientDrawable().apply {
            cornerRadius = service.dp(18).toFloat()
            setColor(Color.argb(215, 18, 18, 22))
        }
    }

    private fun floating(y: Int): WindowManager.LayoutParams {
        val wrap = WindowManager.LayoutParams.WRAP_CONTENT
        return params(wrap, wrap, touchable = false).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            this.y = y
            title = "ReelLimitNote"
        }
    }

    private fun params(width: Int, height: Int, touchable: Boolean): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return WindowManager.LayoutParams(
            width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT,
        ).apply {
            // Positions are measured from the very top of the screen.
            if (Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
        }
    }

    private fun removeBanner() {
        main.removeCallbacks(hideBanner)
        bannerView?.let { remove(it) }
        bannerView = null
    }

    private fun add(view: View, params: WindowManager.LayoutParams): Boolean = try {
        windows.addView(view, params)
        true
    } catch (e: Exception) {
        false // the service is shutting down
    }

    private fun remove(view: View) {
        try {
            windows.removeViewImmediate(view)
        } catch (e: Exception) {
            // Already gone.
        }
    }

    private companion object {
        const val BANNER_MS = 3_500L
    }
}
