package com.rt265.aphelionprofiles

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restores the saved profile after boot once ROM scripts have finished their boot-time tunables. */
class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val result = goAsync()
        val app = context.applicationContext
        Thread({
            try {
                Automation.restore(app)
            } finally {
                result.finish()
            }
        }, "kp-restore").start()
    }

    companion object {
        const val ACTION_RESTORE = "com.rt265.aphelionprofiles.action.RESTORE"
    }
}
