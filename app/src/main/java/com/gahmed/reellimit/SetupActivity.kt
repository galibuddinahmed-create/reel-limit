package com.gahmed.reellimit

import android.Manifest
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/** First-launch checklist, with the one-time test mode at the end. */
class SetupActivity : ColumnActivity() {

    private val refreshers = mutableListOf<() -> Unit>()
    private lateinit var testCard: LinearLayout
    private lateinit var shortTest: Switch
    private lateinit var finishButton: Button

    private val isXiaomi: Boolean
        get() = listOf(Build.MANUFACTURER, Build.BRAND).any {
            it.lowercase() in setOf("xiaomi", "redmi", "poco")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildColumn()

        subHeader("Phone setup")
        captionText(
            "Do each step once, from the top. You can come back here any time from “Phone setup guide”.",
            topDp = 6,
        )

        var n = 1
        step(
            n++,
            "Allow notifications",
            "Keeps the blocker running quietly in the background, and warns you if it stops.",
            { Notifier.notificationsAllowed(this) },
            "Allow notifications" to { requestNotifications() },
        )

        step(
            n++,
            "Switch on Accessibility",
            "This is how Reel Limit tells Reels from messages.\n\n" +
                "Tap “Switch on”, then open “Downloaded apps” (or “Installed services”), tap “Reel Limit”, switch " +
                "it on and confirm. Xiaomi makes you wait 10 seconds before you can confirm.\n\n" +
                "If it says “Restricted setting”: tap “Open App info” below, tap ⋮ in the top-right corner, choose " +
                "“Allow restricted settings”, then try again. The ⋮ choice only appears after you've seen that message.",
            { GuardService.accessGranted(this) && GuardService.connected },
            "Switch on" to { explainThenOpenAccessibility() },
            "Open App info" to { openAppDetails() },
        )

        step(
            n++,
            "Turn off battery optimisation",
            "Tap the button, then choose “Allow”.",
            { ignoringBatteryOptimizations() },
            "Turn off optimisation" to { requestBatteryExemption() },
        )

        if (isXiaomi) {
            step(
                n++,
                "Turn on Autostart",
                "Switch on Reel Limit. Without it, Xiaomi can leave the blocker off after a restart.",
                null,
                "Open Autostart" to { openXiaomiAutostart() },
            )
            step(
                n++,
                "Battery saver: No restrictions",
                "On the App info screen tap “Battery saver” (or “Battery”) and choose “No restrictions”.",
                null,
                "Open App info" to { openAppDetails() },
            )
            step(
                n++,
                "Lock Reel Limit in Recents",
                "Open your recent apps, press and hold the Reel Limit card (or swipe it down) and tap the lock icon.",
                null,
            )
        }

        step(
            n++,
            "Check your banking apps",
            "Some banking apps refuse to open while a downloaded app has Accessibility switched on. Open yours now. " +
                "If one refuses, you'll have to choose between it and Reel Limit.",
            null,
        )

        val lite = LITE_APPS.filter { installedVersion(it.first) != null }.joinToString(" and ") { it.second }
        if (lite.isNotEmpty()) {
            step(
                n++,
                "Remove $lite",
                "Reel Limit can't watch the Lite apps, so they'd be a way round your limit.",
                null,
            )
        }

        testCard = card(topDp = 12) {
            cardTitle("$n. Test it", parent = this)
            captionText(
                "Switch on the 1-minute test, then:\n" +
                    "• watch Reels: a countdown shows, and after a minute you land in your messages\n" +
                    "• open TikTok: you land in your Inbox\n" +
                    "• open a chat in both: nothing is blocked\n" +
                    "• play a video a friend sent: it plays, and swiping on sends you back\n\n" +
                    "This test mode works today only, until you tap Finish. After that, a higher limit always waits " +
                    "until tomorrow.",
                topDp = 6,
                parent = this,
            )
            shortTest = styledSwitch("1-minute test limit", null, Store.status().limits.shortTest, this) { on ->
                Store.change { state, _ -> LimitPolicy.setShortTest(state, on) }
                WatchService.refresh(this@SetupActivity)
            }
            secondaryButton("Reset the test timer", topDp = 10, parent = this) {
                Store.resetDuringSetup()
                WatchService.refresh(this@SetupActivity)
                toast("Timer reset.")
            }
        }
        finishButton = primaryButton("Finish setup", topDp = 16) { confirmFinish() }

        // Android 13+: ask for notification permission straight away the first time.
        if (Build.VERSION.SDK_INT >= 33 && !Store.notificationPermissionAsked &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Store.notificationPermissionAsked = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        WatchService.update(this)
    }

    override fun refresh() {
        refreshers.forEach { it() }
        val done = Store.status().limits.setupDone
        testCard.visibility = if (done) View.GONE else View.VISIBLE
        finishButton.text = if (done) "Done" else "Finish setup"
    }

    private fun confirmFinish() {
        val status = Store.status()
        if (status.limits.setupDone) {
            finish()
            return
        }
        if (!GuardService.accessGranted(this)) {
            toast("Switch on Accessibility first (step 2).")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Finish setup?")
            .setMessage(
                "Your limit will be ${status.limits.minutes} minutes a day. Today's timer starts fresh, and test " +
                    "mode closes for good."
            )
            .setPositiveButton("Finish") { _, _ ->
                Store.finishSetup()
                WatchService.update(this)
                finish()
            }
            .setNegativeButton("Keep testing", null)
            .show()
    }

    private fun explainThenOpenAccessibility() {
        if (GuardService.accessGranted(this) && GuardService.connected) {
            toast("Already on")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("What Reel Limit can see")
            .setMessage(
                "Accessibility lets an app read the screen and press buttons.\n\n" +
                    "Reel Limit uses it on Instagram and TikTok only: to tell which kind of screen is open, and to " +
                    "press Messages, Inbox or Back when your time is up. For any other app it only checks the app's " +
                    "name.\n\nIt never saves your messages or any text from the screen. It has no internet " +
                    "permission, so it can't send anything anywhere."
            )
            .setPositiveButton("Open Accessibility") { _, _ ->
                if (!tryStart(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) {
                    toast("Couldn't open it directly. In Settings, search for “Accessibility”.")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun step(
        number: Int,
        title: String,
        text: String,
        isDone: (() -> Boolean)?,
        vararg buttons: Pair<String, () -> Unit>,
    ) {
        lateinit var badge: FrameLayout
        lateinit var badgeNumber: TextView
        lateinit var badgeCheck: ImageView
        var badgePill: StatusPill? = null
        var firstButton: Button? = null

        card(topDp = 12) {
            val header = LinearLayout(this@SetupActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            badgeNumber = TextView(this@SetupActivity).apply {
                this.text = number.toString()
                textSize = 13f
                gravity = Gravity.CENTER
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            }
            badgeCheck = ImageView(this@SetupActivity).apply {
                setImageResource(R.drawable.ic_check)
                setColorFilter(getColor(R.color.background))
                visibility = View.GONE
            }
            badge = FrameLayout(this@SetupActivity).apply {
                addView(badgeNumber, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ))
                addView(badgeCheck, FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER))
            }
            header.addView(badge, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(12) })
            header.addView(
                TextView(this@SetupActivity).apply {
                    this.text = title
                    textSize = 16f
                    setTextColor(getColor(R.color.ink))
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) },
            )
            if (isDone != null) {
                badgePill = statusPill()
                header.addView(badgePill!!.view)
            }
            place(header, 0, parent = this)

            captionText(text, topDp = 10, parent = this)

            buttons.forEachIndexed { index, (label, action) ->
                val btn = if (index == 0) {
                    primaryButton(label, topDp = 12, parent = this) { action() }.also { firstButton = it }
                } else {
                    secondaryButton(label, topDp = 8, parent = this) { action() }
                }
                btn.tag = label
            }
        }

        var lastState: Boolean? = null
        var initialized = false
        val updateState: () -> Unit = {
            val done = isDone?.invoke()
            if (!initialized || done != lastState) {
                initialized = true
                lastState = done
                when (done) {
                    true -> {
                        badge.background = roundedRect(getColor(R.color.ok), 999)
                        badgeNumber.visibility = View.GONE
                        badgeCheck.visibility = View.VISIBLE
                        badgePill?.update("Done", R.color.ok, R.color.ok_soft)
                        firstButton?.apply {
                            setTextColor(getColor(R.color.ink))
                            background = rippleRoundedRect(
                                getColor(R.color.surface_subtle), 14, getColor(R.color.border),
                            )
                        }
                    }
                    false -> {
                        badge.background = roundedRect(getColor(R.color.accent_soft), 999)
                        badgeNumber.visibility = View.VISIBLE
                        badgeNumber.setTextColor(getColor(R.color.accent))
                        badgeCheck.visibility = View.GONE
                        badgePill?.update("To do", R.color.warn, R.color.warn_soft)
                        firstButton?.apply {
                            setTextColor(getColor(R.color.on_accent))
                            background = rippleRoundedRect(getColor(R.color.accent_fill), 14)
                        }
                    }
                    null -> {
                        badge.background = roundedRect(getColor(R.color.surface_subtle), 999)
                        badgeNumber.visibility = View.VISIBLE
                        badgeNumber.setTextColor(getColor(R.color.ink_secondary))
                        badgeCheck.visibility = View.GONE
                    }
                }
            }
        }
        updateState()
        refreshers += updateState
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
        WatchService.update(this)
    }

    private fun requestNotifications() {
        if (Notifier.notificationsAllowed(this)) {
            toast("Already allowed")
            return
        }
        tryStart(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        )
    }

    private fun ignoringBatteryOptimizations(): Boolean =
        systemService<PowerManager>().isIgnoringBatteryOptimizations(packageName)

    private fun requestBatteryExemption() {
        if (ignoringBatteryOptimizations()) {
            toast("Already done")
            return
        }
        val ask = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
        if (!tryStart(ask)) tryStart(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    private fun openXiaomiAutostart() {
        val candidates = listOf(
            Intent().setComponent(
                ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
            ),
            Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
        )
        if (candidates.none { tryStart(it) }) {
            toast("Couldn't open Autostart directly. On the App info screen, look for “Autostart”.")
            openAppDetails()
        }
    }

    private fun openAppDetails() {
        tryStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private companion object {
        const val REQUEST_NOTIFICATIONS = 1
        val LITE_APPS = listOf("com.instagram.lite" to "Instagram Lite", "com.zhiliaoapp.musically.go" to "TikTok Lite")
    }
}
