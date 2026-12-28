package com.rt265.aphelionprofiles

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Process
import android.util.Log
import java.util.zip.ZipFile

/**
 * Fallback game detector for ROMs that do not provide sys.oneuiport.game_front.
 * Uses UsageStatsManager (granted through root) + package category / native
 * game-engine libraries to classify the foreground package.
 */
internal object GameClassifier {
    private const val TAG = "AphelionProfiles"
    private val CACHE = HashMap<String, Boolean>()
    private val GAME_LIBS =
        setOf(
            "libunity.so",
            "libUE4.so",
            "libUnreal.so",
            "libil2cpp.so",
            "libcocos.so",
            "libcocos2dcpp.so",
            "libGameCore.so",
            "libminecraftpe.so",
            "libfmod.so",
            "libgodot.so",
            "libgame.so",
            "libmain.so",
        )

    fun hasUsageAccess(context: Context): Boolean {
        return try {
            val aom = context.getSystemService(AppOpsManager::class.java) ?: return false
            val mode =
                aom.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Throwable) {
            false
        }
    }

    /** Root is already required to apply profiles, so grant the appop automatically. */
    fun ensureUsageAccess(context: Context): Boolean {
        if (hasUsageAccess(context)) return true
        val pkg = context.packageName
        val r = Shell.root("appops set $pkg GET_USAGE_STATS allow\necho __KP_OK__\n")
        Log.d(TAG, "usage access grant: " + (r.error ?: "rc=${r.code} ${r.out}"))
        return hasUsageAccess(context)
    }

    fun foregroundPackage(context: Context): String? {
        return try {
            val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
            val now = System.currentTimeMillis()
            val events = usm.queryEvents(now - 5000L, now) ?: return null
            val event = UsageEvents.Event()
            var last: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val type = event.eventType
                if (type == UsageEvents.Event.ACTIVITY_RESUMED) {
                    last = event.packageName
                }
            }
            last
        } catch (_: Throwable) {
            null
        }
    }

    fun isGame(
        context: Context,
        pkg: String?,
    ): Boolean {
        if (pkg.isNullOrEmpty() || pkg == context.packageName) {
            return false
        }
        CACHE[pkg]?.let { return it }
        var game = false
        try {
            val pm = context.packageManager
            val ai = pm.getApplicationInfo(pkg, 0)
            if (ai.category == ApplicationInfo.CATEGORY_GAME) {
                game = true
            } else if (ai.sourceDir != null) {
                game = hasGameEngineLibs(ai.sourceDir)
            }
        } catch (_: Throwable) {
        }
        CACHE[pkg] = game
        return game
    }

    private fun hasGameEngineLibs(apkPath: String): Boolean {
        try {
            ZipFile(apkPath).use { zip ->
                val en = zip.entries()
                while (en.hasMoreElements()) {
                    val name = en.nextElement().name
                    if (!name.startsWith("lib/") || !name.endsWith(".so")) continue
                    val slash = name.lastIndexOf('/')
                    val base = if (slash >= 0) name.substring(slash + 1) else name
                    if (base in GAME_LIBS) {
                        return true
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return false
    }
}
