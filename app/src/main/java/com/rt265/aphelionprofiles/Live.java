package com.rt265.aphelionprofiles;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Read-only live telemetry (temperatures, clocks, battery draw). */
final class Live {
    private static List<String> zones;

    private Live() {
    }

    static String read(String path) {
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line = br.readLine();
            return line == null ? "" : line.trim();
        } catch (Throwable t) {
            return "";
        }
    }

    static long num(String path) {
        try {
            return Long.parseLong(read(path));
        } catch (Throwable t) {
            return Long.MIN_VALUE;
        }
    }

    static float cpuTemp(Context context) {
        if (zones == null) {
            zones = new ArrayList<>();
            File[] files = new File("/sys/class/thermal").listFiles();
            if (files != null) {
                for (File f : files) {
                    if (!f.getName().startsWith("thermal_zone")) continue;
                    String type = read(f + "/type").toLowerCase(Locale.US);
                    if (type.contains("cpu") || type.startsWith("soc_max") || type.contains("mtktscpu")) {
                        zones.add(f + "/temp");
                    }
                }
            }
        }
        long best = Long.MIN_VALUE;
        for (String zone : zones) {
            long v = num(zone);
            if (v > best && v < 150000 && v > -40000) {
                best = v;
            }
        }
        if (best != Long.MIN_VALUE) {
            return best > 1000 ? best / 1000.0f : best;
        }
        try {
            Object service = context.getSystemService("hardware_properties");
            float value = Float.NaN;
            float[] temps = (float[]) service.getClass()
                    .getMethod("getDeviceTemperatures", Integer.TYPE, Integer.TYPE)
                    .invoke(service, 0, 0);
            for (float t : temps) {
                if (Float.isNaN(value) || t > value) value = t;
            }
            return value;
        } catch (Throwable t) {
            return Float.NaN;
        }
    }

    static Intent battery(Context context) {
        try {
            return context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        } catch (Throwable t) {
            return null;
        }
    }

    static float battTemp(Intent intent) {
        if (intent == null) return Float.NaN;
        int t = intent.getIntExtra("temperature", Integer.MIN_VALUE);
        return t == Integer.MIN_VALUE ? Float.NaN : t / 10.0f;
    }

    static float watts() {
        long current = num("/sys/class/power_supply/battery/current_now");
        long voltage = num("/sys/class/power_supply/battery/voltage_now");
        if (current == Long.MIN_VALUE || voltage == Long.MIN_VALUE) {
            return Float.NaN;
        }
        double i = Math.abs(current) > 20000 ? current / 1000000.0 : current / 1000.0;
        double v = voltage > 100000 ? voltage / 1000000.0 : voltage / 1000.0;
        return (float) (i * v);
    }

    static String clocks() {
        File[] files = new File("/sys/devices/system/cpu/cpufreq").listFiles();
        if (files == null) return "";
        Arrays.sort(files, (a, b) -> Integer.compare(cpuNumberOf(a.getName()), cpuNumberOf(b.getName())));
        StringBuilder sb = new StringBuilder();
        for (File f : files) {
            if (!f.getName().startsWith("policy")) continue;
            long khz = num(f + "/scaling_cur_freq");
            if (khz == Long.MIN_VALUE) continue;
            if (sb.length() > 0) sb.append("  ·  ");
            if (khz >= 1000000) {
                sb.append(String.format(Locale.US, "%.2f GHz", khz / 1000000.0));
            } else {
                sb.append(khz / 1000).append(" MHz");
            }
        }
        return sb.toString();
    }

    private static int cpuNumberOf(String name) {
        try {
            return Integer.parseInt(name.replaceAll("\\D", ""));
        } catch (Throwable t) {
            return 0;
        }
    }
}
