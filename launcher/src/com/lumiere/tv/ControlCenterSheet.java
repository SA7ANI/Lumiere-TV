package com.lumiere.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Date;
import java.util.Locale;

/**
 * tvOS-style floating Control Center: compact Liquid Glass drawer with icon-badged quick tiles
 * for Recent apps & RAM, Boost RAM, Sleep timer, Ambient mode, Evening mode, Wi-Fi, Bluetooth,
 * and TV settings.
 */
final class ControlCenterSheet {
    interface Host {
        void openSleepMenu();
        void enterAmbient();
        void toggleEvening();
        void onControlCenterClosed();
    }

    private final Activity act;
    private final FrameLayout root;
    private final Host host;
    private FrameLayout scrim, sheet;
    private View returnFocus;
    private boolean open;

    private TextView ramSub, eveningSub;

    ControlCenterSheet(Activity act, FrameLayout root, Host host) {
        this.act = act;
        this.root = root;
        this.host = host;
    }

    boolean isOpen() { return open; }

    void show() {
        if (open) return;
        returnFocus = act.getCurrentFocus();
        open = true;

        scrim = new FrameLayout(act);
        scrim.setBackgroundColor(0x88060910);
        scrim.setAlpha(0f);
        scrim.setOnClickListener(v -> hide());

        sheet = new FrameLayout(act);
        sheet.setBackground(Finish.panel(sheet, V.dpf(26), V.shape(0xE0101622, 26, 0x38FFFFFF)));
        sheet.setElevation(V.dpf(22));
        sheet.setClipChildren(false);
        sheet.setClipToPadding(false);

        LinearLayout col = U.col(act);
        col.setPadding(V.dp(18), V.dp(18), V.dp(18), V.dp(18));
        col.setClipChildren(false);
        col.setClipToPadding(false);

        // Compact tvOS header: Control Center + Profile + Clock
        LinearLayout hdr = U.row(act);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = V.text(act, Tr.s(R.string.cc_title), 17, 800, V.TEXT);
        hdr.addView(title, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

        String clockStr = DateFormat.getTimeFormat(act).format(new Date());
        TextView timePill = V.text(act, Profiles.active(act).name + "  \u00b7  " + clockStr,
                11, 600, U.alpha(V.TEXT, 0.78f));
        timePill.setPadding(V.dp(10), V.dp(4), V.dp(10), V.dp(4));
        timePill.setBackground(V.shape(0x1EFFFFFF, 12, 0x24FFFFFF));
        hdr.addView(timePill);
        col.addView(hdr, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        // 2x4 tvOS Quick Tiles Grid
        final TextView[] ramOut = new TextView[1];
        View recentsTile = tile(Icon.APPS, Profiles.PALETTE[1], Tr.s(R.string.rec_title), ramSummary(), ramOut, () -> {
            hide();
            act.startActivity(new Intent(act, RecentsActivity.class));
        });
        ramSub = ramOut[0];
        View boostTile = tile(Icon.LUMIERE_STAR, Profiles.PALETTE[2], Tr.s(R.string.cc_boost),
                Tr.s(R.string.cc_boost_sub), null, this::quickBoost);
        addPair(col, recentsTile, boostTile);

        View sleepTile = tile(Icon.MOON, Profiles.PALETTE[0], Tr.s(R.string.hm_sleep_timer),
                sleepSummary(), null, () -> {
                    hide();
                    host.openSleepMenu();
                });
        View ambientTile = tile(Icon.WALL, Profiles.PALETTE[3], Tr.s(R.string.remote_job_ambient),
                Tr.s(R.string.cc_ambient_sub), null, () -> {
                    hide();
                    host.enterAmbient();
                });
        addPair(col, sleepTile, ambientTile);

        final TextView[] eveOut = new TextView[1];
        View eveningTile = tile(Icon.SUN, 0xFFF5A623, Tr.s(R.string.set_layout_evening),
                eveningSummary(), eveOut, () -> {
                    host.toggleEvening();
                    if (eveningSub != null) eveningSub.setText(eveningSummary());
                });
        eveningSub = eveOut[0];
        View wifiTile = tile(Icon.SLIDERS, 0xFF38BDF8, Tr.s(R.string.hm_quick_wifi),
                Tr.s(R.string.cc_settings_sub), null, () -> {
                    hide();
                    Apps.start(act, new Intent(Settings.ACTION_WIFI_SETTINGS));
                });
        addPair(col, eveningTile, wifiTile);

        View btTile = tile(Icon.HDMI, 0xFF818CF8, Tr.s(R.string.cc_bluetooth),
                Tr.s(R.string.cc_settings_sub), null, () -> {
                    hide();
                    Apps.start(act, new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                });
        View tvTile = tile(Icon.GEAR, 0xFF94A3B8, Tr.s(R.string.remote_job_tv_settings),
                Tr.s(R.string.cc_settings_sub), null, () -> {
                    hide();
                    Apps.start(act, new Intent(Settings.ACTION_SETTINGS));
                });
        addPair(col, btTile, tvTile);

        sheet.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));

        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(V.dp(376), U.WRAP, Gravity.TOP | Gravity.END);
        sp.setMargins(0, V.dp(24), V.dp(26), 0);
        scrim.addView(sheet, sp);
        root.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        sheet.setAlpha(0f);
        sheet.setTranslationX(V.dpf(36));
        scrim.animate().alpha(1f).setDuration(180).start();
        sheet.animate().alpha(1f).translationX(0f).setDuration(200).setInterpolator(new DecelerateInterpolator()).start();
        recentsTile.post(recentsTile::requestFocus);
    }

    boolean handleBack() {
        if (!open) return false;
        hide();
        return true;
    }

    void hide() {
        if (!open) return;
        open = false;
        final FrameLayout s = scrim;
        scrim = null;
        sheet = null;
        if (s != null) {
            s.animate().alpha(0f).setDuration(150).withEndAction(() -> root.removeView(s)).start();
        }
        if (returnFocus != null) returnFocus.post(returnFocus::requestFocus);
        host.onControlCenterClosed();
    }

    private void addPair(LinearLayout col, View a, View b) {
        LinearLayout row = U.row(act);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.addView(a, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
        bp.leftMargin = V.dp(10);
        row.addView(b, bp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        rp.topMargin = V.dp(12);
        col.addView(row, rp);
    }

    private View tile(int iconType, int accent, String title, String sub, TextView[] subOut, Runnable onClick) {
        LinearLayout t = U.col(act);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setPadding(V.dp(13), V.dp(11), V.dp(13), V.dp(12));
        t.setBackground(V.shape(0x16FFFFFF, 18, 0x26FFFFFF));

        LinearLayout top = U.row(act);
        top.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout badge = new FrameLayout(act);
        badge.setBackground(V.shape(U.alpha(accent, 0.24f), 10, U.alpha(accent, 0.42f)));
        Icon ic = new Icon(act, iconType);
        ic.setColor(V.TEXT);
        FrameLayout.LayoutParams icP = new FrameLayout.LayoutParams(V.dp(15), V.dp(15));
        icP.gravity = Gravity.CENTER;
        badge.addView(ic, icP);
        top.addView(badge, new LinearLayout.LayoutParams(V.dp(28), V.dp(28)));
        t.addView(top, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        TextView tv = V.text(act, title, 12.5f, 700, V.TEXT);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        tp.topMargin = V.dp(6);
        t.addView(tv, tp);

        TextView sv = V.text(act, sub, 10.5f, 500, U.alpha(V.TEXT, 0.68f));
        sv.setMaxLines(1);
        sv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams svp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        svp.topMargin = V.dp(2);
        t.addView(sv, svp);
        if (subOut != null) subOut[0] = sv;

        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(V.shape(has ? 0x2EFFFFFF : 0x16FFFFFF, 18, has ? 0x78FFFFFF : 0x26FFFFFF));
            t.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f).setDuration(V.FOCUS_MS).start();
        });
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    private String ramSummary() {
        ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return "--";
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        long total = Math.max(1L, mi.totalMem >> 20);
        long avail = Math.max(0L, mi.availMem >> 20);
        int pct = Math.round((total - avail) * 100f / total);
        return pct + "% \u00b7 " + (avail >= 1024 ? String.format(Locale.US, "%.1f GB", avail / 1024f) : avail + " MB") + " free";
    }

    private String sleepSummary() {
        long at = U.prefs(act).getLong("sleep_at_ms", 0L);
        return at > System.currentTimeMillis() ? Tr.s(R.string.on) : Tr.s(R.string.off);
    }

    private String eveningSummary() {
        SharedPreferences p = U.prefs(act);
        return p.getBoolean("evening", true) ? Tr.s(R.string.on) : Tr.s(R.string.off);
    }

    private void quickBoost() {
        U.IO.execute(() -> {
            long freedKb = MemStats.freeUp(act.getApplicationContext());
            MemStats.trimCaches(act.getApplicationContext());
            U.MAIN.post(() -> {
                if (act.isFinishing() || act.isDestroyed()) return;
                if (ramSub != null) ramSub.setText(ramSummary());
                String msg = freedKb >= 1024 ? Tr.s(R.string.rec_freed, MemStats.mb(freedKb)) : Tr.s(R.string.rec_cleared);
                Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
            });
        });
    }
}
