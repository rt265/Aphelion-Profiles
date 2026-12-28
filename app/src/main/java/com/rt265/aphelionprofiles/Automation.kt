package com.rt265.aphelionprofiles

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.BatteryManager
import android.util.Log
import java.util.Calendar

/** Low-battery / night rules, boot restore, legacy migration and scheduling. */
internal object Automation {
    private const val TAG = "AphelionProfiles"
    const val PREFS = "profiles"
    const val K_CHOICE = "choice"
    const val K_RULE_LOW = "rule_low"
    const val K_RULE_NIGHT = "rule_night"
    const val K_GAME_AUTO = "game_auto"
    const val K_GAME_144 = "game_144"
    const val K_RULE_STATE = "rule_state"
    const val K_RULE_PAUSED = "rule_paused"
    const val K_MIGRATED = "migrated"
    const val K_HANDOFF = "handoff_done"
    const val JOB_ID = 4201
    private const val NIGHT_ALARM_ID = 4210

    data class State(
        val choice: String = "balanced",
        val target: String = "balanced",
        val reason: String = "manual",
        val rule: String = "",
        val paused: Boolean = false,
        val lowRule: Boolean = false,
        val nightRule: Boolean = false,
        val gameAuto: Boolean = true,
        val game144: Boolean = false,
        val game: Boolean = false,
        val battery: Int = -1,
        val charging: Boolean = false,
    )

    /** Import the legacy oneuiport_kprofile.sh preferences once. */
    fun migrateIfNeeded(context: Context): Boolean {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getBoolean(K_MIGRATED, false)) {
            return false
        }
        val old = Shell.getProp("persist.sys.oneuix.kprofile")
        var idx = Profiles.index(old)
        if (idx < 0) idx = Profiles.index("balanced")
        val low = Shell.getProp("persist.sys.oneuix.kp_rule_low") == "1"
        val night = Shell.getProp("persist.sys.oneuix.kp_rule_night") == "1"
        val gameAuto = Shell.getProp("persist.sys.oneuix.kprofile_auto") != "0"
        val game144 = Shell.getProp("persist.sys.oneuix.game_144") == "1"
        p
            .edit()
            .putString(K_CHOICE, Profiles.IDS[idx])
            .putBoolean(K_RULE_LOW, low)
            .putBoolean(K_RULE_NIGHT, night)
            .putBoolean(K_GAME_AUTO, gameAuto)
            .putBoolean(K_GAME_144, game144)
            .putBoolean(K_MIGRATED, true)
            .apply()
        return true
    }

    fun evaluate(
        context: Context,
        persist: Boolean,
    ): State {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var choice = p.getString(K_CHOICE, "balanced") ?: "balanced"
        if (Profiles.index(choice) < 0) choice = "balanced"
        val lowRule = p.getBoolean(K_RULE_LOW, false)
        val nightRule = p.getBoolean(K_RULE_NIGHT, false)
        val gameAuto = p.getBoolean(K_GAME_AUTO, true)
        val game144 = p.getBoolean(K_GAME_144, false)
        val game = gameAuto && GameDetect.isGameFront()

        var pct = -1
        var charging = false
        val b = Live.battery(context)
        if (b != null) {
            val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) {
                pct = Math.round(level * 100f / scale)
            }
            val plugged = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            charging = plugged != 0 ||
                status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        }
        if (pct < 0) {
            pct = Live.read("/sys/class/power_supply/battery/capacity").toIntOrNull() ?: -1
        }
        if (b == null) {
            val status = Live.read("/sys/class/power_supply/battery/status")
            charging = status.startsWith("Charging") || status.startsWith("Full")
        }

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val low = lowRule && !charging && pct >= 0 && pct < 20
        val night = nightRule && hour < 7
        val rule =
            if (low) {
                "low"
            } else if (night) {
                "night"
            } else {
                ""
            }

        val prev = p.getString(K_RULE_STATE, "") ?: ""
        var paused = p.getBoolean(K_RULE_PAUSED, false)
        if (rule != prev) {
            paused = false
            if (persist) {
                p
                    .edit()
                    .putString(K_RULE_STATE, rule)
                    .putBoolean(K_RULE_PAUSED, false)
                    .apply()
            }
        }

        val target: String
        val reason: String
        if (game) {
            target = "gaming"
            reason = "game"
        } else if (rule.isNotEmpty() && !paused) {
            target = "battery"
            reason = rule
        } else {
            target = choice
            reason = "manual"
        }
        return State(
            choice = choice,
            target = target,
            reason = reason,
            rule = rule,
            paused = rule.isNotEmpty() && paused,
            lowRule = lowRule,
            nightRule = nightRule,
            gameAuto = gameAuto,
            game144 = game144,
            game = game,
            battery = pct,
            charging = charging,
        )
    }

    /** User picked a profile by hand; it wins until an active rule ends. */
    fun setChoice(
        context: Context,
        mode: String,
    ) {
        if (Profiles.index(mode) < 0) return
        val st = evaluate(context, false)
        val e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        e.putString(K_CHOICE, mode)
        if (st.rule.isNotEmpty()) {
            e.putBoolean(K_RULE_PAUSED, true)
        }
        e.apply()
    }

    fun setRule(
        context: Context,
        key: String,
        enabled: Boolean,
    ) {
        context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(key, enabled)
            .apply()
        if (key == K_GAME_AUTO) {
            syncGameWatch(context)
        } else if (key == K_GAME_144) {
            syncGame144(context, enabled)
        } else {
            syncScheduling(context)
        }
    }

    fun syncGameWatch(context: Context) {
        val app = context.applicationContext
        val enabled = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(K_GAME_AUTO, true)
        try {
            val i = Intent(app, GameWatchService::class.java)
            if (enabled) {
                app.startForegroundService(i)
            } else {
                app.stopService(i)
                GameDetect.setGameFront(false)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "game watch sync failed ($enabled)", t)
        }
    }

    /** On the OneUI-port ROM, oneuiport_kprofile.sh owns the thermal-aware 144 Hz logic. */
    fun syncGame144(
        context: Context,
        enabled: Boolean,
    ) {
        if (!Refresh144.hasRomScript()) {
            Log.d(TAG, "game_144 -> ${if (enabled) "1" else "0"} (direct refresh fallback)")
            triggerCheck(context)
            return
        }
        val value = if (enabled) "1" else "0"
        Thread({
            val r = Shell.root("setprop persist.sys.oneuix.game_144 $value\necho __KP_OK__\n")
            Log.d(TAG, "game_144 -> $value: " + (r.error ?: "rc=${r.code} ${r.out}"))
        }, "kp-game144").start()
    }

    /** Re-evaluate rules and apply the kernel profile only if it differs or drifted. */
    fun runCheck(context: Context) {
        val app = context.applicationContext
        try {
            migrateIfNeeded(app)
            val st = evaluate(app, true)
            Refresh144.sync(app)
            val s = Profiles.readStatus()
            if (s.available) {
                val idx = Profiles.index(st.target)
                if (idx >= 0 && (s.profileId != idx || s.drift)) {
                    val r = Profiles.apply(app, idx, false)
                    Log.d(TAG, "auto check -> ${st.target} (${st.reason}): ${r.message}")
                }
            }
            // Never call syncScheduling() here: the periodic JobService itself
            // calls runCheck(), and re-scheduling a running persisted job makes
            // OneUI's JobScheduler re-queue it forever.
        } catch (t: Throwable) {
            Log.w(TAG, "auto check failed", t)
        }
    }

    fun triggerCheck(context: Context) {
        val app = context.applicationContext
        Thread({ runCheck(app) }, "kp-auto").start()
    }

    /** Restore the saved/effective profile after boot or an app update. */
    fun restore(context: Context) {
        val app = context.applicationContext
        try {
            migrateIfNeeded(app)
            val st = evaluate(app, true)
            Refresh144.sync(app)
            val s = Profiles.readStatus()
            val p: SharedPreferences = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val handoff = p.getBoolean(K_HANDOFF, false)
            if (s.available) {
                val idx = Profiles.index(st.target)
                if (idx >= 0 && (s.profileId != idx || s.drift || !handoff)) {
                    val r = Profiles.apply(app, idx, false)
                    Log.d(
                        TAG,
                        "restore -> ${st.target} (was ${s.profileName}, drift=${s.drift}): ${r.message}",
                    )
                    if (r.ok) {
                        p.edit().putBoolean(K_HANDOFF, true).apply()
                    }
                }
            }
            syncScheduling(app)
            syncGameWatch(app)
        } catch (t: Throwable) {
            Log.w(TAG, "restore failed", t)
        }
    }

    fun syncScheduling(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val low = p.getBoolean(K_RULE_LOW, false)
        val night = p.getBoolean(K_RULE_NIGHT, false)
        val any = low || night

        try {
            val js = context.getSystemService(JobScheduler::class.java)
            if (js != null) {
                if (any) {
                    if (js.getPendingJob(JOB_ID) == null) {
                        val job =
                            JobInfo
                                .Builder(
                                    JOB_ID,
                                    ComponentName(context, AutomationJobService::class.java),
                                ).setPeriodic(15 * 60 * 1000L)
                                .setPersisted(true)
                                .build()
                        js.schedule(job)
                    }
                } else {
                    js.cancel(JOB_ID)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "job schedule failed", t)
        }

        try {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val i = Intent(context, RuleReceiver::class.java).setAction(RuleReceiver.ACTION_RULE_CHECK)
            val pi =
                PendingIntent.getBroadcast(
                    context,
                    NIGHT_ALARM_ID,
                    i,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            if (!night) {
                am.cancel(pi)
                return
            }
            val now = Calendar.getInstance()
            val next = now.clone() as Calendar
            if (now.get(Calendar.HOUR_OF_DAY) < 7) {
                next.set(Calendar.HOUR_OF_DAY, 7)
                next.set(Calendar.MINUTE, 0)
                next.set(Calendar.SECOND, 2)
                next.set(Calendar.MILLISECOND, 0)
            } else {
                next.add(Calendar.DAY_OF_YEAR, 1)
                next.set(Calendar.HOUR_OF_DAY, 0)
                next.set(Calendar.MINUTE, 0)
                next.set(Calendar.SECOND, 2)
                next.set(Calendar.MILLISECOND, 0)
            }
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, pi)
        } catch (t: Throwable) {
            Log.w(TAG, "night alarm schedule failed", t)
        }
    }
}
