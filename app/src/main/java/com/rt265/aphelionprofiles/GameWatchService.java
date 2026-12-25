package com.rt265.aphelionprofiles;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

/** Foreground watcher for sys.oneuiport.game_front while game automation is enabled. */
public class GameWatchService extends Service {
    private static final String TAG = "AphelionProfiles";
    private static final String CHANNEL = "game_watch";
    private static final int NOTIF_ID = 4202;
    private static final long POLL_MS = 1000L;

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
        String last = GameDetect.readGameFront();
        GameDetect.setGameFront("1".equals(last));
        Log.d(TAG, "game watch initial game_front=" + last);
        Automation.runCheck(this);
        while (running) {
            try {
                Thread.sleep(POLL_MS);
            } catch (InterruptedException e) {
                break;
            }
            String cur = GameDetect.readGameFront();
            GameDetect.setGameFront("1".equals(cur));
            if (!cur.equals(last)) {
                last = cur;
                Log.d(TAG, "game_front -> " + cur);
                Automation.runCheck(this);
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
