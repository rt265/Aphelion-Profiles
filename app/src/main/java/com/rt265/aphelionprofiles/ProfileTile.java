package com.rt265.aphelionprofiles;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public abstract class ProfileTile extends TileService {
    static final Set<ProfileTile> VISIBLE = Collections.synchronizedSet(new HashSet<>());
    static final Handler H = new Handler(Looper.getMainLooper());

    abstract int idx();

    @Override
    public void onStartListening() {
        VISIBLE.add(this);
        update();
    }

    @Override
    public void onStopListening() {
        VISIBLE.remove(this);
    }

    @Override
    public void onDestroy() {
        VISIBLE.remove(this);
        super.onDestroy();
    }

    @Override
    public void onClick() {
        final int target = idx();
        final Context app = getApplicationContext();
        showPending();
        Thread t = new Thread(() -> {
            try {
                Automation.migrateIfNeeded(app);
                Automation.setChoice(app, Profiles.IDS[target]);
                Automation.State st = Automation.evaluate(app, true);
                Profiles.apply(Profiles.index(st.target), false);
            } catch (Throwable ignored) {
            }
            H.post(() -> {
                updateAll();
                H.postDelayed(ProfileTile::updateAll, 900L);
            });
        }, "kp-tile");
        t.start();
    }

    private void showPending() {
        try {
            Tile tile = getQsTile();
            if (tile != null) {
                tile.setSubtitle("Applying…");
                tile.updateTile();
            }
        } catch (Throwable ignored) {
        }
    }

    static void updateAll() {
        ProfileTile[] tiles;
        synchronized (VISIBLE) {
            tiles = VISIBLE.toArray(new ProfileTile[0]);
        }
        for (ProfileTile tile : tiles) {
            tile.update();
        }
    }

    void update() {
        try {
            Tile tile = getQsTile();
            if (tile == null) return;
            Profiles.Status s = Profiles.readStatus();
            Automation.State st = Automation.evaluate(getApplicationContext(), false);
            int activeIdx = s.available ? s.profileId : -1;
            int choiceIdx = Profiles.index(st.choice);
            int me = idx();
            boolean active = activeIdx == me;
            boolean choice = choiceIdx == me;
            String sub;
            if (!s.available) {
                sub = "Unavailable";
            } else if (active) {
                if (s.drift) {
                    sub = "Drift — open app";
                } else if (!st.rule.isEmpty() && !st.paused) {
                    sub = "low".equals(st.rule) ? "Low battery" : "Night";
                } else {
                    sub = "Active";
                }
            } else if (choice) {
                sub = st.rule.isEmpty() ? "Selected" : "Your choice";
            } else {
                sub = "Off";
            }
            tile.setLabel(Profiles.NAMES[me]);
            tile.setSubtitle(sub);
            tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            tile.updateTile();
        } catch (Throwable ignored) {
        }
    }
}
