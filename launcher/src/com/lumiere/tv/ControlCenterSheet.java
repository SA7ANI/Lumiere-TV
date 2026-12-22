package com.lumiere.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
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
 * tvOS 27-inspired Liquid Glass Control Center: compact floating concentric glass sheet
 * using Finish.dock refraction, live clock + profile header, RAM meter pill, and a 3x2
 * grid of rounded Liquid Glass quick tiles that all fit on screen with zero scrolling.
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

    private TextView ramSub;
    private View ramFill;
    private FrameLayout eveningCircle;
    private TextView eveningLbl;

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
        scrim.setBackgroundColor(0x6605080F);
        scrim.setAlpha(0f);
        scrim.setOnClickListener(v -> hide());

        // Outer concentric Liquid Glass capsule (matches dock's live shader)
        sheet = new FrameLayout(act);
        sheet.setBackground(Finish.dock(sheet, V.dpf(30), V.shape(0xCC111724, 30, 0x38FFFFFF)));
        sheet.setElevation(V.dpf(24));
        sheet.setClipChildren(false);
        sheet.setClipToPadding(false);

        LinearLayout col = U.col(act);
        col.setPadding(V.dp(20), V.dp(18), V.dp(20), V.dp(20));
        col.setClipChildren(false);
        col.setClipToPadding(false);

        // tvOS 27 Header: Large crisp time on left, Profile glass pill on right
        LinearLayout hdr = U.row(act);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        String clockStr = DateFormat.getTimeFormat(act).format(new Date());
        TextView clockTv = V.text(act, clockStr, 22, 700, V.TEXT);
        clockTv.setShadowLayer(V.dpf(6), 0, V.dpf(1), 0x80000000);
        hdr.addView(clockTv, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

        LinearLayout profPill = U.row(act);
        profPill.setGravity(Gravity.CENTER_VERTICAL);
        profPill.setPadding(V.dp(10), V.dp(5), V.dp(12), V.dp(5));
        profPill.setBackground(V.shape(0x22FFFFFF, 16, 0x30FFFFFF));
        Icon userIc = new Icon(act, Icon.USER);
        userIc.setColor(V.TEXT);
        profPill.addView(userIc, new LinearLayout.LayoutParams(V.dp(13), V.dp(13)));
        TextView profTv = V.text(act, Profiles.active(act).name, 11.5f, 700, V.TEXT);
        LinearLayout.LayoutParams ptp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        ptp.leftMargin = V.dp(6);
        profPill.addView(profTv, ptp);
        hdr.addView(profPill);
        col.addView(hdr, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        // Top 2-column Memory & Boost Liquid Glass pills
        LinearLayout memRow = U.row(act);
        memRow.setClipChildren(false);
        memRow.setClipToPadding(false);
        View recentsPill = ramPill();
        View boostPill = actionPill(Icon.STORAGE, Tr.s(R.string.cc_boost), Tr.s(R.string.cc_boost_sub), this::quickBoost);
        memRow.addView(recentsPill, new LinearLayout.LayoutParams(0, V.dp(66), 1.15f));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, V.dp(66), 0.85f);
        bp.leftMargin = V.dp(10);
        memRow.addView(boostPill, bp);
        LinearLayout.LayoutParams mrp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        mrp.topMargin = V.dp(16);
        col.addView(memRow, mrp);

        // 3x2 tvOS 27 Circular Liquid Glass Quick-Control Grid (all fit on screen cleanly)
        LinearLayout grid1 = U.row(act);
        grid1.setClipChildren(false);
        grid1.setClipToPadding(false);
        final FrameLayout[] eveC = new FrameLayout[1];
        final TextView[] eveL = new TextView[1];
        boolean eveOn = U.prefs(act).getBoolean("evening", true);
        View eveningBtn = glassCircleTile(Icon.SUN, Tr.s(R.string.set_layout_evening), eveOn, eveC, eveL, () -> {
            host.toggleEvening();
            boolean now = U.prefs(act).getBoolean("evening", true);
            styleCircle(eveningCircle, now, eveningCircle.isFocused());
            if (eveningLbl != null) eveningLbl.setTextColor(now ? V.TEXT : U.alpha(V.TEXT, 0.78f));
        });
        eveningCircle = eveC[0];
        eveningLbl = eveL[0];

        boolean sleepOn = U.prefs(act).getLong("sleep_at_ms", 0L) > System.currentTimeMillis();
        View sleepBtn = glassCircleTile(Icon.MOON, Tr.s(R.string.hm_sleep_timer), sleepOn, null, null, () -> {
            hide();
            host.openSleepMenu();
        });
        View ambientBtn = glassCircleTile(Icon.WALL, Tr.s(R.string.remote_job_ambient), false, null, null, () -> {
            hide();
            host.enterAmbient();
        });
        addTriplet(col, grid1, eveningBtn, sleepBtn, ambientBtn, 16);

        LinearLayout grid2 = U.row(act);
        grid2.setClipChildren(false);
        grid2.setClipToPadding(false);
        View wifiBtn = glassCircleTile(Icon.SLIDERS, Tr.s(R.string.hm_quick_wifi), false, null, null, () -> {
            hide();
            Apps.start(act, new Intent(Settings.ACTION_WIFI_SETTINGS));
        });
        View btBtn = glassCircleTile(Icon.HDMI, Tr.s(R.string.cc_bluetooth), false, null, null, () -> {
            hide();
            Apps.start(act, new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        });
        View tvBtn = glassCircleTile(Icon.GEAR, Tr.s(R.string.remote_job_tv_settings), false, null, null, () -> {
            hide();
            Apps.start(act, new Intent(Settings.ACTION_SETTINGS));
        });
        addTriplet(col, grid2, wifiBtn, btBtn, tvBtn, 14);

        sheet.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));

        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(V.dp(376), U.WRAP, Gravity.TOP | Gravity.END);
        sp.setMargins(0, V.dp(24), V.dp(26), 0);
        scrim.addView(sheet, sp);
        root.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        sheet.setAlpha(0f);
        sheet.setTranslationX(V.dpf(36));
        scrim.animate().alpha(1f).setDuration(180).start();
        sheet.animate().alpha(1f).translationX(0f).setDuration(200).setInterpolator(new DecelerateInterpolator()).start();
        recentsPill.post(recentsPill::requestFocus);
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

    private View ramPill() {
        LinearLayout p = U.col(act);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setFocusable(true);
        p.setFocusableInTouchMode(true);
        p.setPadding(V.dp(14), V.dp(10), V.dp(14), V.dp(10));
        p.setBackground(Finish.dock(p, V.dpf(20), V.shape(0x1EFFFFFF, 20, 0x30FFFFFF)));

        TextView tv = V.text(act, Tr.s(R.string.rec_title), 12.5f, 700, V.TEXT);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        p.addView(tv);

        ramSub = V.text(act, ramSummary(), 10.5f, 500, U.alpha(V.TEXT, 0.78f));
        ramSub.setMaxLines(1);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        sp.topMargin = V.dp(2);
        p.addView(ramSub, sp);

        FrameLayout track = new FrameLayout(act);
        track.setBackground(V.shape(0x2EFFFFFF, 2.5f, 0));
        V.round(track, 2.5f);
        ramFill = new View(act);
        int pct = ramPct();
        int col = pct >= 85 ? 0xFFFF5A5F : (pct >= 65 ? 0xFFF5A623 : 0xFF34D399);
        ramFill.setBackground(V.shape(col, 2.5f, 0));
        ramFill.setPivotX(0);
        ramFill.setScaleX(Math.max(0.05f, pct / 100f));
        track.addView(ramFill, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.MATCH, V.dp(4));
        tp.topMargin = V.dp(6);
        p.addView(track, tp);

        p.setOnFocusChangeListener((v, has) -> {
            p.setBackground(has ? Finish.card(p, V.dpf(20), true, V.shape(0x32FFFFFF, 20, 0x78FFFFFF))
                    : Finish.dock(p, V.dpf(20), V.shape(0x1EFFFFFF, 20, 0x30FFFFFF)));
            p.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(V.FOCUS_MS).start();
        });
        p.setOnClickListener(v -> {
            hide();
            act.startActivity(new Intent(act, RecentsActivity.class));
        });
        return p;
    }

    private View actionPill(int iconType, String title, String sub, Runnable onClick) {
        LinearLayout p = U.col(act);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setFocusable(true);
        p.setFocusableInTouchMode(true);
        p.setPadding(V.dp(14), V.dp(10), V.dp(14), V.dp(10));
        p.setBackground(Finish.dock(p, V.dpf(20), V.shape(0x1EFFFFFF, 20, 0x30FFFFFF)));

        LinearLayout top = U.row(act);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Icon ic = new Icon(act, iconType);
        ic.setColor(V.TEXT);
        top.addView(ic, new LinearLayout.LayoutParams(V.dp(14), V.dp(14)));
        TextView tv = V.text(act, title, 12.5f, 700, V.TEXT);
        tv.setMaxLines(1);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        tp.leftMargin = V.dp(6);
        top.addView(tv, tp);
        p.addView(top);

        TextView sv = V.text(act, sub, 10.5f, 500, U.alpha(V.TEXT, 0.72f));
        sv.setMaxLines(1);
        sv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        sp.topMargin = V.dp(4);
        p.addView(sv, sp);

        p.setOnFocusChangeListener((v, has) -> {
            p.setBackground(has ? Finish.card(p, V.dpf(20), true, V.shape(0x32FFFFFF, 20, 0x78FFFFFF))
                    : Finish.dock(p, V.dpf(20), V.shape(0x1EFFFFFF, 20, 0x30FFFFFF)));
            p.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(V.FOCUS_MS).start();
        });
        p.setOnClickListener(v -> onClick.run());
        return p;
    }

    private void addTriplet(LinearLayout col, LinearLayout row, View a, View b, View c, int topDp) {
        row.addView(a, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
        bp.leftMargin = V.dp(10);
        row.addView(b, bp);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
        cp.leftMargin = V.dp(10);
        row.addView(c, cp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        rp.topMargin = V.dp(topDp);
        col.addView(row, rp);
    }

    private View glassCircleTile(int iconType, String label, boolean active, FrameLayout[] circleOut, TextView[] lblOut, Runnable onClick) {
        LinearLayout slot = U.col(act);
        slot.setGravity(Gravity.CENTER_HORIZONTAL);
        slot.setFocusable(true);
        slot.setFocusableInTouchMode(true);
        slot.setClipChildren(false);
        slot.setClipToPadding(false);

        final FrameLayout circle = new FrameLayout(act);
        styleCircle(circle, active, false);
        Icon ic = new Icon(act, iconType);
        ic.setColor(V.TEXT);
        FrameLayout.LayoutParams icP = new FrameLayout.LayoutParams(V.dp(22), V.dp(22));
        icP.gravity = Gravity.CENTER;
        circle.addView(ic, icP);
        slot.addView(circle, new LinearLayout.LayoutParams(V.dp(60), V.dp(60)));
        if (circleOut != null) circleOut[0] = circle;

        TextView tv = V.text(act, label, 11, 600, active ? V.TEXT : U.alpha(V.TEXT, 0.78f));
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        tp.topMargin = V.dp(7);
        slot.addView(tv, tp);
        if (lblOut != null) lblOut[0] = tv;

        slot.setOnFocusChangeListener((v, has) -> {
            boolean curActive = (circle == eveningCircle) ? U.prefs(act).getBoolean("evening", true) : active;
            styleCircle(circle, curActive, has);
            tv.setTextColor(has || curActive ? V.TEXT : U.alpha(V.TEXT, 0.78f));
            circle.animate().scaleX(has ? 1.10f : 1f).scaleY(has ? 1.10f : 1f).setDuration(V.FOCUS_MS).start();
        });
        slot.setOnClickListener(v -> onClick.run());
        return slot;
    }

    private void styleCircle(FrameLayout circle, boolean active, boolean focused) {
        if (circle == null) return;
        int fill = active ? U.alpha(V.cinemaAccent(), 0.42f) : (focused ? 0x34FFFFFF : 0x1EFFFFFF);
        int stroke = focused ? 0x80FFFFFF : (active ? U.alpha(V.cinemaAccent(), 0.70f) : 0x30FFFFFF);
        GradientDrawable gd = V.shape(fill, 30, stroke);
        circle.setBackground(focused ? Finish.card(circle, V.dpf(30), true, gd) : Finish.dock(circle, V.dpf(30), gd));
        circle.setElevation(V.dpf(focused ? 12 : 2));
    }

    private int ramPct() {
        ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return 0;
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        long total = Math.max(1L, mi.totalMem >> 20);
        long avail = Math.max(0L, mi.availMem >> 20);
        return Math.round((total - avail) * 100f / total);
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

    private void quickBoost() {
        U.IO.execute(() -> {
            long freedKb = MemStats.freeUp(act.getApplicationContext());
            MemStats.trimCaches(act.getApplicationContext());
            U.MAIN.post(() -> {
                if (act.isFinishing() || act.isDestroyed()) return;
                if (ramSub != null) ramSub.setText(ramSummary());
                if (ramFill != null) ramFill.setScaleX(Math.max(0.05f, ramPct() / 100f));
                String msg = freedKb >= 1024 ? Tr.s(R.string.rec_freed, MemStats.mb(freedKb)) : Tr.s(R.string.rec_cleared);
                Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
            });
        });
    }
}
