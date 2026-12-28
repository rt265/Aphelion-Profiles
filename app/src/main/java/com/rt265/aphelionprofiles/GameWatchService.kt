package com.rt265.aphelionprofiles

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log

/** Foreground watcher for the foreground game state while game automation is enabled. */
class GameWatchService : Service() {
    @Volatile
    private var running = false
    private var worker: Thread? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (nm != null) {
            val ch = NotificationChannel(
                CHANNEL,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            )
            ch.description = getString(R.string.notification_channel_description)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
        val open = Intent(this, MainActivity::class.java)
        val pi =
            PendingIntent.getActivity(
                this,
                0,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            Notification
                .Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_t_tile)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.notification_text))
                .setContentIntent(pi)
                .setOngoing(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build()
        startForeground(NOTIF_ID, notification)
        Log.d(TAG, "game watch started (native=${GameDetect.hasNative()})")
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (worker == null || worker?.isAlive != true) {
            running = true
            worker = Thread({ watchLoop() }, "kp-game-watch").also { it.start() }
        }
        return START_STICKY
    }

    private fun watchLoop() {
        val useRom = GameDetect.hasRomGameProperty()
        Log.d(
            TAG,
            "game watch mode=${if (useRom) "rom-prop" else "usage-stats"}" +
                " refresh=${if (Refresh144.hasRomScript()) "rom-script" else "direct"}",
        )
        if (!useRom) {
            val granted = GameClassifier.ensureUsageAccess(this)
            Log.d(TAG, "usage access granted=$granted")
        }

        var lastPkg = ""
        var game: Boolean
        if (useRom) {
            game = GameDetect.readGameFront() == "1"
        } else {
            lastPkg = GameClassifier.foregroundPackage(this) ?: ""
            game = GameClassifier.isGame(this, lastPkg)
        }
        GameDetect.setGameFront(game)
        Log.d(TAG, "game watch initial game=${if (game) "1" else "0"}${if (useRom) "" else " pkg=$lastPkg"}")
        Automation.runCheck(this)

        var misses = 0
        while (running) {
            try {
                Thread.sleep(if (useRom) ROM_POLL_MS else FALLBACK_POLL_MS)
            } catch (_: InterruptedException) {
                break
            }
            if (useRom) {
                val cur = GameDetect.readGameFront() == "1"
                if (cur != game) {
                    game = cur
                    GameDetect.setGameFront(cur)
                    Log.d(TAG, "game_front -> ${if (cur) "1" else "0"}")
                    Automation.runCheck(this)
                }
            } else {
                val pkg = GameClassifier.foregroundPackage(this)
                val raw = GameClassifier.isGame(this, pkg)
                if (raw) {
                    misses = 0
                    if (!game) {
                        game = true
                        lastPkg = pkg ?: ""
                        GameDetect.setGameFront(true)
                        Log.d(TAG, "usage game -> $lastPkg")
                        Automation.runCheck(this)
                    }
                } else if (game) {
                    // Brief switches (e.g. a notification shade or launcher bounce)
                    // must not flap the profile.
                    misses++
                    if (misses >= 2) {
                        game = false
                        misses = 0
                        GameDetect.setGameFront(false)
                        Log.d(TAG, "usage game -> none")
                        Automation.runCheck(this)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        running = false
        worker?.interrupt()
        worker = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "AphelionProfiles"
        private const val CHANNEL = "game_watch"
        private const val NOTIF_ID = 4202
        private const val ROM_POLL_MS = 1000L
        private const val FALLBACK_POLL_MS = 1500L
    }
}
