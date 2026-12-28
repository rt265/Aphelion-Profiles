package com.rt265.aphelionprofiles

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Locale

/** Access to Aphelion kernel native profiles: /sys/kernel/aphelion_profile/{mode,status}. */
internal object Profiles {
    const val DIR = "/sys/kernel/aphelion_profile"
    const val MODE = "$DIR/mode"
    const val STATUS = "$DIR/status"

    val IDS = listOf("battery", "balanced", "performance", "gaming")
    private val NAME_RES =
        intArrayOf(
            R.string.profile_battery,
            R.string.profile_balanced,
            R.string.profile_performance,
            R.string.profile_gaming,
        )

    fun nameRes(idx: Int): Int = NAME_RES[idx]

    // Values from kernel/aphelion_profile.c profile_table[].
    val PELT = listOf(1, 2, 4, 4)
    val VFS = listOf(80, 50, 35, 25)
    val VMSTAT = listOf(30, 20, 20, 20)
    val DIRTY = listOf(3000, 1500, 500, 500)
    val MARGINS = listOf("10 / 15 / 18 %", "15 / 20 / 23 %", "20 / 23 / 25 %", "25 / 25 / 25 %")
    val DCS = listOf("ON", "ON", "OFF", "OFF")

    // Legacy ROM (oneuiport_kprofile.sh) property mapping; Gaming maps to Performance.
    val LEGACY_PROP = listOf("battery", "balanced", "performance", "performance")

    fun index(id: String?): Int {
        if (id != null) {
            for (i in IDS.indices) {
                if (IDS[i] == id) {
                    return i
                }
            }
        }
        return -1
    }

    fun halfLife(mult: Int): String = when (mult) {
        1 -> "32 ms"
        2 -> "16 ms"
        4 -> "8 ms"
        else -> "?"
    }

    fun seconds(centisec: Int): String {
        if (centisec % 100 == 0) {
            return "${centisec / 100} s"
        }
        return String.format(Locale.US, "%.2f s", centisec / 100.0f)
    }

    fun readText(path: String): String {
        try {
            FileInputStream(path).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(1024)
                while (out.size() < 8192) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
                return String(out.toByteArray(), StandardCharsets.UTF_8).trim()
            }
        } catch (_: IOException) {
            return ""
        } catch (_: SecurityException) {
            return ""
        }
    }

    data class Status(
        val available: Boolean = false,
        val profileName: String = "",
        val profileId: Int = -1,
        val peltMult: Int = -1,
        val peltRc: Int = -1,
        val vfs: Int = -1,
        val vmstat: Int = -1,
        val dirty: Int = -1,
        val drift: Boolean = false,
        val modeLine: String = "",
    )

    fun readStatus(): Status {
        val modeLine = readText(MODE)
        val text = readText(STATUS)
        if (modeLine.isEmpty() && text.isEmpty()) {
            return Status()
        }
        var profileName = ""
        var profileId = -1
        var peltMult = -1
        var peltRc = -1
        var vfs = -1
        var vmstat = -1
        var dirty = -1
        for (raw in text.split("\n")) {
            val line = raw.trim()
            if (line.startsWith("profile=")) {
                val rest = line.substring("profile=".length).trim()
                val sp = rest.indexOf(' ')
                if (sp > 0) {
                    profileName = rest.substring(0, sp).trim()
                    val paren = rest.substring(sp)
                    val l = paren.indexOf('(')
                    val r = paren.indexOf(')')
                    if (l >= 0 && r > l) {
                        val id = parseInt(paren.substring(l + 1, r))
                        if (id != null) {
                            profileId = id
                        }
                    }
                } else if (rest.isNotEmpty()) {
                    profileName = rest
                }
                if (profileId < 0) {
                    profileId = index(profileName)
                }
            } else if (line.startsWith("pelt_mult=")) {
                val parts = line.split(Regex("\\s+"))
                val m = parseInt(valueOf(parts.firstOrNull() ?: ""))
                val rc = if (parts.size > 1) parseInt(valueOf(parts[1])) else null
                if (m != null) peltMult = m
                if (rc != null) peltRc = rc
            } else if (line.startsWith("vfs_cache_pressure=")) {
                val v = parseInt(valueOf(line))
                if (v != null) vfs = v
            } else if (line.startsWith("vmstat_interval_s=")) {
                val v = parseInt(valueOf(line))
                if (v != null) vmstat = v
            } else if (line.startsWith("dirty_writeback_cs=")) {
                val v = parseInt(valueOf(line))
                if (v != null) dirty = v
            }
        }
        // Fall back to the bracketed name in mode.
        if (profileId < 0 && modeLine.isNotEmpty()) {
            val l = modeLine.indexOf('[')
            val r = modeLine.indexOf(']')
            if (l >= 0 && r > l) {
                profileId = index(modeLine.substring(l + 1, r).trim())
            }
        }
        val available = profileId >= 0
        var drift = false
        if (available) {
            if (peltMult >= 0 && peltMult != PELT[profileId]) drift = true
            if (peltRc >= 0 && peltRc != 0) drift = true
            if (vfs >= 0 && vfs != VFS[profileId]) drift = true
            if (vmstat >= 0 && vmstat != VMSTAT[profileId]) drift = true
            if (dirty >= 0 && dirty != DIRTY[profileId]) drift = true
        }
        return Status(
            available = available,
            profileName = profileName,
            profileId = profileId,
            peltMult = peltMult,
            peltRc = peltRc,
            vfs = vfs,
            vmstat = vmstat,
            dirty = dirty,
            drift = drift,
            modeLine = modeLine,
        )
    }

    private fun valueOf(keyValue: String): String {
        val eq = keyValue.indexOf('=')
        return if (eq >= 0) keyValue.substring(eq + 1).trim() else keyValue.trim()
    }

    private fun parseInt(value: String): Int? = value.trim().toIntOrNull()

    data class ApplyResult(
        val ok: Boolean = false,
        val rootIssue: Boolean = false,
        val message: String = "",
        val status: Status? = null,
    )

    /**
     * Apply a profile. If the kernel already thinks the requested profile is
     * current, mode_store() ignores the write, so a drifted profile is forced
     * by switching to another profile and back. The legacy ROM profile
     * property is kept in sync for refresh-rate/uclamp/cpuset extras, and the
     * legacy root script's own automation is disabled to avoid overriding us.
     */
    fun apply(
        context: Context,
        idx: Int,
        force: Boolean,
    ): ApplyResult {
        if (idx < 0 || idx >= IDS.size) {
            return ApplyResult(message = context.getString(R.string.apply_unknown_profile))
        }
        val before = readStatus()
        if (!before.available) {
            return ApplyResult(message = context.getString(R.string.apply_kernel_missing))
        }
        val target = IDS[idx]
        val needForce = force || (before.profileId == idx && before.drift)
        val alt = if (idx == index("battery")) "balanced" else "battery"
        val legacy = LEGACY_PROP[idx]

        val script =
            buildString {
                append(
                    "if [ \"$(getprop persist.sys.oneuix.kprofile_auto)\" != \"0\" ]; then setprop persist.sys.oneuix.kprofile_auto 0; fi\n",
                )
                append("if [ \"$(getprop persist.sys.oneuix.kp_rule_low)\" = \"1\" ]; then setprop persist.sys.oneuix.kp_rule_low 0; fi\n")
                append(
                    "if [ \"$(getprop persist.sys.oneuix.kp_rule_night)\" = \"1\" ]; then setprop persist.sys.oneuix.kp_rule_night 0; fi\n",
                )
                append("if [ -n \"$(getprop sys.oneuiport.kp_rule)\" ]; then setprop sys.oneuiport.kp_rule ''; fi\n")
                append(
                    "if [ \"$(getprop persist.sys.oneuix.kprofile)\" != \"$legacy\" ]; then setprop persist.sys.oneuix.kprofile $legacy; fi\n",
                )
                if (needForce) {
                    append("echo $alt > $MODE 2>/dev/null\n")
                }
                append("echo $target > $MODE || { echo __KP_WRITE_FAILED__; exit 12; }\n")
                append("echo __KP_APPLIED__\n")
            }

        val r = Shell.root(script)
        if (r.error != null) {
            return ApplyResult(
                rootIssue = true,
                message = context.getString(R.string.apply_root_unavailable, r.error),
            )
        }
        if (r.timedOut) {
            return ApplyResult(
                rootIssue = true,
                message = context.getString(R.string.apply_root_timeout),
            )
        }
        if (r.code != 0 || !r.out.contains("__KP_APPLIED__")) {
            return if (r.out.contains("__KP_WRITE_FAILED__") || r.code == 12) {
                ApplyResult(
                    rootIssue = true,
                    message = context.getString(R.string.apply_write_failed, MODE),
                )
            } else {
                val message =
                    if (r.out.isEmpty()) {
                        context.getString(R.string.apply_failed_exit, r.code)
                    } else {
                        context.getString(R.string.apply_failed_exit_detail, r.code, tail(r.out))
                    }
                ApplyResult(message = message)
            }
        }
        try {
            Thread.sleep(180)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        val after = readStatus()
        if (after.profileId != idx) {
            val currentName =
                if (after.profileId in IDS.indices) {
                    context.getString(NAME_RES[after.profileId])
                } else {
                    after.profileName.ifEmpty { "?" }
                }
            return ApplyResult(
                status = after,
                message = context.getString(R.string.apply_not_accepted, currentName),
            )
        }
        val selectedName = context.getString(NAME_RES[idx])
        return ApplyResult(
            ok = true,
            status = after,
            message =
            if (after.drift) {
                context.getString(R.string.apply_selected_drift, selectedName)
            } else {
                context.getString(R.string.apply_selected, selectedName)
            },
        )
    }

    private fun tail(s: String): String {
        val one = s.replace('\n', ' ').trim()
        return if (one.length > 160) one.substring(0, 160) + "..." else one
    }
}
