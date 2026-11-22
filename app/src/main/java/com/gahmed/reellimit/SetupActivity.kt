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
import android.view.View
import android.widget.Button
import android.widget.Switch
import android.widget.TextView

/** First-launch checklist, with the one-time test mode at the end. */
class SetupActivity : ColumnActivity() {

    private val refreshers = mutableListOf<() -> Unit>()
    private var testViews = listOf<View>()
    private lateinit var shortTest: Switch
    private lateinit var finishButton: Button

    private val isXiaomi: Boolean
        get() = listOf(Build.MANUFACTURER, Build.BRAND).any {
            it.lowercase() in setOf("xiaomi", "redmi", "poco")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildColumn()

        title("Phone setup")
        body("Do each step once, from the top. You can come back here any time from “Phone setup guide”.")

        var n = 1
        step(n++, "Allow notifications", "Shows your time left, and warns you if the blocker stops.",
            { Notifier.notificationsAllowed(this) },
            "Allow notifications" to { requestNotifications() })

        step(n++, "Switch on Accessibility",
            "This is how Reel Limit tells Reels from messages.\n\n" +
                "Tap “Switch on”, then open “Downloaded apps” (or “Installed services”), tap “Reel Limit”, switch " +
                "it on and confirm. Xiaomi makes you wait 10 seconds before you can confirm.\n\n" +
                "If it says “Restricted setting”: tap “Open App info” below, tap ⋮ in the top-right corner, choose " +
                "“Allow restricted settings”, then try again. The ⋮ choice only appears after you've seen that message.",
            { GuardService.accessGranted(this) && GuardService.connected },
            "Switch on" to { explainThenOpenAccessibility() },
            "Open App info" to { openAppDetails() })

        step(n++, "Turn off battery optimisation", "Tap the button, then choose “Allow”.",
            { ignoringBatteryOptimizations() },
            "Turn off optimisation" to { requestBatteryExemption() })

        if (isXiaomi) {
            step(n++, "Turn on Autostart",
                "Switch on Reel Limit. Without it, Xiaomi can leave the blocker off after a restart.",
                null,
                "Open Autostart" to { openXiaomiAutostart() })
            step(n++, "Battery saver: No restrictions",
                "On the App info screen tap “Battery saver” (or “Battery”) and choose “No restrictions”.",
                null,
                "Open App info" to { openAppDetails() })
            step(n++, "Lock Reel Limit in Recents",
                "Open your recent apps, press and hold the Reel Limit card (or swipe it down) and tap the lock 🔒.",
                null)
        }

        step(n++, "Check your banking apps",
            "Some banking apps refuse to open while a downloaded app has Accessibility switched on. Open yours now. " +
                "If one refuses, you'll have to choose between it and Reel Limit.",
            null)

        val lite = LITE_APPS.filter { installedVersion(it.first) != null }.joinToString(" and ") { it.second }
        if (lite.isNotEmpty()) {
            step(n++, "Remove $lite",
                "Reel Limit can't watch the Lite apps, so they'd be a way round your limit.",
                null)
        }

        val testTitle = section("$n. Test it")
        val testText = note(
            "Switch on the 1-minute test, then:\n" +
                "• watch Reels: a countdown shows, and after a minute you land in your messages\n" +
                "• open TikTok: you land in your Inbox\n" +
                "• open a chat in both: nothing is blocked\n" +
                "• play a video a friend sent: it plays, and swiping on sends you back\n\n" +
                "This test mode works today only, until you tap Finish. After that, a higher limit always waits " +
                "until tomorrow."
        )
        shortTest = switchRow("1-minute test limit", Store.status().limits.shortTest) { on ->
            Store.change { state, _ -> LimitPolicy.setShortTest(state, on) }
            WatchService.refresh(this)
        }
        val reset = button("Reset the test timer") {
            Store.resetDuringSetup()
            WatchService.refresh(this)
            toast("Timer reset.")
        }
        finishButton = button("Finish setup", 16) { confirmFinish() }
        testViews = listOf(testTitle, testText, shortTest, reset)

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
        testViews.forEach { it.visibility = if (done) View.GONE else View.VISIBLE }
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
            toast("Already on ✓")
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
        val titleView: TextView = section("").apply { setTypeface(typeface, Typeface.BOLD) }
        note(text)
        for ((label, action) in buttons) button(label) { action() }
        val refresh: () -> Unit = {
            val mark = when (isDone?.invoke()) {
                true -> "✅ "
                false -> "⬜ "
                null -> ""
            }
            titleView.text = "$mark$number. $title"
        }
        refresh()
        refreshers += refresh
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
        WatchService.update(this)
    }

    private fun requestNotifications() {
        if (Notifier.notificationsAllowed(this)) {
            toast("Already allowed ✓")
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
            toast("Already done ✓")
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
