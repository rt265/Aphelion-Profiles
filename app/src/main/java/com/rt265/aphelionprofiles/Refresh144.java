package com.rt265.aphelionprofiles;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;

import java.util.Locale;

/**
 * 144 Hz helper. On the OneUI-port ROM, oneuiport_kprofile.sh owns the
 * thermal-aware apply/restore via persist.sys.oneuix.game_144. On other ROMs
 * the app saves the user's peak/min refresh settings and applies the panel's
 * maximum refresh rate itself while a game is in front.
 */
final class Refresh144 {
    private static final String TAG = "AphelionProfiles";
    private static final String K_SAVED_PEAK = "saved_peak_refresh";
    private static final String K_SAVED_MIN = "saved_min_refresh";
    private static final String K_SAVED_VALID = "saved_refresh_valid";

    private Refresh144() {
    }

    static boolean hasRomScript() {
        try {
            return new java.io.File("/system/bin/oneuiport_kprofile.sh").exists();
        } catch (Throwable t) {
            return false;
        }
    }

    static void sync(Context context) {
        if (hasRomScript()) return;
        Context app = context.getApplicationContext();
        SharedPreferences p = app.getSharedPreferences(Automation.PREFS, Context.MODE_PRIVATE);
        boolean game144 = p.getBoolean(Automation.K_GAME_144, false);
        boolean want = game144 && GameDetect.isGameFront();
        boolean saved = p.getBoolean(K_SAVED_VALID, false);
        try {
            if (want && !saved) {
                String peak = Settings.System.getString(app.getContentResolver(), "peak_refresh_rate");
                String min = Settings.System.getString(app.getContentResolver(), "min_refresh_rate");
                p.edit()
                        .putString(K_SAVED_PEAK, peak == null ? "" : peak)
                        .putString(K_SAVED_MIN, min == null ? "" : min)
                        .putBoolean(K_SAVED_VALID, true)
                        .apply();
                String hz = maxRefreshRate(app);
                String script = "settings put system peak_refresh_rate " + hz + "\n"
                        + "settings put system min_refresh_rate " + hz + "\n"
                        + "echo __KP_OK__\n";
                Shell.Result r = Shell.root(script);
                Log.d(TAG, "direct refresh -> " + hz + ": "
                        + (r.error != null ? r.error : "rc=" + r.code + " " + r.out));
            } else if (!want && saved) {
                String peak = p.getString(K_SAVED_PEAK, "");
                String min = p.getString(K_SAVED_MIN, "");
                StringBuilder script = new StringBuilder();
                appendRestore(script, "peak_refresh_rate", peak);
                appendRestore(script, "min_refresh_rate", min);
                script.append("echo __KP_OK__\n");
                Shell.Result r = Shell.root(script.toString());
                Log.d(TAG, "direct refresh restore: "
                        + (r.error != null ? r.error : "rc=" + r.code + " " + r.out));
                p.edit().putBoolean(K_SAVED_VALID, false).apply();
            }
        } catch (Throwable t) {
            Log.w(TAG, "direct refresh sync failed", t);
        }
    }

    private static void appendRestore(StringBuilder sb, String key, String value) {
        String v = value == null ? "" : value.trim();
        if (v.matches("[0-9.]+")) {
            sb.append("settings put system ").append(key).append(" ").append(v).append("\n");
        } else {
            sb.append("settings delete system ").append(key).append("\n");
        }
    }

    private static String maxRefreshRate(Context app) {
        float max = 0f;
        try {
            DisplayManager dm = app.getSystemService(DisplayManager.class);
            Display d = dm == null ? null : dm.getDisplay(Display.DEFAULT_DISPLAY);
            if (d != null) {
                for (Display.Mode mode : d.getSupportedModes()) {
                    if (mode.getRefreshRate() > max) max = mode.getRefreshRate();
                }
            }
        } catch (Throwable ignored) {
        }
        if (max <= 0f) max = 144f;
        return String.format(Locale.US, "%.1f", max);
    }
}
