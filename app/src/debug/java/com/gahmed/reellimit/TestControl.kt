package com.gahmed.reellimit

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Debug builds only: lets the emulator test set the timer. Only adb can send to it. */
class TestControl : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getStringExtra("cmd")) {
            "short_test" -> Store.change { state, _ -> LimitPolicy.setShortTest(state, true) }
            "long_limit" -> Store.change { state, _ -> LimitPolicy.setShortTest(state, false) }
            "reset" -> Store.resetDuringSetup()
            "use" -> {
                Store.addWatched(Target.TIKTOK, intent.getStringExtra("ms")?.toLong() ?: 0)
                Store.flush()
            }
            "finish" -> Store.finishSetup()
            "record" -> ScreenRecorder.start(context)
        }
        val status = Store.status()
        Log.d("ReelLimit", "state used=${status.budget.today.totalMs} left=${status.remainingMs} connected=${GuardService.connected}")
    }
}
