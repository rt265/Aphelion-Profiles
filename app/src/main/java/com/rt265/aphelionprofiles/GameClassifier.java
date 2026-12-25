package com.rt265.aphelionprofiles;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Process;
import android.util.Log;

import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Fallback game detector for ROMs that do not provide sys.oneuiport.game_front.
 * Uses UsageStatsManager (granted through root) + package category / native
 * game-engine libraries to classify the foreground package.
 */
final class GameClassifier {
    private static final String TAG = "AphelionProfiles";
    private static final Map<String, Boolean> CACHE = new HashMap<>();
    private static final Set<String> GAME_LIBS = new HashSet<>(Arrays.asList(
            "libunity.so", "libUE4.so", "libUnreal.so", "libil2cpp.so",
            "libcocos.so", "libcocos2dcpp.so", "libGameCore.so",
            "libminecraftpe.so", "libfmod.so", "libgodot.so",
            "libgame.so", "libmain.so"));

    private GameClassifier() {
    }

    static boolean hasUsageAccess(Context context) {
        try {
            AppOpsManager aom = context.getSystemService(AppOpsManager.class);
            if (aom == null) return false;
            int mode = aom.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(), context.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Root is already required to apply profiles, so grant the appop automatically. */
    static boolean ensureUsageAccess(Context context) {
        if (hasUsageAccess(context)) return true;
        String pkg = context.getPackageName();
        Shell.Result r = Shell.root("appops set " + pkg + " GET_USAGE_STATS allow\necho __KP_OK__\n");
        Log.d(TAG, "usage access grant: "
                + (r.error != null ? r.error : "rc=" + r.code + " " + r.out));
        return hasUsageAccess(context);
    }

    static String foregroundPackage(Context context) {
        try {
            UsageStatsManager usm = context.getSystemService(UsageStatsManager.class);
            if (usm == null) return null;
            long now = System.currentTimeMillis();
            UsageEvents events = usm.queryEvents(now - 5000L, now);
            if (events == null) return null;
            UsageEvents.Event ev = new UsageEvents.Event();
            String last = null;
            while (events.hasNextEvent()) {
                events.getNextEvent(ev);
                int type = ev.getEventType();
                if (type == UsageEvents.Event.ACTIVITY_RESUMED
                        || type == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                    last = ev.getPackageName();
                }
            }
            return last;
        } catch (Throwable t) {
            return null;
        }
    }

    static boolean isGame(Context context, String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(context.getPackageName())) {
            return false;
        }
        Boolean cached = CACHE.get(pkg);
        if (cached != null) return cached;
        boolean game = false;
        try {
            PackageManager pm = context.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            if (ai.category == ApplicationInfo.CATEGORY_GAME) {
                game = true;
            } else if (ai.sourceDir != null) {
                game = hasGameEngineLibs(ai.sourceDir);
            }
        } catch (Throwable ignored) {
        }
        CACHE.put(pkg, game);
        return game;
    }

    private static boolean hasGameEngineLibs(String apkPath) {
        try (ZipFile zip = new ZipFile(apkPath)) {
            Enumeration<? extends ZipEntry> en = zip.entries();
            while (en.hasMoreElements()) {
                String name = en.nextElement().getName();
                if (!name.startsWith("lib/") || !name.endsWith(".so")) continue;
                int slash = name.lastIndexOf('/');
                String base = slash >= 0 ? name.substring(slash + 1) : name;
                if (GAME_LIBS.contains(base)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
