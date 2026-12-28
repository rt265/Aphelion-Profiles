package com.rt265.aphelionprofiles

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val app = context.applicationContext
        Log.d("AphelionProfiles", "boot receiver: ${intent.action ?: "?"}")
        val am = app.getSystemService(AlarmManager::class.java)
        if (am != null) {
            // The kernel driver resets to Balanced in late_initcall and the ROM's
            // oneuiport_perf.sh overrides some sysctls at boot_completed; re-apply
            // again later as a backup in case the immediate pass races those scripts.
            val delays = longArrayOf(12_000L, 45_000L)
            for (i in delays.indices) {
                val ri = Intent(app, RestoreReceiver::class.java).setAction(RestoreReceiver.ACTION_RESTORE)
                val pi =
                    PendingIntent.getBroadcast(
                        app,
                        200 + i,
                        ri,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                try {
                    am.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        System.currentTimeMillis() + delays[i],
                        pi,
                    )
                } catch (_: Throwable) {
                }
            }
        }
        // Do not rely on the alarm alone: some ROMs defer background alarm
        // broadcasts until the app is opened. Apply directly as well, then
        // finish the pending broadcast.
        val result = goAsync()
        Thread({
            try {
                Automation.restore(app)
            } finally {
                result.finish()
            }
        }, "kp-boot-restore").start()
    }
}
