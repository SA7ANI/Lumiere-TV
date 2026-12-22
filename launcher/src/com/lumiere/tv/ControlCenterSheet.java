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
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Date;
import java.util.Locale;

/**
 * Lumiere-native Control Center drawer: matches SettingsActivity & GlassMenu Cinema Glass aesthetics
 * with tracked accent section headers, monochrome icons, and right-aligned value/toggle pills.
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

    private TextView ramVal, eveningVal;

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
        sheet.setBackground(Finish.panel(sheet, V.dpf(24), V.shape(0xEB101520, 24, 0x33FFFFFF)));
        sheet.setElevation(V.dpf(24));

        ScrollView scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);

        LinearLayout col = U.col(act);
        col.setPadding(V.dp(22), V.dp(20), V.dp(22), V.dp(22));
        col.setClipChildren(false);
        col.setClipToPadding(false);

        // Lumiere eyebrow + header
        LinearLayout eye = U.row(act);
        eye.setGravity(Gravity.CENTER_VERTICAL);
        Icon star = new Icon(act, Icon.LUMIERE_STAR);
        star.setColor(V.cinemaAccent());
        eye.addView(star, new LinearLayout.LayoutParams(V.dp(12), V.dp(12)));
        TextView brand = V.text(act, "LUMIERE", 10, 700, V.cinemaAccent());
        brand.setLetterSpacing(0.16f);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        bp.leftMargin = V.dp(6);
        eye.addView(brand, bp);
        col.addView(eye);

        LinearLayout hdr = U.row(act);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = V.text(act, Tr.s(R.string.cc_title), 20, 800, V.TEXT);
        hdr.addView(title, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        String clockStr = DateFormat.getTimeFormat(act).format(new Date());
        TextView meta = V.text(act, Profiles.active(act).name + "  \u00b7  " + clockStr,
                11.5f, 600, U.alpha(V.TEXT, 0.72f));
        hdr.addView(meta);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        hp.topMargin = V.dp(4);
        col.addView(hdr, hp);

        // Section 1: System & Memory
        section(col, "SYSTEM & MEMORY", true);
        final TextView[] ramOut = new TextView[1];
        View recentsRow = row(Icon.APPS, Tr.s(R.string.rec_title), ramSummary() + "  \u203a", ramOut, () -> {
            hide();
            act.startActivity(new Intent(act, RecentsActivity.class));
        });
        ramVal = ramOut[0];
        col.addView(recentsRow, rowLp(false));

        View boostRow = row(Icon.STORAGE, Tr.s(R.string.cc_boost), Tr.s(R.string.cc_boost_sub) + "  \u203a", null, this::quickBoost);
        col.addView(boostRow, rowLp(true));

        // Section 2: Display & Timer
        section(col, "DISPLAY & TIMER", false);
        final TextView[] eveOut = new TextView[1];
        View eveningRow = row(Icon.SUN, Tr.s(R.string.set_layout_evening), eveningSummary(), eveOut, () -> {
            host.toggleEvening();
            if (eveningVal != null) eveningVal.setText(eveningSummary());
        });
        eveningVal = eveOut[0];
        col.addView(eveningRow, rowLp(false));

        View sleepRow = row(Icon.MOON, Tr.s(R.string.hm_sleep_timer), sleepSummary() + "  \u203a", null, () -> {
            hide();
            host.openSleepMenu();
        });
        col.addView(sleepRow, rowLp(true));

        View ambientRow = row(Icon.WALL, Tr.s(R.string.remote_job_ambient), Tr.s(R.string.cc_ambient_sub) + "  \u203a", null, () -> {
            hide();
            host.enterAmbient();
        });
        col.addView(ambientRow, rowLp(true));

        // Section 3: TV Shortcuts
        section(col, "TV SHORTCUTS", false);
        View wifiRow = row(Icon.SLIDERS, Tr.s(R.string.hm_quick_wifi), "\u203a", null, () -> {
            hide();
            Apps.start(act, new Intent(Settings.ACTION_WIFI_SETTINGS));
        });
        col.addView(wifiRow, rowLp(false));

        View btRow = row(Icon.HDMI, Tr.s(R.string.cc_bluetooth), "\u203a", null, () -> {
            hide();
            Apps.start(act, new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        });
        col.addView(btRow, rowLp(true));

        View tvRow = row(Icon.GEAR, Tr.s(R.string.remote_job_tv_settings), "\u203a", null, () -> {
            hide();
            Apps.start(act, new Intent(Settings.ACTION_SETTINGS));
        });
        col.addView(tvRow, rowLp(true));

        scroll.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
        sheet.addView(scroll, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(V.dp(370), U.WRAP, Gravity.TOP | Gravity.END);
        sp.setMargins(0, V.dp(22), V.dp(24), V.dp(22));
        scrim.addView(sheet, sp);
        root.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        sheet.setAlpha(0f);
        sheet.setTranslationX(V.dpf(36));
        scrim.animate().alpha(1f).setDuration(180).start();
        sheet.animate().alpha(1f).translationX(0f).setDuration(200).setInterpolator(new DecelerateInterpolator()).start();
        recentsRow.post(recentsRow::requestFocus);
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

    private void section(LinearLayout col, String label, boolean first) {
        TextView s = V.text(act, label, 10, 700, V.cinemaAccent());
        s.setLetterSpacing(0.14f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        p.topMargin = V.dp(first ? 14 : 16);
        p.bottomMargin = V.dp(6);
        col.addView(s, p);
    }

    private LinearLayout.LayoutParams rowLp(boolean gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        if (gap) p.topMargin = V.dp(6);
        return p;
    }

    private View row(int iconType, String title, String value, TextView[] valOut, Runnable onClick) {
        LinearLayout r = U.row(act);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setFocusable(true);
        r.setFocusableInTouchMode(true);
        r.setPadding(V.dp(14), V.dp(11), V.dp(14), V.dp(11));
        final GradientDrawable idleBg = V.shape(0x14FFFFFF, 14, 0x22FFFFFF);
        r.setBackground(idleBg);

        Icon ic = new Icon(act, iconType);
        ic.setColor(U.alpha(V.TEXT, 0.88f));
        r.addView(ic, new LinearLayout.LayoutParams(V.dp(17), V.dp(17)));

        TextView tv = V.text(act, title, 13.5f, 600, V.TEXT);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
        tp.leftMargin = V.dp(12);
        r.addView(tv, tp);

        TextView vv = V.text(act, value, 12, 600, U.alpha(V.TEXT, 0.70f));
        vv.setMaxLines(1);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        vp.leftMargin = V.dp(10);
        r.addView(vv, vp);
        if (valOut != null) valOut[0] = vv;

        r.setOnFocusChangeListener((v, has) -> {
            r.setBackground(has ? V.cinemaSurface(true, 14) : idleBg);
            vv.setTextColor(has ? V.TEXT : U.alpha(V.TEXT, 0.70f));
            r.animate().scaleX(has ? 1.025f : 1f).scaleY(has ? 1.025f : 1f).setDuration(V.FOCUS_MS).start();
        });
        r.setOnClickListener(v -> onClick.run());
        return r;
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
                if (ramVal != null) ramVal.setText(ramSummary() + "  \u203a");
                String msg = freedKb >= 1024 ? Tr.s(R.string.rec_freed, MemStats.mb(freedKb)) : Tr.s(R.string.rec_cleared);
                Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
            });
        });
    }
}
