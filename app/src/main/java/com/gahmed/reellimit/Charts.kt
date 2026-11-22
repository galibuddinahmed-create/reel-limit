package com.gahmed.reellimit

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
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

    private val stroke = context.dp(14).toFloat()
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
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = context.getColor(R.color.ink)
    }
    private val smallText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = context.getColor(R.color.ink_secondary)
    }
    private val arc = RectF()

    fun set(remainingMs: Long, limitMs: Long, caption: String) {
        val newBig = Times.countdown(remainingMs)
        if (newBig == big && caption == small) return
        big = newBig
        small = caption
        fraction = if (limitMs > 0) (remainingMs.toFloat() / limitMs).coerceIn(0f, 1f) else 0f
        fill.color = context.getColor(if (fraction < LOW) R.color.meter_low else R.color.meter_fill)
        contentDescription = "$big $caption"
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), context.dp(230))
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) / 2f - stroke
        arc.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawOval(arc, track)
        if (fraction > 0f) canvas.drawArc(arc, -90f, 360f * fraction, false, fill)
        bigText.textSize = context.dp(if (big.length > 5) 36 else 46).toFloat()
        smallText.textSize = context.dp(15).toFloat()
        canvas.drawText(big, cx, cy + bigText.textSize * 0.25f, bigText)
        canvas.drawText(small, cx, cy + bigText.textSize * 0.25f + context.dp(24), smallText)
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
    private val axis = fillPaint(R.color.axis).apply { strokeWidth = context.dp(1).toFloat() }
    private val text = fillPaint(R.color.ink_secondary).apply { textSize = context.dp(12).toFloat() }
    private val pickedText = fillPaint(R.color.ink).apply {
        textSize = context.dp(12).toFloat()
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val path = Path()

    private fun fillPaint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = context.getColor(color) }

    fun set(days: List<DayUse>, limitMs: Long) {
        this.days = days
        this.limitMs = limitMs
        contentDescription = days.joinToString("; ") { "${Times.longDay(it.day)}: ${Times.watched(it.totalMs)}" }
        days.getOrNull(picked)?.let { onPick?.invoke(it) }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), context.dp(184))
    }

    private val plotRight get() = width - context.dp(48).toFloat() // room for the limit's label

    override fun onDraw(canvas: Canvas) {
        if (days.isEmpty()) return
        val top = context.dp(22).toFloat()
        val base = height - context.dp(26).toFloat()
        val scale = maxOf(limitMs, days.maxOf { it.totalMs }, 5 * 60_000L).toFloat()
        fun y(ms: Long) = base - (base - top) * ms / scale

        if (limitMs > 0) {
            val limitY = y(limitMs)
            canvas.drawLine(0f, limitY, plotRight, limitY, axis)
            text.textAlign = Paint.Align.RIGHT
            canvas.drawText("${limitMs / 60_000} min", width.toFloat(), limitY + context.dp(4), text)
        }

        val slot = plotRight / days.size
        val half = minOf(context.dp(24).toFloat(), slot * 0.6f) / 2
        val gap = context.dp(2).toFloat()
        days.forEachIndexed { i, day ->
            val cx = slot * i + slot / 2
            val split = y(day.instagramMs)
            val end = y(day.totalMs)
            if (day.instagramMs > 0) bar(canvas, cx - half, split, cx + half, base, day.tiktokMs == 0L, instagram)
            if (day.tiktokMs > 0) {
                val bottom = if (day.instagramMs > 0) split - gap else base
                bar(canvas, cx - half, minOf(end, bottom), cx + half, bottom, true, tiktok)
            }
            if (i == picked && day.totalMs > 0) {
                canvas.drawText(Times.watched(day.totalMs), cx, end - context.dp(6), pickedText)
            }
            text.textAlign = Paint.Align.CENTER
            val name = if (i == days.lastIndex) "Today" else Times.shortDay(day.day)
            canvas.drawText(name, cx, height - context.dp(8).toFloat(), if (i == picked) pickedText else text)
        }
        canvas.drawLine(0f, base, plotRight, base, axis)
    }

    /** Square at the baseline, rounded at the data's end. */
    private fun bar(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, roundTop: Boolean, paint: Paint) {
        val r = if (roundTop) minOf(context.dp(4).toFloat(), bottom - top) else 0f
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
