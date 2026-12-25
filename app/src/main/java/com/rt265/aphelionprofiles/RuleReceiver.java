package com.rt265.aphelionprofiles;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class RuleReceiver extends BroadcastReceiver {
    static final String ACTION_RULE_CHECK = "com.rt265.aphelionprofiles.action.RULE_CHECK";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent != null && intent.getAction() != null ? intent.getAction() : "";
        if (ACTION_RULE_CHECK.equals(action)
                || Intent.ACTION_BATTERY_LOW.equals(action)
                || Intent.ACTION_BATTERY_OKAY.equals(action)
                || Intent.ACTION_POWER_CONNECTED.equals(action)
                || Intent.ACTION_POWER_DISCONNECTED.equals(action)) {
            if (ACTION_RULE_CHECK.equals(action)) {
                // Re-arm the next 00:00 / 07:00 boundary alarm.
                Automation.syncScheduling(context);
            }
            Automation.triggerCheck(context);
        }
    }
}
