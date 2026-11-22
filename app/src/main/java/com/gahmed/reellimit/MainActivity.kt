package com.gahmed.reellimit

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : ColumnActivity() {

    private lateinit var verdict: TextView
    private lateinit var fix: Button
    private lateinit var ring: RingView
    private lateinit var upcoming: TextView
    private lateinit var problems: TextView
    private lateinit var instagram: TextView
    private lateinit var tiktok: TextView
    private lateinit var chart: WeekChartView
    private lateinit var pickedDay: TextView
    private lateinit var numbers: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildColumn()

        title("Reel Limit")
        verdict = body()
        fix = button("Open phone setup") { openSetup() }
        ring = place(RingView(this), 12)
        upcoming = body()
        problems = body().apply { setTextColor(getColor(R.color.problem)) }

        section("Today")
        // These rows are also the chart's legend.
        instagram = legendRow(R.color.series_instagram)
        tiktok = legendRow(R.color.series_tiktok)

        section("Last 7 days")
        chart = place(WeekChartView(this), 8)
        pickedDay = note()
        chart.onPick = {
            pickedDay.text = "${Times.longDay(it.day)}: Instagram ${Times.watched(it.instagramMs)}, " +
                "TikTok ${Times.watched(it.tiktokMs)}"
        }
        numbers = body().apply { visibility = View.GONE }
        button("Show numbers") {
            numbers.visibility = if (numbers.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        button("Settings", 20) { startActivity(Intent(this, SettingsActivity::class.java)) }
        button("Phone setup guide") { openSetup() }

        if (savedInstanceState == null && !Store.status().limits.setupDone) openSetup()
    }

    override fun onResume() {
        super.onResume()
        WatchService.update(this)
    }

    private fun openSetup() = startActivity(Intent(this, SetupActivity::class.java))

    private fun legendRow(color: Int): TextView {
        val swatch = View(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(3).toFloat()
                setColor(getColor(color))
            }
        }
        val label = TextView(this).apply {
            textSize = 16f
            setTextColor(getColor(R.color.ink))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(swatch, LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(10) })
            addView(label)
        }
        place(row, 8)
        return label
    }

    override fun refresh() {
        val status = Store.status()
        val report = Health.report(this)
        val bad = report.level == Health.Level.BAD

        verdict.text = if (bad) "${report.title}\n${report.text}" else report.text
        verdict.setTextColor(getColor(if (bad) R.color.problem else R.color.ink))
        fix.visibility = if (bad || !status.limits.setupDone) View.VISIBLE else View.GONE

        ring.set(
            status.remainingMs,
            status.limitMs,
            when {
                status.paused -> "paused today"
                status.remainingMs <= 0 -> "used up until midnight"
                else -> "left of ${Times.watched(status.limitMs)}"
            },
        )

        val limits = status.limits
        val changes = listOfNotNull(
            if (limits.pendingMinutes >= 0) "From tomorrow: ${limits.pendingMinutes} minutes a day." else null,
            if (limits.pauseDay == status.today + 1) "Tomorrow: paused for the day." else null,
        )
        upcoming.showIf(changes.joinToString("\n").ifEmpty { null })
        problems.showIf(report.problems.joinToString("\n\n").ifEmpty { null })

        val today = status.budget.today
        instagram.text = "Instagram Reels: ${Times.watched(today.instagramMs)}"
        tiktok.text = "TikTok: ${Times.watched(today.tiktokMs)}"

        val week = Budget.lastWeek(status.budget)
        chart.set(week, status.limitMs)
        numbers.text = week.joinToString("\n") {
            "${Times.longDay(it.day)}: ${Times.watched(it.totalMs)} (Instagram ${Times.watched(it.instagramMs)}, " +
                "TikTok ${Times.watched(it.tiktokMs)})"
        }
    }
}
