package com.gahmed.reellimit

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class SettingsActivity : ColumnActivity() {

    private var chosen = LimitPolicy.DEFAULT_MINUTES
    private lateinit var chosenLabel: TextView
    private val presetChips = LinkedHashMap<Int, TextView>()
    private lateinit var effect: TextView
    private lateinit var save: Button
    private lateinit var pause: Button
    private lateinit var pauseNote: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildColumn()
        val limits = Store.status().limits
        chosen = savedInstanceState?.getInt(KEY_CHOSEN)
            ?: if (limits.pendingMinutes >= 0) limits.pendingMinutes else limits.minutes

        subHeader("Settings")

        card(topDp = 12) {
            cardTitle("Daily limit", parent = this)
            captionText("One shared timer for Instagram Reels and TikTok. Resets at midnight.", topDp = 4, parent = this)

            chosenLabel = TextView(this@SettingsActivity).apply {
                textSize = 30f
                gravity = Gravity.CENTER
                setTextColor(getColor(R.color.ink))
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                fontFeatureSettings = "tnum"
            }
            val stepper = LinearLayout(this@SettingsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(stepButton("−5", -LimitPolicy.STEP_MINUTES), LinearLayout.LayoutParams(dp(56), dp(52)))
                addView(chosenLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(stepButton("+5", LimitPolicy.STEP_MINUTES), LinearLayout.LayoutParams(dp(56), dp(52)))
            }
            place(stepper, 16, parent = this)

            val presetsRow = LinearLayout(this@SettingsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            PRESETS.forEachIndexed { index, minutes ->
                val chip = TextView(this@SettingsActivity).apply {
                    text = "${minutes}m"
                    textSize = 13.5f
                    gravity = Gravity.CENTER
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setPadding(0, dp(9), 0, dp(9))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        chosen = minutes
                        refresh()
                    }
                }
                presetChips[minutes] = chip
                presetsRow.addView(
                    chip,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (index > 0) marginStart = dp(8)
                    },
                )
            }
            place(presetsRow, 14, parent = this)

            effect = captionText("", topDp = 12, parent = this)
            save = primaryButton("Save limit", topDp = 12, parent = this) { saveLimit() }
        }

        card(topDp = 12) {
            cardTitle("Day off", parent = this)
            pauseNote = captionText("", topDp = 4, parent = this)
            pause = secondaryButton("Pause tomorrow", topDp = 12, parent = this) { togglePause() }
        }

        card(topDp = 12) {
            cardTitle("While watching", parent = this)
            styledSwitch(
                title = "Show countdown on screen",
                subtitle = "Small timer pill while watching Reels or TikTok",
                checked = Store.showCountdown,
                parent = this,
            ) { Store.showCountdown = it }
            divider(this, marginV = 8)
            styledSwitch(
                title = "Extra Xiaomi keep-alive",
                subtitle = "Shows a small icon in the top bar so Xiaomi won't freeze the blocker",
                checked = Store.foregroundKeepAlive,
                parent = this,
            ) {
                Store.foregroundKeepAlive = it
                WatchService.update(this@SettingsActivity)
            }
        }

        card(topDp = 12, padH = 16, padV = 14) {
            navRow(
                iconRes = R.drawable.ic_scan,
                title = "Screen check",
                subtitle = "Capture screen layouts if blocking stops working",
                parent = this,
            ) { startActivity(Intent(this@SettingsActivity, ScreenCheckActivity::class.java)) }
            captionText(
                "Saves button positions only — never messages, names, or text.",
                topDp = 6,
                parent = this,
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_CHOSEN, chosen)
    }

    private fun stepButton(label: String, step: Int) = Button(this).apply {
        text = label
        textSize = 16f
        isAllCaps = false
        setTextColor(getColor(R.color.ink))
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        stateListAnimator = null
        background = rippleRoundedRect(getColor(R.color.surface_subtle), 14, getColor(R.color.border))
        setOnClickListener {
            chosen = (chosen + step).coerceIn(0, LimitPolicy.MAX_MINUTES)
            refresh()
        }
    }

    private fun saveLimit() {
        val limits = Store.status().limits
        val wanted = chosen
        val apply = {
            Store.change { state, today -> LimitPolicy.setMinutes(state, wanted, today) }
            WatchService.refresh(this)
            refresh()
        }
        if (!limits.setupDone || wanted >= limits.minutes) {
            apply()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Lower the limit to $wanted minutes?")
            .setMessage("It starts now. You can't raise it again until tomorrow.")
            .setPositiveButton("Lower it") { _, _ -> apply() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun togglePause() {
        val status = Store.status()
        if (status.limits.pauseDay >= 0) {
            Store.change { state, _ -> LimitPolicy.cancelPause(state) }
        } else {
            Store.change { state, today -> LimitPolicy.pauseTomorrow(state, today) }
        }
        WatchService.refresh(this)
        refresh()
    }

    override fun refresh() {
        val status = Store.status()
        val limits = status.limits
        chosenLabel.text = if (chosen == 0) "0 min (none)" else "$chosen min"

        presetChips.forEach { (minutes, chip) ->
            val selected = chosen == minutes
            chip.setTextColor(getColor(if (selected) R.color.accent else R.color.ink_secondary))
            chip.background = rippleRoundedRect(
                fillColor = getColor(if (selected) R.color.accent_soft else R.color.surface_subtle),
                radiusDp = 12,
                strokeColor = getColor(if (selected) R.color.accent else R.color.border),
            )
        }

        val alreadySet =
            if (limits.pendingMinutes >= 0) chosen == limits.pendingMinutes else chosen == limits.minutes
        save.isEnabled = !alreadySet
        effect.text = when {
            alreadySet && limits.pendingMinutes >= 0 ->
                "Today: ${limits.minutes} min. From tomorrow: ${limits.pendingMinutes} min."
            alreadySet -> "This is your limit now."
            !limits.setupDone -> "During setup, changes start straight away."
            chosen < limits.minutes -> "Lower than now, so it starts as soon as you save."
            chosen == limits.minutes -> "Saving keeps today's limit and cancels tomorrow's change."
            else -> "Higher than now, so it starts tomorrow."
        }

        when {
            status.paused -> {
                pauseNote.text = "Today is paused: videos aren't blocked until midnight."
                pause.text = "End the pause now"
            }
            limits.pauseDay >= 0 -> {
                pauseNote.text = "Tomorrow is paused: videos won't be blocked that day."
                pause.text = "Cancel tomorrow's pause"
            }
            else -> {
                pauseNote.text = "A pause lasts one day and can only start tomorrow."
                pause.text = "Pause tomorrow"
            }
        }
    }

    private companion object {
        const val KEY_CHOSEN = "chosen"
        val PRESETS = listOf(15, 30, 45, 60)
    }
}
