package com.rt265.aphelionprofiles;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        Log.d("AphelionProfiles", "boot receiver: " + (intent == null ? "?" : intent.getAction()));
        AlarmManager am = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            // The kernel driver resets to Balanced in late_initcall and the ROM's
            // oneuiport_perf.sh overrides some sysctls at boot_completed; re-apply
            // again later as a backup in case the immediate pass races those scripts.
            long[] delays = {12000L, 45000L};
            for (int i = 0; i < delays.length; i++) {
                Intent ri = new Intent(app, RestoreReceiver.class).setAction(RestoreReceiver.ACTION_RESTORE);
                PendingIntent pi = PendingIntent.getBroadcast(app, 200 + i, ri,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                try {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                            System.currentTimeMillis() + delays[i], pi);
                } catch (Throwable ignored) {
                }
            }
        }
        // Do not rely on the alarm alone: some ROMs defer background alarm
        // broadcasts until the app is opened. Apply directly as well, then
        // finish the pending broadcast.
        final PendingResult result = goAsync();
        Thread t = new Thread(() -> {
            try {
                Automation.restore(app);
            } finally {
                result.finish();
            }
        }, "kp-boot-restore");
        t.start();
    }
}
