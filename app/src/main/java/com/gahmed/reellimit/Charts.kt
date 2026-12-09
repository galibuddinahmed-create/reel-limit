package com.gahmed.reellimit

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View

/** The big ring: how much of today's time is left. */
class RingView(context: Context) : View(context) {

    private var fraction = 0f
    private var big = ""
    private var small = ""
    private var isPaused = false

    private val stroke = context.dpf(14)
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        color = context.getColor(R.color.meter_track)
    }
    private val fill = Paint(track).apply {
        strokeCap = Paint.Cap.ROUND
        color = context.getColor(R.color.meter_fill)
    }
    private val bigText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        fontFeatureSettings = "tnum"
        color = context.getColor(R.color.ink)
    }
    private val smallText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        color = context.getColor(R.color.ink_secondary)
    }
    private val arc = RectF()

    fun set(remainingMs: Long, limitMs: Long, caption: String, paused: Boolean = false) {
        val newBig = Times.countdown(remainingMs)
        val newFraction = if (limitMs > 0) (remainingMs.toFloat() / limitMs).coerceIn(0f, 1f) else 0f
        if (newBig == big && caption == small && newFraction == fraction && paused == isPaused) return
        big = newBig
        small = caption
        fraction = newFraction
        isPaused = paused
        fill.color = context.getColor(
            when {
                paused -> R.color.meter_paused
                fraction < LOW -> R.color.meter_low
                else -> R.color.meter_fill
            }
        )
        contentDescription = "$big $caption"
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), context.dp(212))
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) / 2f - stroke
        arc.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawOval(arc, track)
        if (fraction > 0f) canvas.drawArc(arc, -90f, 360f * fraction, false, fill)

        bigText.textSize = context.dpf(if (big.length > 5) 34 else 44)
        smallText.textSize = context.dpf(14)
        val bigY = cy + bigText.textSize * 0.18f
        canvas.drawText(big, cx, bigY, bigText)
        canvas.drawText(small, cx, bigY + context.dpf(24), smallText)
    }

    private companion object {
        const val LOW = 0.17f // the last 5 of 30 minutes
    }
}

/** The last seven days as stacked bars (Instagram, then TikTok on top). Tap a day for its numbers. */
class WeekChartView(context: Context) : View(context) {

    var onPick: ((DayUse) -> Unit)? = null

    private var days: List<DayUse> = emptyList()
    private var limitMs = 0L
    private var picked = 6

    private val instagram = fillPaint(R.color.series_instagram)
    private val tiktok = fillPaint(R.color.series_tiktok)
    private val pickedColumn = fillPaint(R.color.surface_subtle)
    private val axis = fillPaint(R.color.axis).apply { strokeWidth = context.dpf(1) }
    private val limitLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.axis)
        strokeWidth = context.dpf(1)
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(context.dpf(4), context.dpf(4)), 0f)
    }
    private val text = fillPaint(R.color.ink_secondary).apply { textSize = context.dpf(12) }
    private val pickedText = fillPaint(R.color.ink).apply {
        textSize = context.dpf(12)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val path = Path()
    private val highlightRect = RectF()

    private fun fillPaint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = context.getColor(color) }

    fun set(days: List<DayUse>, limitMs: Long) {
        if (this.days == days && this.limitMs == limitMs) return
        this.days = days
        this.limitMs = limitMs
        contentDescription = days.joinToString("; ") { "${Times.longDay(it.day)}: ${Times.watched(it.totalMs)}" }
        days.getOrNull(picked)?.let { onPick?.invoke(it) }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), context.dp(192))
    }

    private val plotRight get() = width - context.dpf(42) // room for the limit's label

    override fun onDraw(canvas: Canvas) {
        if (days.isEmpty()) return
        val top = context.dpf(26)
        val base = height - context.dpf(28)
        val scale = maxOf(limitMs, days.maxOf { it.totalMs }, 5 * 60_000L).toFloat()
        fun y(ms: Long) = base - (base - top) * ms / scale

        val slot = plotRight / days.size
        val half = minOf(context.dpf(26), slot * 0.56f) / 2f
        val gap = context.dpf(2)

        // Highlight behind the selected day column.
        val highlightPad = context.dpf(4)
        val pickedCx = slot * picked + slot / 2f
        highlightRect.set(
            (pickedCx - slot * 0.44f).coerceAtLeast(0f),
            highlightPad,
            (pickedCx + slot * 0.44f).coerceAtMost(plotRight),
            height.toFloat() - context.dpf(2),
        )
        canvas.drawRoundRect(highlightRect, context.dpf(10), context.dpf(10), pickedColumn)

        if (limitMs > 0) {
            val limitY = y(limitMs)
            canvas.drawLine(0f, limitY, plotRight, limitY, limitLine)
            text.textAlign = Paint.Align.RIGHT
            canvas.drawText("${limitMs / 60_000}m", width.toFloat(), limitY + context.dpf(4), text)
        }

        days.forEachIndexed { i, day ->
            val cx = slot * i + slot / 2f
            val split = y(day.instagramMs)
            val end = y(day.totalMs)
            if (day.instagramMs > 0) bar(canvas, cx - half, split, cx + half, base, day.tiktokMs == 0L, instagram)
            if (day.tiktokMs > 0) {
                val bottom = if (day.instagramMs > 0) split - gap else base
                bar(canvas, cx - half, minOf(end, bottom), cx + half, bottom, true, tiktok)
            }
            if (i == picked && day.totalMs > 0) {
                canvas.drawText(Times.watched(day.totalMs), cx, end - context.dpf(7), pickedText)
            }
            text.textAlign = Paint.Align.CENTER
            val name = if (i == days.lastIndex) "Today" else Times.shortDay(day.day)
            canvas.drawText(name, cx, height - context.dpf(9), if (i == picked) pickedText else text)
        }
        canvas.drawLine(0f, base, plotRight, base, axis)
    }

    /** Square at the baseline, rounded at the data's end. */
    private fun bar(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, roundTop: Boolean, paint: Paint) {
        val r = if (roundTop) minOf(context.dpf(6), bottom - top) else 0f
        path.reset()
        path.addRoundRect(left, top, right, bottom, floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW)
        canvas.drawPath(path, paint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (days.isEmpty()) return false
        if (event.action == MotionEvent.ACTION_UP) {
            picked = (event.x / (plotRight / days.size)).toInt().coerceIn(0, days.lastIndex)
            onPick?.invoke(days[picked])
            invalidate()
        }
        return true
    }
}
