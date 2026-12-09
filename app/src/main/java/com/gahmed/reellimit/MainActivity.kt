package com.gahmed.reellimit

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : ColumnActivity() {

    private lateinit var alertCard: LinearLayout
    private lateinit var alertTitle: TextView
    private lateinit var alertBody: TextView
    private lateinit var alertProblems: TextView
    private lateinit var alertFix: Button
    private var lastAlertBad: Boolean? = null

    private lateinit var pill: StatusPill
    private lateinit var ring: RingView
    private lateinit var upcoming: TextView
    private lateinit var instagramValue: TextView
    private lateinit var tiktokValue: TextView

    private lateinit var toggleNumbers: TextView
    private lateinit var pickedDay: TextView
    private lateinit var chart: WeekChartView
    private lateinit var numbers: TextView

    private lateinit var settingsRow: NavRow

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildColumn()

        mainHeader("Reel Limit") { openSettings() }

        alertCard = tintedCard(R.color.problem_soft, R.color.problem, topDp = 12, padH = 16, padV = 14) {
            alertTitle = cardTitle("", parent = this)
            alertBody = bodyText("", topDp = 4, parent = this)
            alertProblems = captionText("", topDp = 8, parent = this)
            alertFix = primaryButton("Open phone setup", topDp = 12, parent = this) { openSetup() }
        }
        alertCard.visibility = View.GONE

        card(topDp = 12, padH = 18, padV = 18) {
            pill = statusPill()
            addView(
                pill.view,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { gravity = Gravity.CENTER_HORIZONTAL },
            )
            ring = place(RingView(this@MainActivity), topDp = 8, parent = this)
            upcoming = TextView(this@MainActivity).apply {
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(getColor(R.color.accent))
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = roundedRect(getColor(R.color.accent_soft), 999)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                visibility = View.GONE
            }
            addView(
                upcoming,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = dp(4)
                },
            )

            divider(this, marginV = 14)

            val split = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            instagramValue = metricTile(split, R.color.series_instagram, "Instagram Reels")
            split.addView(View(this@MainActivity), LinearLayout.LayoutParams(dp(10), 1))
            tiktokValue = metricTile(split, R.color.series_tiktok, "TikTok")
            place(split, 0, parent = this)
        }

        card(topDp = 12, padH = 18, padV = 18) {
            val header = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            header.addView(
                TextView(this@MainActivity).apply {
                    text = "Last 7 days"
                    textSize = 17f
                    setTextColor(getColor(R.color.ink))
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            toggleNumbers = pillButton("All days") {
                val show = numbers.visibility != View.VISIBLE
                numbers.visibility = if (show) View.VISIBLE else View.GONE
                toggleNumbers.text = if (show) "Hide" else "All days"
            }
            header.addView(toggleNumbers)
            place(header, 0, parent = this)

            pickedDay = captionText("", topDp = 6, parent = this)
            chart = place(WeekChartView(this@MainActivity), topDp = 10, parent = this)
            chart.onPick = {
                val summary = "${Times.longDay(it.day)} · Instagram ${Times.watched(it.instagramMs)} · " +
                    "TikTok ${Times.watched(it.tiktokMs)}"
                if (pickedDay.text.toString() != summary) pickedDay.text = summary
            }
            numbers = captionText("", topDp = 10, parent = this).apply {
                visibility = View.GONE
                setTextColor(getColor(R.color.ink))
                setLineSpacing(0f, 1.4f)
            }
        }

        card(topDp = 12, padH = 16, padV = 10) {
            settingsRow = navRow(R.drawable.ic_settings, "Settings", "Daily limit & timer options", this) {
                openSettings()
            }
            divider(this, marginV = 4)
            navRow(R.drawable.ic_shield, "Phone setup guide", "Permissions & Xiaomi battery tips", this) {
                openSetup()
            }
        }

        if (savedInstanceState == null && !Store.status().limits.setupDone) openSetup()
    }

    override fun onResume() {
        super.onResume()
        WatchService.update(this)
    }

    private fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))

    private fun openSetup() = startActivity(Intent(this, SetupActivity::class.java))

    private fun metricTile(parent: LinearLayout, dotColorRes: Int, label: String): TextView {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedRect(getColor(R.color.surface_subtle), 14)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val labelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val dot = View(this).apply { background = roundedRect(getColor(dotColorRes), 999) }
        labelRow.addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(6) })
        labelRow.addView(
            TextView(this).apply {
                text = label
                textSize = 12.5f
                setTextColor(getColor(R.color.ink_secondary))
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            },
        )
        tile.addView(labelRow)

        val value = TextView(this).apply {
            textSize = 18f
            setTextColor(getColor(R.color.ink))
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            fontFeatureSettings = "tnum"
        }
        tile.addView(
            value,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) },
        )
        parent.addView(tile, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return value
    }

    override fun refresh() {
        val status = Store.status()
        val report = Health.report(this)
        val bad = report.level == Health.Level.BAD
        val needsBanner = bad || !status.limits.setupDone || report.problems.isNotEmpty()

        alertCard.visibility = if (needsBanner) View.VISIBLE else View.GONE
        if (needsBanner) {
            if (lastAlertBad != bad) {
                lastAlertBad = bad
                val bg = getColor(if (bad) R.color.problem_soft else R.color.warn_soft)
                val stroke = getColor(if (bad) R.color.problem else R.color.warn)
                alertCard.background = roundedRect(bg, 20, stroke)
                alertTitle.setTextColor(getColor(if (bad) R.color.problem else R.color.warn))
            }
            alertTitle.text = if (bad) report.title else if (!status.limits.setupDone) "Setup not finished" else "Check settings"
            alertBody.showIf(if (bad || !status.limits.setupDone) report.text else null)
            alertProblems.showIf(report.problems.joinToString("\n\n").ifEmpty { null })
            alertFix.visibility = if (bad || !status.limits.setupDone) View.VISIBLE else View.GONE
        }

        when {
            bad -> pill.update(report.badge, R.color.problem, R.color.problem_soft)
            !status.limits.setupDone -> pill.update(report.badge, R.color.warn, R.color.warn_soft)
            status.paused -> pill.update(report.badge, R.color.ink_secondary, R.color.surface_subtle)
            status.remainingMs <= 0 -> pill.update(report.badge, R.color.problem, R.color.problem_soft)
            report.level == Health.Level.WARN -> pill.update(report.badge, R.color.warn, R.color.warn_soft)
            else -> pill.update(report.badge, R.color.ok, R.color.ok_soft)
        }

        ring.set(
            status.remainingMs,
            status.limitMs,
            when {
                status.paused -> "paused today"
                status.remainingMs <= 0 -> "used up until midnight"
                else -> "left of ${Times.watched(status.limitMs)}"
            },
            paused = status.paused,
        )

        val limits = status.limits
        val changes = listOfNotNull(
            if (limits.pendingMinutes >= 0) "From tomorrow: ${limits.pendingMinutes} min/day" else null,
            if (limits.pauseDay == status.today + 1) "Tomorrow: paused for the day" else null,
        )
        upcoming.showIf(changes.joinToString(" · ").ifEmpty { null })

        val today = status.budget.today
        val igText = Times.watched(today.instagramMs)
        val ttText = Times.watched(today.tiktokMs)
        if (instagramValue.text.toString() != igText) instagramValue.text = igText
        if (tiktokValue.text.toString() != ttText) tiktokValue.text = ttText

        val week = Budget.lastWeek(status.budget)
        chart.set(week, status.limitMs)
        val table = week.joinToString("\n") {
            "${Times.longDay(it.day)}: ${Times.watched(it.totalMs)} " +
                "(IG ${Times.watched(it.instagramMs)}, TT ${Times.watched(it.tiktokMs)})"
        }
        if (numbers.text.toString() != table) numbers.text = table

        val countdownLabel = if (Store.showCountdown) "countdown on" else "countdown off"
        val settingsSub = when {
            status.paused -> "Paused today · $countdownLabel"
            else -> "${limits.minutes} min daily limit · $countdownLabel"
        }
        if (settingsRow.subtitle.text.toString() != settingsSub) settingsRow.subtitle.text = settingsSub
    }
}
