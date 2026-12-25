package com.rt265.aphelionprofiles;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.Locale;

public class MainActivity extends Activity {
    static final String[] ICONS = {"ic_t_battery", "ic_t_balanced", "ic_t_perf", "ic_t_gaming"};
    static final String[] DESC = {
            "Slower clock ramp (PELT 32 ms), vfs 80, 30 s vmstat & writeback. sugov margins 10/15/18 %, GED DCS on.",
            "Kernel default. PELT 16 ms, vfs 50, 20 s vmstat, 15 s writeback. Margins 15/20/23 %, GED DCS on.",
            "Fast ramp (PELT 8 ms), vfs 35, 5 s writeback. Margins 20/23/25 %, GED DCS off.",
            "Max ramp and margins (PELT 8 ms, 25/25/25 %), vfs 25, 5 s writeback. Margins max, GED DCS off."
    };

    int accent;
    int bg;
    int card;
    int divider;
    int fg;
    int fg2;
    int iconBg;
    int warn;
    int okColor;
    float dp;

    TextView rootStatus;
    TextView statusValue;
    TextView statusNote;
    TextView liveKnobs;
    TextView driftNote;
    TextView reapplyBtn;
    TextView applyStatus;
    TextView liveTemps;
    TextView liveClocks;
    TextView livePower;
    Switch gameAutoSw;
    Switch lowSw;
    Switch nightSw;
    Switch game144Sw;
    final RadioButton[] radios = new RadioButton[4];
    final ImageView[] icons = new ImageView[4];
    final TextView[] tags = new TextView[4];

    final Handler h = new Handler(Looper.getMainLooper());
    boolean busy;
    boolean rootChecked;
    boolean rootOk;
    boolean pendingInitialSync;
    boolean pendingGrantApply;
    boolean updatingUi;
    boolean destroyed;

    final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (destroyed) return;
            refreshAll();
            h.postDelayed(this, 2000L);
        }
    };

    int px(float value) {
        return (int) (value * dp + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        dp = getResources().getDisplayMetrics().density;
        boolean dark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        fg = dark ? 0xFFF5F5F5 : 0xFF1B1B1B;
        fg2 = dark ? 0xFF9AA0A6 : 0xFF6B7280;
        card = dark ? 0xFF17191D : 0xFFFFFFFF;
        bg = dark ? 0xFF000000 : 0xFFF2F3F5;
        divider = dark ? 0x26FFFFFF : 0x26000000;
        iconBg = dark ? 0xFF262A30 : 0xFFE9ECF0;
        warn = 0xFFFB8C00;
        okColor = 0xFF4CAF50;
        TypedArray ta = obtainStyledAttributes(new int[]{android.R.attr.colorAccent});
        accent = ta.getColor(0, 0xFF3E91FF);
        ta.recycle();

        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);

        ScrollView scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(bg);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setFillViewport(true);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(px(16), px(8), px(16), px(24));
        scrollView.addView(content);

        TextView title = text("Aphelion Profiles", 30f, fg, true);
        title.setPadding(px(12), px(14), 0, px(2));
        content.addView(title);

        TextView subtitle = text("Kernel " + kernel() + "  ·  native profiles", 13f, fg2, false);
        subtitle.setPadding(px(12), 0, 0, px(4));
        content.addView(subtitle);

        rootStatus = text("Root: checking…", 13f, fg2, true);
        rootStatus.setPadding(px(12), px(4), px(12), px(14));
        rootStatus.setClickable(true);
        rootStatus.setOnClickListener(v -> {
            if (rootChecked && rootOk) {
                Toast.makeText(this, "Root is ready (KernelSU)", Toast.LENGTH_SHORT).show();
            } else {
                openRootManager();
            }
        });
        content.addView(rootStatus);

        // ---- Running now ----
        LinearLayout statusCard = cardView();
        statusCard.setPadding(px(20), px(16), px(20), px(16));
        statusCard.addView(text("Running now", 13f, fg2, false));
        statusValue = text("", 22f, accent, true);
        statusValue.setPadding(0, px(2), 0, 0);
        statusCard.addView(statusValue);
        statusNote = text("", 13f, fg2, false);
        statusNote.setPadding(0, px(3), 0, 0);
        statusNote.setLineSpacing(0f, 1.12f);
        statusCard.addView(statusNote);
        liveKnobs = text("", 13f, fg, false);
        liveKnobs.setPadding(0, px(8), 0, 0);
        liveKnobs.setLineSpacing(0f, 1.15f);
        statusCard.addView(liveKnobs);
        driftNote = text("", 13f, warn, false);
        driftNote.setPadding(0, px(8), 0, 0);
        driftNote.setVisibility(View.GONE);
        statusCard.addView(driftNote);
        reapplyBtn = pillButton("Re-apply profile");
        reapplyBtn.setVisibility(View.GONE);
        reapplyBtn.setOnClickListener(v -> reapply());
        LinearLayout.LayoutParams repLp = new LinearLayout.LayoutParams(-2, -2);
        repLp.topMargin = px(10);
        statusCard.addView(reapplyBtn, repLp);
        applyStatus = text("", 12f, fg2, false);
        applyStatus.setPadding(0, px(8), 0, 0);
        applyStatus.setVisibility(View.GONE);
        statusCard.addView(applyStatus);
        content.addView(statusCard, lp(0));

        // ---- Live telemetry ----
        content.addView(header("Right now"));
        LinearLayout liveCard = cardView();
        liveCard.setPadding(px(20), px(16), px(20), px(16));
        liveTemps = text("", 16f, fg, false);
        liveCard.addView(liveTemps);
        TextView clocksLabel = text("Core clocks (small · big · prime)", 13f, fg2, false);
        clocksLabel.setPadding(0, px(10), 0, 0);
        liveCard.addView(clocksLabel);
        liveClocks = text("", 15f, fg, false);
        liveCard.addView(liveClocks);
        livePower = text("", 13f, fg2, false);
        livePower.setPadding(0, px(10), 0, 0);
        liveCard.addView(livePower);
        content.addView(liveCard, lp(0));

        // ---- Profiles ----
        content.addView(header("Profile"));
        LinearLayout profileCard = cardView();
        for (int i = 0; i < 4; i++) {
            if (i > 0) profileCard.addView(div());
            profileCard.addView(profileRow(i));
        }
        content.addView(profileCard, lp(0));

        // ---- Automation ----
        content.addView(header("Automation"));
        LinearLayout autoCard = cardView();
        gameAutoSw = new Switch(this);
        autoCard.addView(switchRow("Gaming while playing",
                "Uses the Gaming profile while a game is on screen, then returns to your profile.",
                gameAutoSw, Automation.K_GAME_AUTO));
        autoCard.addView(div0());
        lowSw = new Switch(this);
        autoCard.addView(switchRow("Battery when low",
                "Below 20 % and not charging, Battery is used until you plug in.", lowSw, Automation.K_RULE_LOW));
        autoCard.addView(div0());
        nightSw = new Switch(this);
        autoCard.addView(switchRow("Battery at night",
                "From 00:00 to 07:00.", nightSw, Automation.K_RULE_NIGHT));
        autoCard.addView(div0());
        game144Sw = new Switch(this);
        autoCard.addView(switchRow("144 Hz in games",
                "Games run at the panel's highest refresh rate, everything else keeps your setting.",
                game144Sw, Automation.K_GAME_144));
        content.addView(autoCard, lp(0));

        scrollView.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets in = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(in.left, in.top, in.right, in.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(scrollView);
        try {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                int bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(dark ? 0 : bars, bars);
            }
        } catch (Throwable ignored) {
        }

        final Context app = getApplicationContext();
        new Thread(() -> {
            boolean migrated = Automation.migrateIfNeeded(app);
            Automation.syncScheduling(app);
            runOnUiThread(() -> {
                if (destroyed) return;
                if (migrated) {
                    pendingInitialSync = true;
                    checkRoot();
                }
                refreshAll();
            });
        }, "kp-migrate").start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Automation.syncGameWatch(this);
        h.removeCallbacks(tick);
        h.post(tick);
        if (!rootChecked || !rootOk || pendingInitialSync || pendingGrantApply) {
            checkRoot();
        } else {
            refreshAll();
        }
    }

    @Override
    protected void onPause() {
        h.removeCallbacks(tick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        h.removeCallbacks(tick);
        super.onDestroy();
    }

    void checkRoot() {
        final Context app = getApplicationContext();
        final boolean wantSync = pendingInitialSync;
        final boolean wantGrantApply = pendingGrantApply;
        pendingInitialSync = false;
        new Thread(() -> {
            boolean ok = Shell.isRoot();
            Profiles.ApplyResult syncResult = null;
            boolean didSync = false;
            if (ok && (wantSync || wantGrantApply)) {
                try {
                    Automation.State st = Automation.evaluate(app, true);
                    Profiles.Status s = Profiles.readStatus();
                    int idx = Profiles.index(st.target);
                    if (s.available && idx >= 0) {
                        // Always run once after migration / a first root grant: it
                        // also disables the legacy ROM script's own automation and
                        // syncs persist.sys.oneuix.kprofile.
                        syncResult = Profiles.apply(idx, false);
                        didSync = true;
                    }
                } catch (Throwable ignored) {
                }
            }
            final boolean fOk = ok;
            final Profiles.ApplyResult fResult = syncResult;
            final boolean fDidSync = didSync;
            runOnUiThread(() -> {
                if (destroyed) return;
                rootChecked = true;
                rootOk = fOk;
                if (!fOk) {
                    if (wantSync) pendingInitialSync = true;
                } else {
                    pendingGrantApply = false;
                }
                if (fResult != null) {
                    applyStatus.setVisibility(View.VISIBLE);
                    applyStatus.setTextColor(fResult.ok ? accent : warn);
                    applyStatus.setText(fResult.message);
                    if (!fResult.ok) showApplyError(fResult);
                } else if (fDidSync) {
                    applyStatus.setVisibility(View.VISIBLE);
                    applyStatus.setTextColor(accent);
                    applyStatus.setText("Profile synced");
                }
                refreshAll();
            });
        }, "kp-root").start();
    }

    void refreshAll() {
        Profiles.Status s = Profiles.readStatus();
        Automation.State st = Automation.evaluate(this, true);
        updateRootUi();
        updateStatusUi(s, st);
        updateTelemetry();
        updateRows(s, st);
        updateAutoUi(st);
    }

    void updateRootUi() {
        if (!rootChecked) {
            rootStatus.setText("Root: checking…");
            rootStatus.setTextColor(fg2);
        } else if (rootOk) {
            rootStatus.setText("Root: ready (KernelSU)  ·  tap to manage");
            rootStatus.setTextColor(okColor);
        } else {
            rootStatus.setText("Root: not granted  ·  tap to open BakaSU Manager");
            rootStatus.setTextColor(warn);
        }
    }

    void updateStatusUi(Profiles.Status s, Automation.State st) {
        if (!s.available) {
            statusValue.setText("Kernel interface not found");
            statusNote.setText("This app needs Aphelion kernel v1.9+ with /sys/kernel/aphelion_profile.");
            liveKnobs.setText("");
            driftNote.setVisibility(View.GONE);
            reapplyBtn.setVisibility(View.GONE);
            return;
        }
        int id = s.profileId;
        int targetIdx = Profiles.index(st.target);
        boolean gameActive = st.game;
        boolean gameShown = false;
        boolean ruleActive = !st.rule.isEmpty() && !st.paused;
        boolean ruleShown = false;
        String suffix = "";
        if (gameActive && id == targetIdx) {
            suffix = " • Game";
            gameShown = true;
        } else if (ruleActive && id == targetIdx) {
            suffix = " • " + ("low".equals(st.rule) ? "Low battery" : "Night");
            ruleShown = true;
        } else if (st.paused && id == targetIdx) {
            suffix = " • Manual";
        } else if (s.drift) {
            suffix = " • Drift";
        }
        statusValue.setText(Profiles.NAMES[id] + suffix);

        String note;
        String choiceName = Profiles.NAMES[Math.max(0, Profiles.index(st.choice))];
        if (gameActive && gameShown) {
            note = "Back to " + choiceName + " when you leave the game.";
        } else if (gameActive) {
            note = "Switching to Gaming (game on screen)…";
        } else if (ruleActive && ruleShown) {
            if ("low".equals(st.rule)) {
                note = "Back to " + choiceName + " when you charge or go above 20 %.";
            } else {
                note = "Back to " + choiceName + " at 07:00.";
            }
        } else if (ruleActive) {
            note = "Switching to Battery (" + ("low".equals(st.rule) ? "low battery" : "night") + ")…";
        } else if (st.paused) {
            note = "A " + ("low".equals(st.rule) ? "low-battery" : "night")
                    + " rule is active; your pick wins until the rule ends.";
        } else {
            note = "Native kernel profile active.";
        }
        if (s.drift) {
            note += " Another tweaker/script has overridden the live values.";
        }
        statusNote.setText(note);

        liveKnobs.setText("PELT ×" + s.peltMult + " (" + Profiles.halfLife(s.peltMult) + ")"
                + "  ·  vfs_cache_pressure " + s.vfs
                + "\nvmstat " + s.vmstat + " s  ·  dirty_writeback " + Profiles.seconds(s.dirty)
                + "  ·  pelt_rc " + s.peltRc);

        if (s.drift) {
            driftNote.setText("Expected for " + Profiles.NAMES[id] + ":  PELT ×" + Profiles.PELT[id]
                    + " (" + Profiles.halfLife(Profiles.PELT[id]) + "), vfs " + Profiles.VFS[id]
                    + ", vmstat " + Profiles.VMSTAT[id] + " s, dirty " + Profiles.seconds(Profiles.DIRTY[id])
                    + ". Tap Re-apply to restore.");
            driftNote.setVisibility(View.VISIBLE);
            reapplyBtn.setVisibility(View.VISIBLE);
        } else {
            driftNote.setVisibility(View.GONE);
            reapplyBtn.setVisibility(View.GONE);
        }
    }

    void updateTelemetry() {
        Intent b = Live.battery(this);
        float cpu = Live.cpuTemp(this);
        float bt = Live.battTemp(b);
        liveTemps.setText("CPU " + deg(cpu) + "     Battery " + deg(bt));
        String clocks = Live.clocks();
        liveClocks.setText(clocks.isEmpty() ? "—" : clocks);
        int pct = -1;
        int plugged = 0;
        if (b != null) {
            plugged = b.getIntExtra("plugged", 0);
            pct = b.getIntExtra("level", -1);
        }
        float w = Live.watts();
        String power = "";
        if (!Float.isNaN(w)) {
            power = plugged != 0
                    ? String.format(Locale.US, "Charging %.1f W", Math.abs(w))
                    : String.format(Locale.US, "Using %.1f W", Math.abs(w));
        }
        livePower.setText((pct >= 0 ? pct + " %  ·  " : "") + power);
    }

    void updateRows(Profiles.Status s, Automation.State st) {
        int choiceIdx = Profiles.index(st.choice);
        int activeIdx = s.available ? s.profileId : -1;
        int targetIdx = Profiles.index(st.target);
        boolean gameActive = st.game;
        boolean ruleActive = !st.rule.isEmpty() && !st.paused;
        for (int i = 0; i < 4; i++) {
            boolean active = i == activeIdx;
            boolean choice = i == choiceIdx;
            radios[i].setChecked(choice);
            icons[i].setColorFilter(active ? accent : fg2);
            String tag = "";
            if (active) {
                if (gameActive && i == targetIdx) {
                    tag = "Active now • Game";
                } else if (ruleActive && i == targetIdx) {
                    tag = "Active now • " + ("low".equals(st.rule) ? "Low battery" : "Night");
                } else if (st.paused && i == targetIdx) {
                    tag = "Active now • Manual";
                } else if (s.drift) {
                    tag = "Active now • Drift";
                } else {
                    tag = "Active now";
                }
            } else if (choice) {
                if (gameActive || !st.rule.isEmpty()) {
                    tag = (st.paused && !gameActive) ? "Your choice (rule paused)" : "Your choice";
                } else {
                    tag = "Selected";
                }
            }
            tags[i].setText(tag);
            tags[i].setVisibility(tag.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    void updateAutoUi(Automation.State st) {
        updatingUi = true;
        gameAutoSw.setChecked(st.gameAuto);
        lowSw.setChecked(st.lowRule);
        nightSw.setChecked(st.nightRule);
        game144Sw.setChecked(st.game144);
        updatingUi = false;
    }

    void selectProfile(int i) {
        if (busy) return;
        Profiles.Status s = Profiles.readStatus();
        if (!s.available) {
            Toast.makeText(this, "Kernel interface /sys/kernel/aphelion_profile not found", Toast.LENGTH_LONG).show();
            return;
        }
        Automation.migrateIfNeeded(this);
        Automation.setChoice(this, Profiles.IDS[i]);
        Automation.State st = Automation.evaluate(this, true);
        int target = Profiles.index(st.target);
        applyTarget(target, false, "Applying " + Profiles.NAMES[Math.max(0, target)] + "…");
    }

    void reapply() {
        if (busy) return;
        Automation.State st = Automation.evaluate(this, true);
        int target = Profiles.index(st.target);
        if (target < 0) return;
        applyTarget(target, true, "Re-applying " + Profiles.NAMES[target] + "…");
    }

    void applyTarget(int idx, boolean force, String pendingText) {
        if (idx < 0 || busy) return;
        busy = true;
        applyStatus.setVisibility(View.VISIBLE);
        applyStatus.setTextColor(fg2);
        applyStatus.setText(pendingText);
        refreshAll();
        new Thread(() -> {
            Profiles.ApplyResult r = Profiles.apply(idx, force);
            runOnUiThread(() -> {
                busy = false;
                if (destroyed) return;
                applyStatus.setVisibility(View.VISIBLE);
                applyStatus.setTextColor(r.ok ? accent : warn);
                applyStatus.setText(r.message);
                refreshAll();
                if (!r.ok) {
                    showApplyError(r);
                } else {
                    pendingGrantApply = false;
                }
            });
        }, "kp-apply").start();
    }

    void showApplyError(Profiles.ApplyResult r) {
        if (r.rootIssue) {
            rootOk = false;
            rootChecked = true;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(r.rootIssue ? "Root permission needed" : "Could not apply")
                .setMessage(r.message);
        if (r.rootIssue) {
            b.setPositiveButton("Open BakaSU", (d, w) -> {
                pendingGrantApply = true;
                openRootManager();
            });
            b.setNegativeButton("Close", (d, w) -> pendingGrantApply = false);
        } else {
            b.setPositiveButton("OK", null);
        }
        b.show();
        refreshAll();
    }

    void openRootManager() {
        String[] pkgs = {"com.resukisu.resukisu", "me.weishu.kernelsu", "com.topjohnwu.magisk", "io.github.vvb2060.magisk"};
        for (String pkg : pkgs) {
            try {
                Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
                if (launch != null) {
                    startActivity(launch);
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        Toast.makeText(this,
                "Open your KernelSU/BakaSU manager and enable superuser for Aphelion Profiles.",
                Toast.LENGTH_LONG).show();
    }

    View profileRow(int i) {
        LinearLayout row = row();
        ImageView icon = new ImageView(this);
        icon.setImageResource(getResources().getIdentifier(ICONS[i], "drawable", getPackageName()));
        int size = px(40);
        icon.setPadding(px(8), px(8), px(8), px(8));
        GradientDrawable bgShape = new GradientDrawable();
        bgShape.setShape(GradientDrawable.OVAL);
        bgShape.setColor(iconBg);
        icon.setBackground(bgShape);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(size, size);
        iconLp.rightMargin = px(16);
        row.addView(icon, iconLp);
        icons[i] = icon;

        LinearLayout textBox = vtext(Profiles.NAMES[i], DESC[i]);
        tags[i] = text("", 12f, accent, true);
        tags[i].setPadding(0, px(4), 0, 0);
        tags[i].setVisibility(View.GONE);
        textBox.addView(tags[i]);
        row.addView(textBox, new LinearLayout.LayoutParams(0, -2, 1f));

        RadioButton radio = new RadioButton(this);
        radio.setClickable(false);
        radio.setFocusable(false);
        LinearLayout.LayoutParams radioLp = new LinearLayout.LayoutParams(-2, -2);
        radioLp.leftMargin = px(8);
        row.addView(radio, radioLp);
        radios[i] = radio;
        row.setOnClickListener(v -> selectProfile(i));
        return row;
    }

    View switchRow(String title, String sub, final Switch sw, final String key) {
        LinearLayout row = row();
        row.addView(vtext(title, sub), new LinearLayout.LayoutParams(0, -2, 1f));
        sw.setOnCheckedChangeListener((CompoundButton buttonView, boolean checked) -> {
            if (updatingUi) return;
            if (Automation.K_GAME_AUTO.equals(key) && checked
                    && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 91);
            }
            Automation.setRule(this, key, checked);
            refreshAll();
            Automation.triggerCheck(this);
        });
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    LinearLayout cardView() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(card);
        gd.setCornerRadius(px(24));
        ll.setBackground(gd);
        ll.setClipToOutline(true);
        return ll;
    }

    LinearLayout row() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.HORIZONTAL);
        ll.setGravity(16);
        ll.setPadding(px(20), px(16), px(16), px(16));
        ll.setMinimumHeight(px(64));
        ll.setClickable(true);
        ll.setBackground(new RippleDrawable(ColorStateList.valueOf(divider), null, mask()));
        return ll;
    }

    Drawable mask() {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(0xFFFFFFFF);
        return gd;
    }

    LinearLayout vtext(String title, String sub) {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.addView(text(title, 17f, fg, false));
        TextView tv = text(sub, 13f, fg2, false);
        tv.setPadding(0, px(2), 0, 0);
        tv.setLineSpacing(0f, 1.1f);
        ll.addView(tv);
        return ll;
    }

    View div() {
        View v = new View(this);
        v.setBackgroundColor(divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, px(0.7f)));
        lp.leftMargin = px(76);
        lp.rightMargin = px(20);
        v.setLayoutParams(lp);
        return v;
    }

    View div0() {
        View v = div();
        ((LinearLayout.LayoutParams) v.getLayoutParams()).leftMargin = px(20);
        return v;
    }

    TextView header(String title) {
        TextView tv = text(title, 14f, accent, true);
        tv.setPadding(px(20), px(24), 0, px(8));
        return tv;
    }

    LinearLayout.LayoutParams lp(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = px(top);
        return lp;
    }

    TextView text(String value, float size, int color, boolean medium) {
        TextView tv = new TextView(this);
        tv.setText(value);
        tv.setTextSize(size);
        tv.setTextColor(color);
        tv.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", medium ? Typeface.BOLD : Typeface.NORMAL));
        return tv;
    }

    TextView pillButton(String label) {
        TextView tv = text(label, 14f, accent, true);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(px(22));
        gd.setStroke(Math.max(1, px(1)), accent);
        gd.setColor(0x00000000);
        tv.setBackground(gd);
        tv.setPadding(px(18), px(9), px(18), px(9));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    static String deg(float value) {
        return Float.isNaN(value) ? "—" : String.format(Locale.US, "%.0f °C", value);
    }

    static String kernel() {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/version"))) {
            String line = br.readLine();
            if (line == null) return "?";
            String[] parts = line.split(" ");
            return parts.length > 2 ? parts[2] : "?";
        } catch (Throwable t) {
            return "?";
        }
    }
}
