package com.gahmed.reellimit

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Notifier.ensureChannels(this)
        Watchdog.schedule(this)
    }
}

/** After a reboot or an app update: bring back the permanent notification and the watchdog. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Watchdog.schedule(context)
        WatchService.update(context)
    }
}
