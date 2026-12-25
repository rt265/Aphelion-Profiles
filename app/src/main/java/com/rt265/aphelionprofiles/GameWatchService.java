package com.rt265.aphelionprofiles;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

/** Foreground watcher for the foreground game state while game automation is enabled. */
public class GameWatchService extends Service {
    private static final String TAG = "AphelionProfiles";
    private static final String CHANNEL = "game_watch";
    private static final int NOTIF_ID = 4202;
    private static final long ROM_POLL_MS = 1000L;
    private static final long FALLBACK_POLL_MS = 1500L;

    private volatile boolean running;
    private Thread worker;

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Game detection",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Watches for games to switch the kernel profile");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_t_tile)
                .setContentTitle(getString(R.string.app_name))
                .setContentText("Game profile automation active")
                .setContentIntent(pi)
                .setOngoing(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build();
        startForeground(NOTIF_ID, n);
        Log.d(TAG, "game watch started (native=" + GameDetect.hasNative() + ")");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (worker == null || !worker.isAlive()) {
            running = true;
            worker = new Thread(this::watchLoop, "kp-game-watch");
            worker.start();
        }
        return START_STICKY;
    }

    private void watchLoop() {
        boolean useRom = GameDetect.hasRomGameProperty();
        Log.d(TAG, "game watch mode=" + (useRom ? "rom-prop" : "usage-stats")
                + " refresh=" + (Refresh144.hasRomScript() ? "rom-script" : "direct"));
        if (!useRom) {
            boolean granted = GameClassifier.ensureUsageAccess(this);
            Log.d(TAG, "usage access granted=" + granted);
        }

        String lastPkg = "";
        boolean game;
        if (useRom) {
            game = "1".equals(GameDetect.readGameFront());
        } else {
            lastPkg = GameClassifier.foregroundPackage(this);
            game = GameClassifier.isGame(this, lastPkg);
        }
        GameDetect.setGameFront(game);
        Log.d(TAG, "game watch initial game=" + (game ? "1" : "0")
                + (useRom ? "" : " pkg=" + lastPkg));
        Automation.runCheck(this);

        int misses = 0;
        while (running) {
            try {
                Thread.sleep(useRom ? ROM_POLL_MS : FALLBACK_POLL_MS);
            } catch (InterruptedException e) {
                break;
            }
            if (useRom) {
                boolean cur = "1".equals(GameDetect.readGameFront());
                if (cur != game) {
                    game = cur;
                    GameDetect.setGameFront(cur);
                    Log.d(TAG, "game_front -> " + (cur ? "1" : "0"));
                    Automation.runCheck(this);
                }
            } else {
                String pkg = GameClassifier.foregroundPackage(this);
                boolean raw = GameClassifier.isGame(this, pkg);
                if (raw) {
                    misses = 0;
                    if (!game) {
                        game = true;
                        lastPkg = pkg;
                        GameDetect.setGameFront(true);
                        Log.d(TAG, "usage game -> " + pkg);
                        Automation.runCheck(this);
                    }
                } else if (game) {
                    // Brief switches (e.g. a notification shade or launcher bounce)
                    // must not flap the profile.
                    misses++;
                    if (misses >= 2) {
                        game = false;
                        misses = 0;
                        GameDetect.setGameFront(false);
                        Log.d(TAG, "usage game -> none");
                        Automation.runCheck(this);
                    }
                }
            }
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        if (worker != null) {
            worker.interrupt();
        }
        worker = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
