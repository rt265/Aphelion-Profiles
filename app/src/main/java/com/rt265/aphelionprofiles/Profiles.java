package com.rt265.aphelionprofiles;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Access to Aphelion kernel native profiles: /sys/kernel/aphelion_profile/{mode,status}. */
final class Profiles {
    static final String DIR = "/sys/kernel/aphelion_profile";
    static final String MODE = DIR + "/mode";
    static final String STATUS = DIR + "/status";

    static final String[] IDS = {"battery", "balanced", "performance", "gaming"};
    static final String[] NAMES = {"Battery", "Balanced", "Performance", "Gaming"};

    // Values from kernel/aphelion_profile.c profile_table[].
    static final int[] PELT = {1, 2, 4, 4};
    static final int[] VFS = {80, 50, 35, 25};
    static final int[] VMSTAT = {30, 20, 20, 20};
    static final int[] DIRTY = {3000, 1500, 500, 500};
    static final String[] MARGINS = {"10 / 15 / 18 %", "15 / 20 / 23 %", "20 / 23 / 25 %", "25 / 25 / 25 %"};
    static final String[] DCS = {"ON", "ON", "OFF", "OFF"};
    // Legacy ROM (oneuiport_kprofile.sh) property mapping; Gaming maps to Performance.
    static final String[] LEGACY_PROP = {"battery", "balanced", "performance", "performance"};

    private Profiles() {
    }

    static int index(String id) {
        if (id != null) {
            for (int i = 0; i < IDS.length; i++) {
                if (IDS[i].equals(id)) {
                    return i;
                }
            }
        }
        return -1;
    }

    static String halfLife(int mult) {
        switch (mult) {
            case 1:
                return "32 ms";
            case 2:
                return "16 ms";
            case 4:
                return "8 ms";
            default:
                return "?";
        }
    }

    static String seconds(int centisec) {
        if (centisec % 100 == 0) {
            return (centisec / 100) + " s";
        }
        return String.format(java.util.Locale.US, "%.2f s", centisec / 100.0f);
    }

    static String readText(String path) {
        try (FileInputStream in = new FileInputStream(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while (out.size() < 8192 && (n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8).trim();
        } catch (IOException | SecurityException e) {
            return "";
        }
    }

    static final class Status {
        boolean available;
        String profileName = "";
        int profileId = -1;
        int peltMult = -1;
        int peltRc = -1;
        int vfs = -1;
        int vmstat = -1;
        int dirty = -1;
        boolean drift;
        String modeLine = "";
    }

    static Status readStatus() {
        Status s = new Status();
        s.modeLine = readText(MODE);
        String text = readText(STATUS);
        if (s.modeLine.isEmpty() && text.isEmpty()) {
            return s;
        }
        for (String raw : text.split("\\n")) {
            String line = raw.trim();
            if (line.startsWith("profile=")) {
                String rest = line.substring("profile=".length()).trim();
                int sp = rest.indexOf(' ');
                if (sp > 0) {
                    s.profileName = rest.substring(0, sp).trim();
                    String paren = rest.substring(sp);
                    int l = paren.indexOf('(');
                    int r = paren.indexOf(')');
                    if (l >= 0 && r > l) {
                        Integer id = parseInt(paren.substring(l + 1, r));
                        if (id != null) {
                            s.profileId = id;
                        }
                    }
                } else if (!rest.isEmpty()) {
                    s.profileName = rest;
                }
                if (s.profileId < 0) {
                    s.profileId = index(s.profileName);
                }
            } else if (line.startsWith("pelt_mult=")) {
                String[] parts = line.split("\\s+");
                Integer m = parseInt(valueOf(parts.length > 0 ? parts[0] : ""));
                Integer rc = parts.length > 1 ? parseInt(valueOf(parts[1])) : null;
                if (m != null) s.peltMult = m;
                if (rc != null) s.peltRc = rc;
            } else if (line.startsWith("vfs_cache_pressure=")) {
                Integer v = parseInt(valueOf(line));
                if (v != null) s.vfs = v;
            } else if (line.startsWith("vmstat_interval_s=")) {
                Integer v = parseInt(valueOf(line));
                if (v != null) s.vmstat = v;
            } else if (line.startsWith("dirty_writeback_cs=")) {
                Integer v = parseInt(valueOf(line));
                if (v != null) s.dirty = v;
            }
        }
        // Fall back to the bracketed name in mode.
        if (s.profileId < 0 && !s.modeLine.isEmpty()) {
            int l = s.modeLine.indexOf('[');
            int r = s.modeLine.indexOf(']');
            if (l >= 0 && r > l) {
                s.profileId = index(s.modeLine.substring(l + 1, r).trim());
            }
        }
        s.available = s.profileId >= 0;
        if (s.available) {
            int id = s.profileId;
            if (s.peltMult >= 0 && s.peltMult != PELT[id]) s.drift = true;
            if (s.peltRc >= 0 && s.peltRc != 0) s.drift = true;
            if (s.vfs >= 0 && s.vfs != VFS[id]) s.drift = true;
            if (s.vmstat >= 0 && s.vmstat != VMSTAT[id]) s.drift = true;
            if (s.dirty >= 0 && s.dirty != DIRTY[id]) s.drift = true;
        }
        return s;
    }

    private static String valueOf(String keyValue) {
        int eq = keyValue.indexOf('=');
        return eq >= 0 ? keyValue.substring(eq + 1).trim() : keyValue.trim();
    }

    private static Integer parseInt(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static final class ApplyResult {
        boolean ok;
        boolean rootIssue;
        String message = "";
        Status status;
    }

    /**
     * Apply a profile. If the kernel already thinks the requested profile is
     * current, mode_store() ignores the write, so a drifted profile is forced
     * by switching to another profile and back. The legacy ROM profile
     * property is kept in sync for refresh-rate/uclamp/cpuset extras, and the
     * legacy root script's own automation is disabled to avoid overriding us.
     */
    static ApplyResult apply(int idx, boolean force) {
        ApplyResult res = new ApplyResult();
        if (idx < 0 || idx >= IDS.length) {
            res.message = "Unknown profile";
            return res;
        }
        Status before = readStatus();
        if (!before.available) {
            res.message = "Kernel interface not found: /sys/kernel/aphelion_profile (Aphelion v1.9+ required).";
            return res;
        }
        String target = IDS[idx];
        boolean needForce = force || (before.profileId == idx && before.drift);
        String alt = idx == index("battery") ? "balanced" : "battery";
        String legacy = LEGACY_PROP[idx];

        StringBuilder script = new StringBuilder();
        script.append("if [ \"$(getprop persist.sys.oneuix.kprofile_auto)\" != \"0\" ]; then setprop persist.sys.oneuix.kprofile_auto 0; fi\n");
        script.append("if [ \"$(getprop persist.sys.oneuix.kp_rule_low)\" = \"1\" ]; then setprop persist.sys.oneuix.kp_rule_low 0; fi\n");
        script.append("if [ \"$(getprop persist.sys.oneuix.kp_rule_night)\" = \"1\" ]; then setprop persist.sys.oneuix.kp_rule_night 0; fi\n");
        script.append("if [ -n \"$(getprop sys.oneuiport.kp_rule)\" ]; then setprop sys.oneuiport.kp_rule ''; fi\n");
        script.append("if [ \"$(getprop persist.sys.oneuix.kprofile)\" != \"").append(legacy)
                .append("\" ]; then setprop persist.sys.oneuix.kprofile ").append(legacy).append("; fi\n");
        if (needForce) {
            script.append("echo ").append(alt).append(" > ").append(MODE).append(" 2>/dev/null\n");
        }
        script.append("echo ").append(target).append(" > ").append(MODE)
                .append(" || { echo __KP_WRITE_FAILED__; exit 12; }\n");
        script.append("echo __KP_APPLIED__\n");

        Shell.Result r = Shell.root(script.toString());
        if (r.error != null) {
            res.rootIssue = true;
            res.message = "Root is not available (" + r.error + "). Open BakaSU Manager -> Superuser, enable Aphelion Profiles, then try again.";
            return res;
        }
        if (r.timedOut) {
            res.rootIssue = true;
            res.message = "Waiting for root timed out. Grant superuser to Aphelion Profiles in BakaSU Manager, then try again.";
            return res;
        }
        if (r.code != 0 || !r.out.contains("__KP_APPLIED__")) {
            if (r.out.contains("__KP_WRITE_FAILED__") || r.code == 12) {
                res.rootIssue = true;
                res.message = "Root shell could not write " + MODE + ". Check that superuser is enabled for Aphelion Profiles.";
            } else {
                res.message = "Apply failed (exit " + r.code + ")" + (r.out.isEmpty() ? "" : ": " + tail(r.out));
            }
            return res;
        }
        try {
            Thread.sleep(180);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        Status after = readStatus();
        res.status = after;
        if (after.profileId != idx) {
            res.message = "Kernel did not accept the profile (current: " + (after.profileName.isEmpty() ? "?" : after.profileName) + ")";
            return res;
        }
        res.ok = true;
        res.message = after.drift
                ? "Selected " + NAMES[idx] + ", but live values are still being overridden"
                : "Selected " + NAMES[idx];
        return res;
    }

    private static String tail(String s) {
        String one = s.replace('\n', ' ').trim();
        return one.length() > 160 ? one.substring(0, 160) + "..." : one;
    }
}
