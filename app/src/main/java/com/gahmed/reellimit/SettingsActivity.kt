package com.gahmed.reellimit

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class SettingsActivity : ColumnActivity() {

    private var chosen = LimitPolicy.DEFAULT_MINUTES
    private lateinit var chosenLabel: TextView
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

        title("Settings")
        section("Daily limit")
        note("One timer for Instagram Reels and TikTok together. It resets at midnight.")

        chosenLabel = TextView(this).apply {
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(getColor(R.color.ink))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(stepButton("− 5", -LimitPolicy.STEP_MINUTES), LinearLayout.LayoutParams(dp(88), dp(56)))
            addView(chosenLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(stepButton("+ 5", LimitPolicy.STEP_MINUTES), LinearLayout.LayoutParams(dp(88), dp(56)))
        }
        place(row, 10)
        effect = note()
        save = button("Save the new limit") { saveLimit() }

        section("Day off")
        pauseNote = note()
        pause = button("Pause tomorrow") { togglePause() }

        section("While watching")
        switchRow("Show the countdown on screen", Store.showCountdown) { Store.showCountdown = it }

        section("If blocking stops working")
        note(
            "Instagram and TikTok sometimes change their screens in an update. Screen check saves the layout of " +
                "those screens, without any text, so Claude can fix it."
        )
        button("Screen check") { startActivity(Intent(this, ScreenCheckActivity::class.java)) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_CHOSEN, chosen)
    }

    private fun stepButton(label: String, step: Int) = Button(this).apply {
        text = label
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
    }
}
