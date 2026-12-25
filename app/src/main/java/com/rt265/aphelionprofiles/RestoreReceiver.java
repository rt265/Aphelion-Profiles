package com.rt265.aphelionprofiles;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Restores the saved profile after boot once ROM scripts have finished their boot-time tunables. */
public class RestoreReceiver extends BroadcastReceiver {
    static final String ACTION_RESTORE = "com.rt265.aphelionprofiles.action.RESTORE";

    @Override
    public void onReceive(Context context, Intent intent) {
        final PendingResult result = goAsync();
        final Context app = context.getApplicationContext();
        Thread t = new Thread(() -> {
            try {
                Automation.restore(app);
            } finally {
                result.finish();
            }
        }, "kp-restore");
        t.start();
    }
}
