package com.rt265.aphelionprofiles;

import android.app.AlarmManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.util.Log;

import java.util.Calendar;

/** Low-battery / night rules, boot restore, legacy migration and scheduling. */
final class Automation {
    private static final String TAG = "AphelionProfiles";
    static final String PREFS = "profiles";
    static final String K_CHOICE = "choice";
    static final String K_RULE_LOW = "rule_low";
    static final String K_RULE_NIGHT = "rule_night";
    static final String K_GAME_AUTO = "game_auto";
    static final String K_GAME_144 = "game_144";
    static final String K_RULE_STATE = "rule_state";
    static final String K_RULE_PAUSED = "rule_paused";
    static final String K_MIGRATED = "migrated";
    static final String K_HANDOFF = "handoff_done";
    static final int JOB_ID = 4201;
    private static final int NIGHT_ALARM_ID = 4210;

    private Automation() {
    }

    static final class State {
        String choice = "balanced";
        String target = "balanced";
        String reason = "manual";
        String rule = "";
        boolean paused;
        boolean lowRule;
        boolean nightRule;
        boolean gameAuto;
        boolean game144;
        boolean game;
        int battery = -1;
        boolean charging;
    }

    /** Import the legacy oneuiport_kprofile.sh preferences once. */
    static boolean migrateIfNeeded(Context context) {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (p.getBoolean(K_MIGRATED, false)) {
            return false;
        }
        String old = Shell.getProp("persist.sys.oneuix.kprofile");
        int idx = Profiles.index(old);
        if (idx < 0) idx = Profiles.index("balanced");
        boolean low = "1".equals(Shell.getProp("persist.sys.oneuix.kp_rule_low"));
        boolean night = "1".equals(Shell.getProp("persist.sys.oneuix.kp_rule_night"));
        boolean gameAuto = !"0".equals(Shell.getProp("persist.sys.oneuix.kprofile_auto"));
        boolean game144 = "1".equals(Shell.getProp("persist.sys.oneuix.game_144"));
        p.edit()
                .putString(K_CHOICE, Profiles.IDS[idx])
                .putBoolean(K_RULE_LOW, low)
                .putBoolean(K_RULE_NIGHT, night)
                .putBoolean(K_GAME_AUTO, gameAuto)
                .putBoolean(K_GAME_144, game144)
                .putBoolean(K_MIGRATED, true)
                .apply();
        return true;
    }

    static State evaluate(Context context, boolean persist) {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String choice = p.getString(K_CHOICE, "balanced");
        if (Profiles.index(choice) < 0) choice = "balanced";
        boolean lowRule = p.getBoolean(K_RULE_LOW, false);
        boolean nightRule = p.getBoolean(K_RULE_NIGHT, false);
        boolean gameAuto = p.getBoolean(K_GAME_AUTO, true);
        boolean game144 = p.getBoolean(K_GAME_144, false);
        boolean game = gameAuto && GameDetect.isGameFront();

        int pct = -1;
        boolean charging = false;
        Intent b = Live.battery(context);
        if (b != null) {
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level >= 0 && scale > 0) {
                pct = Math.round(level * 100f / scale);
            }
            int plugged = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            charging = plugged != 0
                    || status == BatteryManager.BATTERY_STATUS_CHARGING
                    || status == BatteryManager.BATTERY_STATUS_FULL;
        }
        if (pct < 0) {
            try {
                pct = Integer.parseInt(Live.read("/sys/class/power_supply/battery/capacity"));
            } catch (Throwable ignored) {
                pct = -1;
            }
        }
        if (b == null) {
            String status = Live.read("/sys/class/power_supply/battery/status");
            charging = status.startsWith("Charging") || status.startsWith("Full");
        }

        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        boolean low = lowRule && !charging && pct >= 0 && pct < 20;
        boolean night = nightRule && hour < 7;
        String rule = low ? "low" : (night ? "night" : "");

        String prev = p.getString(K_RULE_STATE, "");
        boolean paused = p.getBoolean(K_RULE_PAUSED, false);
        if (!rule.equals(prev)) {
            paused = false;
            if (persist) {
                p.edit().putString(K_RULE_STATE, rule).putBoolean(K_RULE_PAUSED, false).apply();
            }
        }

        State st = new State();
        st.choice = choice;
        st.lowRule = lowRule;
        st.nightRule = nightRule;
        st.gameAuto = gameAuto;
        st.game144 = game144;
        st.game = game;
        st.battery = pct;
        st.charging = charging;
        st.rule = rule;
        st.paused = !rule.isEmpty() && paused;
        if (game) {
            st.target = "gaming";
            st.reason = "game";
        } else if (!rule.isEmpty() && !paused) {
            st.target = "battery";
            st.reason = rule;
        } else {
            st.target = choice;
            st.reason = st.paused ? "manual" : "manual";
        }
        return st;
    }

    /** User picked a profile by hand; it wins until an active rule ends. */
    static void setChoice(Context context, String mode) {
        if (Profiles.index(mode) < 0) return;
        State st = evaluate(context, false);
        SharedPreferences.Editor e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        e.putString(K_CHOICE, mode);
        if (!st.rule.isEmpty()) {
            e.putBoolean(K_RULE_PAUSED, true);
        }
        e.apply();
    }

    static void setRule(Context context, String key, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(key, enabled).apply();
        if (K_GAME_AUTO.equals(key)) {
            syncGameWatch(context);
        } else if (K_GAME_144.equals(key)) {
            syncGame144(context, enabled);
        } else {
            syncScheduling(context);
        }
    }

    static void syncGameWatch(Context context) {
        Context app = context.getApplicationContext();
        boolean enabled = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(K_GAME_AUTO, true);
        try {
            Intent i = new Intent(app, GameWatchService.class);
            if (enabled) {
                app.startForegroundService(i);
            } else {
                app.stopService(i);
                GameDetect.setGameFront(false);
            }
        } catch (Throwable t) {
            Log.w(TAG, "game watch sync failed (" + enabled + ")", t);
        }
    }

    /** On the OneUI-port ROM, oneuiport_kprofile.sh owns the thermal-aware 144 Hz logic. */
    static void syncGame144(Context context, boolean enabled) {
        if (!Refresh144.hasRomScript()) {
            Log.d(TAG, "game_144 -> " + (enabled ? "1" : "0") + " (direct refresh fallback)");
            triggerCheck(context);
            return;
        }
        final String value = enabled ? "1" : "0";
        Thread t = new Thread(() -> {
            Shell.Result r = Shell.root("setprop persist.sys.oneuix.game_144 " + value + "\necho __KP_OK__\n");
            Log.d(TAG, "game_144 -> " + value + ": "
                    + (r.error != null ? r.error : "rc=" + r.code + " " + r.out));
        }, "kp-game144");
        t.start();
    }

    /** Re-evaluate rules and apply the kernel profile only if it differs or drifted. */
    static void runCheck(Context context) {
        Context app = context.getApplicationContext();
        try {
            migrateIfNeeded(app);
            State st = evaluate(app, true);
            Refresh144.sync(app);
            Profiles.Status s = Profiles.readStatus();
            if (s.available) {
                int idx = Profiles.index(st.target);
                if (idx >= 0 && (s.profileId != idx || s.drift)) {
                    Profiles.ApplyResult r = Profiles.apply(idx, false);
                    Log.d(TAG, "auto check -> " + st.target + " (" + st.reason + "): " + r.message);
                }
            }
            // Never call syncScheduling() here: the periodic JobService itself
            // calls runCheck(), and re-scheduling a running persisted job makes
            // OneUI's JobScheduler re-queue it forever.
        } catch (Throwable t) {
            Log.w(TAG, "auto check failed", t);
        }
    }

    static void triggerCheck(Context context) {
        final Context app = context.getApplicationContext();
        Thread t = new Thread(() -> runCheck(app), "kp-auto");
        t.start();
    }

    /** Restore the saved/effective profile after boot or an app update. */
    static void restore(Context context) {
        Context app = context.getApplicationContext();
        try {
            migrateIfNeeded(app);
            State st = evaluate(app, true);
            Refresh144.sync(app);
            Profiles.Status s = Profiles.readStatus();
            SharedPreferences p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            boolean handoff = p.getBoolean(K_HANDOFF, false);
            if (s.available) {
                int idx = Profiles.index(st.target);
                if (idx >= 0 && (s.profileId != idx || s.drift || !handoff)) {
                    Profiles.ApplyResult r = Profiles.apply(idx, false);
                    Log.d(TAG, "restore -> " + st.target
                            + " (was " + s.profileName + ", drift=" + s.drift + "): " + r.message);
                    if (r.ok) {
                        p.edit().putBoolean(K_HANDOFF, true).apply();
                    }
                }
            }
            syncScheduling(app);
            syncGameWatch(app);
        } catch (Throwable t) {
            Log.w(TAG, "restore failed", t);
        }
    }

    static void syncScheduling(Context context) {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean low = p.getBoolean(K_RULE_LOW, false);
        boolean night = p.getBoolean(K_RULE_NIGHT, false);
        boolean any = low || night;

        try {
            JobScheduler js = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js != null) {
                if (any) {
                    if (js.getPendingJob(JOB_ID) == null) {
                        JobInfo job = new JobInfo.Builder(JOB_ID,
                                new ComponentName(context, AutomationJobService.class))
                                .setPeriodic(15 * 60 * 1000L)
                                .setPersisted(true)
                                .build();
                        js.schedule(job);
                    }
                } else {
                    js.cancel(JOB_ID);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "job schedule failed", t);
        }

        try {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(context, RuleReceiver.class).setAction(RuleReceiver.ACTION_RULE_CHECK);
            android.app.PendingIntent pi = android.app.PendingIntent.getBroadcast(context, NIGHT_ALARM_ID, i,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
            if (!night) {
                am.cancel(pi);
                return;
            }
            Calendar now = Calendar.getInstance();
            Calendar next = (Calendar) now.clone();
            if (now.get(Calendar.HOUR_OF_DAY) < 7) {
                next.set(Calendar.HOUR_OF_DAY, 7);
                next.set(Calendar.MINUTE, 0);
                next.set(Calendar.SECOND, 2);
                next.set(Calendar.MILLISECOND, 0);
            } else {
                next.add(Calendar.DAY_OF_YEAR, 1);
                next.set(Calendar.HOUR_OF_DAY, 0);
                next.set(Calendar.MINUTE, 0);
                next.set(Calendar.SECOND, 2);
                next.set(Calendar.MILLISECOND, 0);
            }
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), pi);
        } catch (Throwable t) {
            Log.w(TAG, "night alarm schedule failed", t);
        }
    }
}
