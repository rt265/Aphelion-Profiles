package com.rt265.aphelionprofiles

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import java.util.Locale

/** Read-only live telemetry (temperatures, clocks, battery draw). */
internal object Live {
    private var zones: List<String>? = null

    data class Telemetry(
        val cpuTemp: Float = Float.NaN,
        val battTemp: Float = Float.NaN,
        val clocks: String = "",
        val batteryPct: Int = -1,
        val plugged: Boolean = false,
        val watts: Float = Float.NaN,
    )

    fun read(path: String): String = try {
        BufferedReader(FileReader(path)).use { reader ->
            reader.readLine()?.trim() ?: ""
        }
    } catch (_: Throwable) {
        ""
    }

    fun num(path: String): Long = read(path).toLongOrNull() ?: Long.MIN_VALUE

    fun cpuTemp(context: Context): Float {
        var cachedZones = zones
        if (cachedZones == null) {
            val found = ArrayList<String>()
            val files = File("/sys/class/thermal").listFiles()
            if (files != null) {
                for (f in files) {
                    if (!f.name.startsWith("thermal_zone")) continue
                    val type = read("${f.path}/type").lowercase(Locale.US)
                    if (type.contains("cpu") || type.startsWith("soc_max") || type.contains("mtktscpu")) {
                        found.add("${f.path}/temp")
                    }
                }
            }
            zones = found
            cachedZones = found
        }
        var best = Long.MIN_VALUE
        for (zone in cachedZones) {
            val v = num(zone)
            if (v > best && v < 150_000 && v > -40_000) {
                best = v
            }
        }
        if (best != Long.MIN_VALUE) {
            return if (best > 1000) best / 1000.0f else best.toFloat()
        }
        return try {
            val service = context.getSystemService("hardware_properties") ?: return Float.NaN
            val method = service.javaClass.getMethod("getDeviceTemperatures", Integer.TYPE, Integer.TYPE)
            val temps = method.invoke(service, 0, 0) as FloatArray
            var value = Float.NaN
            for (t in temps) {
                if (value.isNaN() || t > value) value = t
            }
            value
        } catch (_: Throwable) {
            Float.NaN
        }
    }

    fun battery(context: Context): Intent? = try {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    } catch (_: Throwable) {
        null
    }

    fun battTemp(intent: Intent?): Float {
        if (intent == null) return Float.NaN
        val t = intent.getIntExtra("temperature", Int.MIN_VALUE)
        return if (t == Int.MIN_VALUE) Float.NaN else t / 10.0f
    }

    fun watts(): Float {
        val current = num("/sys/class/power_supply/battery/current_now")
        val voltage = num("/sys/class/power_supply/battery/voltage_now")
        if (current == Long.MIN_VALUE || voltage == Long.MIN_VALUE) {
            return Float.NaN
        }
        val i = if (kotlin.math.abs(current) > 20_000) current / 1_000_000.0 else current / 1000.0
        val v = if (voltage > 100_000) voltage / 1_000_000.0 else voltage / 1000.0
        return (i * v).toFloat()
    }

    fun clocks(): String {
        val files = File("/sys/devices/system/cpu/cpufreq").listFiles() ?: return ""
        files.sortWith(compareBy { cpuNumberOf(it.name) })
        val sb = StringBuilder()
        for (f in files) {
            if (!f.name.startsWith("policy")) continue
            val khz = num("${f.path}/scaling_cur_freq")
            if (khz == Long.MIN_VALUE) continue
            if (sb.isNotEmpty()) sb.append("  ·  ")
            if (khz >= 1_000_000) {
                sb.append(String.format(Locale.US, "%.2f GHz", khz / 1_000_000.0))
            } else {
                sb.append(khz / 1000).append(" MHz")
            }
        }
        return sb.toString()
    }

    fun readTelemetry(context: Context): Telemetry {
        val battery = battery(context)
        val pct = battery?.getIntExtra("level", -1) ?: -1
        val plugged = (battery?.getIntExtra("plugged", 0) ?: 0) != 0
        return Telemetry(
            cpuTemp = cpuTemp(context),
            battTemp = battTemp(battery),
            clocks = clocks(),
            batteryPct = pct,
            plugged = plugged,
            watts = watts(),
        )
    }

    private fun cpuNumberOf(name: String): Int = name.replace(Regex("\\D"), "").toIntOrNull() ?: 0
}
