package com.gahmed.reellimit

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * The permanent "18 min left today" notification. Running as a foreground service also stops
 * Xiaomi's battery saver freezing the blocker.
 */
class WatchService : Service() {

    private var listening = false

    private val minuteTick = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh(context)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android requires this straight after the start.
        try {
            startForeground(Notifier.ID_STATUS, Notifier.status(this))
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        running = this
        if (!listening) {
            registerReceiver(minuteTick, IntentFilter(Intent.ACTION_TIME_TICK)) // so midnight's reset shows
            listening = true
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (running === this) running = null
        if (listening) unregisterReceiver(minuteTick)
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var running: WatchService? = null
        private val main = Handler(Looper.getMainLooper())

        /** Starts the notification once the blocker has been set up, or redraws it. */
        fun update(context: Context) {
            if (running != null) {
                refresh(context)
                return
            }
            if (!GuardService.accessGranted(context) && !Store.status().limits.setupDone) return
            try {
                context.startForegroundService(Intent(context, WatchService::class.java))
            } catch (e: Exception) {
                // Not allowed from the background right now; the watchdog tries again later.
            }
        }

        fun refresh(context: Context) {
            main.post {
                val service = running ?: return@post
                try {
                    Notifier.manager(service).notify(Notifier.ID_STATUS, Notifier.status(service))
                } catch (e: Exception) {
                    // The next minute's tick tries again.
                }
            }
        }
    }
}
