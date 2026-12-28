package com.rt265.aphelionprofiles

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class RuleReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val action = intent.action ?: ""
        if (action == ACTION_RULE_CHECK ||
            action == Intent.ACTION_BATTERY_LOW ||
            action == Intent.ACTION_BATTERY_OKAY ||
            action == Intent.ACTION_POWER_CONNECTED ||
            action == Intent.ACTION_POWER_DISCONNECTED
        ) {
            if (action == ACTION_RULE_CHECK) {
                // Re-arm the next 00:00 / 07:00 boundary alarm.
                Automation.syncScheduling(context)
            }
            Automation.triggerCheck(context)
        }
    }

    companion object {
        const val ACTION_RULE_CHECK = "com.rt265.aphelionprofiles.action.RULE_CHECK"
    }
}
