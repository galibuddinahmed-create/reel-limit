package com.gahmed.reellimit

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * The accessibility service. It only receives events from Instagram and TikTok (see
 * res/xml/guard_service.xml) and hands them to [Engine], which works on its own thread.
 */
class GuardService : AccessibilityService() {

    private var engine: Engine? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_TIME_TICK) {
                WatchService.refresh(context)
            } else {
                engine?.poke()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (engine == null) {
            engine = Engine(this)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_TIME_TICK)
            }
            registerReceiver(screenReceiver, filter) // system broadcasts only
        }
        connected = true
        Store.markBlockerStarted()
        Store.missedChecks = 0
        Notifier.clearProblem(this)
        WatchService.update(this)
        engine?.poke()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event != null) engine?.onEvent(event)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        connected = false
        engine?.let {
            it.shutdown()
            try {
                unregisterReceiver(screenReceiver)
            } catch (e: IllegalArgumentException) {
                // Wasn't registered.
            }
        }
        engine = null
        WatchService.update(this)
        if (Store.status().limits.setupDone && !accessGranted(this)) Watchdog.reportSwitchedOff(this)
        super.onDestroy()
    }

    companion object {
        @Volatile
        var connected = false
            private set

        fun accessGranted(context: Context): Boolean {
            val me = ComponentName(context, GuardService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
