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
 * Keeps the quiet "18 min left" status notification updated, and optionally runs as a foreground
 * service so Xiaomi's battery saver doesn't freeze the blocker.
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

        /** Starts or updates the status notification once the blocker has been set up. */
        fun update(context: Context) {
            val app = context.applicationContext
            if (!GuardService.accessGranted(app) && !Store.status().limits.setupDone) {
                running?.stopSelf()
                Notifier.clearStatus(app)
                return
            }
            if (!Store.foregroundKeepAlive) {
                running?.let {
                    it.stopForeground(STOP_FOREGROUND_DETACH)
                    it.stopSelf()
                }
                main.post { Notifier.postStatus(app) }
                return
            }
            if (running != null) {
                refresh(app)
                return
            }
            try {
                app.startForegroundService(Intent(app, WatchService::class.java))
            } catch (e: Exception) {
                // Not allowed from the background right now; the watchdog tries again later.
            }
        }

        fun refresh(context: Context) {
            val app = context.applicationContext
            main.post {
                val service = running
                if (service != null) {
                    Notifier.postStatus(service)
                } else if (!Store.foregroundKeepAlive && (GuardService.accessGranted(app) || Store.status().limits.setupDone)) {
                    Notifier.postStatus(app)
                }
            }
        }
    }
}
