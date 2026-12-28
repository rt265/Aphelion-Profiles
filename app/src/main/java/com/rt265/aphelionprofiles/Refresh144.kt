package com.rt265.aphelionprofiles

import android.content.Context
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.util.Log
import android.view.Display
import java.io.File
import java.util.Locale

/**
 * 144 Hz helper. On the OneUI-port ROM, oneuiport_kprofile.sh owns the
 * thermal-aware apply/restore via persist.sys.oneuix.game_144. On other ROMs
 * the app saves the user's peak/min refresh settings and applies the panel's
 * maximum refresh rate itself while a game is in front.
 */
internal object Refresh144 {
    private const val TAG = "AphelionProfiles"
    private const val K_SAVED_PEAK = "saved_peak_refresh"
    private const val K_SAVED_MIN = "saved_min_refresh"
    private const val K_SAVED_VALID = "saved_refresh_valid"

    fun hasRomScript(): Boolean = try {
        File("/system/bin/oneuiport_kprofile.sh").exists()
    } catch (_: Throwable) {
        false
    }

    fun sync(context: Context) {
        if (hasRomScript()) return
        val app = context.applicationContext
        val p = app.getSharedPreferences(Automation.PREFS, Context.MODE_PRIVATE)
        val game144 = p.getBoolean(Automation.K_GAME_144, false)
        val want = game144 && GameDetect.isGameFront()
        val saved = p.getBoolean(K_SAVED_VALID, false)
        try {
            if (want && !saved) {
                val peak = Settings.System.getString(app.contentResolver, "peak_refresh_rate")
                val min = Settings.System.getString(app.contentResolver, "min_refresh_rate")
                p
                    .edit()
                    .putString(K_SAVED_PEAK, peak ?: "")
                    .putString(K_SAVED_MIN, min ?: "")
                    .putBoolean(K_SAVED_VALID, true)
                    .apply()
                val hz = maxRefreshRate(app)
                val script =
                    "settings put system peak_refresh_rate $hz\n" +
                        "settings put system min_refresh_rate $hz\n" +
                        "echo __KP_OK__\n"
                val r = Shell.root(script)
                Log.d(TAG, "direct refresh -> $hz: " + (r.error ?: "rc=${r.code} ${r.out}"))
            } else if (!want && saved) {
                val peak = p.getString(K_SAVED_PEAK, "")
                val min = p.getString(K_SAVED_MIN, "")
                val script =
                    buildString {
                        appendRestore(this, "peak_refresh_rate", peak)
                        appendRestore(this, "min_refresh_rate", min)
                        append("echo __KP_OK__\n")
                    }
                val r = Shell.root(script)
                Log.d(TAG, "direct refresh restore: " + (r.error ?: "rc=${r.code} ${r.out}"))
                p.edit().putBoolean(K_SAVED_VALID, false).apply()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "direct refresh sync failed", t)
        }
    }

    private fun appendRestore(
        sb: StringBuilder,
        key: String,
        value: String?,
    ) {
        val v = value?.trim() ?: ""
        if (v.matches(Regex("[0-9.]+"))) {
            sb.append("settings put system $key $v\n")
        } else {
            sb.append("settings delete system $key\n")
        }
    }

    private fun maxRefreshRate(app: Context): String {
        var max = 0f
        try {
            val dm = app.getSystemService(DisplayManager::class.java)
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            if (display != null) {
                for (mode in display.supportedModes) {
                    if (mode.refreshRate > max) max = mode.refreshRate
                }
            }
        } catch (_: Throwable) {
        }
        if (max <= 0f) max = 144f
        return String.format(Locale.US, "%.1f", max)
    }
}
