package com.lumiere.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Apple tvOS-style bento Control Center dropdown: anchored below the top-bar button,
 * with a large Power Off / Sleep tile on the top-left, Wi-Fi & Evening pills on top-right,
 * Recent apps & Sleep timer pills in the middle, and 4 compact icon tiles at the bottom.
 */
final class ControlCenterSheet {
    interface Host {
        void openSleepMenu();
        void enterAmbient();
        void toggleEvening();
        void openLumiereSettings();
        void onRamChanged();
        void onControlCenterClosed();
    }

    private final Activity act;
    private final FrameLayout root;
    private final Host host;
    private FrameLayout scrim, sheet;
    private View returnFocus;
    private boolean open;

    private TextView ramSub, eveningSub, focusHint;
    private View ramFillBar;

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

        scrim = new FrameLayout(act) {
            @Override public View focusSearch(View focused, int direction) {
                View next = android.view.FocusFinder.getInstance().findNextFocus(this, focused, direction);
                return next != null ? next : focused;
            }
        };
        scrim.setBackgroundColor(0x00000000);
        scrim.setClipChildren(false);
        scrim.setClipToPadding(false);
        scrim.setAlpha(0f);
        scrim.setOnClickListener(v -> hide());

        sheet = new FrameLayout(act);
        final View glassBg = new View(act);
        glassBg.setBackground(Finish.dock(glassBg, V.dpf(26), new Glass.Panel(glassBg, V.dp(26) / U.k, 0x780C1018, 210)));
        if (Finish.kind == Finish.LIQUID_GLASS) glassBg.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        sheet.addView(glassBg, new FrameLayout.LayoutParams(0, 0));
        sheet.setElevation(0f);
        sheet.setClipChildren(false);
        sheet.setClipToPadding(false);

        LinearLayout col = U.col(act);
        col.setPadding(V.dp(12), V.dp(12), V.dp(12), V.dp(12));
        col.setClipChildren(false);
        col.setClipToPadding(false);

        // 1. Top Bento Row: Large Power Off (left 1x2) + Wi-Fi & Evening stacked (right 2x1)
        LinearLayout topRow = U.row(act);
        topRow.setClipChildren(false);
        topRow.setClipToPadding(false);

        View powerTile = powerOffTile();
        topRow.addView(powerTile, new LinearLayout.LayoutParams(0, V.dp(132), 1f));

        LinearLayout rightStack = U.col(act);
        rightStack.setClipChildren(false);
        rightStack.setClipToPadding(false);

        View wifiTile = wideTile(new WifiGlyph(act), 0xFF38BDF8, Tr.s(R.string.hm_quick_wifi), wifiSummary(), null, () -> {
            hide();
            Apps.start(act, new Intent(Settings.ACTION_WIFI_SETTINGS));
        });
        wifiTile.setOnLongClickListener(v -> {
            hide();
            Apps.start(act, new Intent(Settings.ACTION_SOUND_SETTINGS));
            return true;
        });
        rightStack.addView(wifiTile, new LinearLayout.LayoutParams(U.MATCH, V.dp(61)));

        final TextView[] eveOut = new TextView[1];
        View eveningTile = wideTile(Icon.SUN, 0xFF34D399, Tr.s(R.string.set_layout_evening), eveningSummary(), eveOut, () -> {
            host.toggleEvening();
            if (eveningSub != null) eveningSub.setText(eveningSummary());
        });
        eveningSub = eveOut[0];
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(U.MATCH, V.dp(61));
        ep.topMargin = V.dp(10);
        rightStack.addView(eveningTile, ep);

        LinearLayout.LayoutParams rsp = new LinearLayout.LayoutParams(0, V.dp(132), 1f);
        rsp.leftMargin = V.dp(10);
        topRow.addView(rightStack, rsp);
        col.addView(topRow, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        // 2. Middle Bento Row: Recent apps & RAM + Sleep timer
        LinearLayout midRow = U.row(act);
        midRow.setClipChildren(false);
        midRow.setClipToPadding(false);

        final TextView[] ramOut = new TextView[1];
        View recentsTile = wideTile(Icon.APPS, 0xFF60A5FA, Tr.s(R.string.rec_recent_tag) + " & RAM", ramSummary(), ramOut, () -> {
            hide();
            act.startActivity(new Intent(act, RecentsActivity.class));
        });
        ramSub = ramOut[0];
        if (ramSub != null && ramSub.getParent() instanceof LinearLayout) {
            LinearLayout tx = (LinearLayout) ramSub.getParent();
            FrameLayout track = new FrameLayout(act);
            track.setBackground(V.shape(0x28FFFFFF, 2, 0));
            ramFillBar = new View(act);
            ramFillBar.setPivotX(0);
            track.addView(ramFillBar, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.MATCH, V.dp(3));
            tp.topMargin = V.dp(3);
            tx.addView(track, tp);
            refreshRam();
        }
        midRow.addView(recentsTile, new LinearLayout.LayoutParams(0, V.dp(62), 1f));

        View sleepTile = wideTile(Icon.MOON, 0xFF2DD4BF, Tr.s(R.string.hm_sleep_timer), sleepSummary(), null, () -> {
            hide();
            host.openSleepMenu();
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, V.dp(62), 1f);
        slp.leftMargin = V.dp(10);
        midRow.addView(sleepTile, slp);

        LinearLayout.LayoutParams mrp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        mrp.topMargin = V.dp(10);
        col.addView(midRow, mrp);

        // 3. Bottom Bento Row: 4 compact square icon tiles (Boost, Ambient, Bluetooth, Settings)
        LinearLayout botRow = U.row(act);
        botRow.setClipChildren(false);
        botRow.setClipToPadding(false);

        View boostBtn = miniIconTile(new BoltGlyph(act), Tr.s(R.string.cc_boost), this::quickBoost);
        View ambientBtn = miniIconTile(iconView(Icon.WALL), Tr.s(R.string.remote_job_ambient), () -> {
            hide();
            host.enterAmbient();
        });
        View btBtn = miniIconTile(new BluetoothGlyph(act), Tr.s(R.string.cc_bluetooth), () -> {
            hide();
            if (!Apps.start(act, new Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                    && !Apps.start(act, new Intent().setClassName("com.android.tv.settings", "com.android.tv.settings.slice.SliceActivity")
                            .putExtra("slice_uri", "content://com.android.tv.settings.accessories.sliceprovider/general"))) {
                Apps.start(act, new Intent(Settings.ACTION_SETTINGS));
            }
        });
        View gearBtn = miniIconTile(iconView(Icon.GEAR), Tr.s(R.string.hm_settings), () -> {
            hide();
            host.openLumiereSettings();
        });
        gearBtn.setOnLongClickListener(v -> {
            hide();
            Apps.start(act, new Intent(Settings.ACTION_SETTINGS));
            return true;
        });

        botRow.addView(boostBtn, new LinearLayout.LayoutParams(0, V.dp(60), 1f));
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, V.dp(60), 1f);
        b2.leftMargin = V.dp(10);
        botRow.addView(ambientBtn, b2);
        LinearLayout.LayoutParams b3 = new LinearLayout.LayoutParams(0, V.dp(60), 1f);
        b3.leftMargin = V.dp(10);
        botRow.addView(btBtn, b3);
        LinearLayout.LayoutParams b4 = new LinearLayout.LayoutParams(0, V.dp(60), 1f);
        b4.leftMargin = V.dp(10);
        botRow.addView(gearBtn, b4);

        LinearLayout.LayoutParams brp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        brp.topMargin = V.dp(10);
        col.addView(botRow, brp);

        sheet.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
        col.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int nw = r - l, nh = b - t;
            android.view.ViewGroup.LayoutParams lp = glassBg.getLayoutParams();
            if (lp.width != nw || lp.height != nh) {
                lp.width = nw;
                lp.height = nh;
                glassBg.setLayoutParams(lp);
            }
        });

        LinearLayout wrap = U.col(act);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);
        wrap.addView(sheet, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        focusHint = V.text(act, "", 11.5f, 500, U.alpha(V.TEXT, 0.78f));
        focusHint.setGravity(Gravity.CENTER);
        focusHint.setMaxLines(1);
        focusHint.setEllipsize(TextUtils.TruncateAt.END);
        focusHint.setShadowLayer(V.dpf(4), 0, V.dpf(1), 0xCC000000);
        focusHint.setAlpha(0f);
        LinearLayout.LayoutParams fhp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        fhp.topMargin = V.dp(8);
        wrap.addView(focusHint, fhp);

        int edge = V.px(V.edge(act));
        int top = V.px(26 + (V.edge(act) - 48) / 2) + V.dp(40);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(V.dp(344), U.WRAP, Gravity.TOP | Gravity.END);
        sp.setMargins(0, top, edge, 0);
        scrim.addView(wrap, sp);
        root.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        if (V.reducedMotion(act)) {
            scrim.setAlpha(1f);
            sheet.setAlpha(1f);
            sheet.setTranslationY(0f);
        } else {
            sheet.setAlpha(0f);
            sheet.setTranslationY(-V.dpf(12));
            scrim.animate().alpha(1f).setDuration(160).setInterpolator(V.EASE_OUT).start();
            sheet.animate().alpha(1f).translationY(0f).setDuration(190).setInterpolator(V.EASE_OUT).start();
        }
        host.onRamChanged();
        powerTile.post(powerTile::requestFocus);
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
        focusHint = null;
        ramFillBar = null;
        if (s != null) {
            s.animate().alpha(0f).setDuration(140).withEndAction(() -> root.removeView(s)).start();
        }
        if (returnFocus != null) returnFocus.post(returnFocus::requestFocus);
        host.onControlCenterClosed();
    }

    private View powerOffTile() {
        LinearLayout t = U.col(act);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setContentDescription(Tr.s(R.string.hm_quick_off));
        t.setBackground(V.shape(0x2A000000, 18, 0x28FFFFFF));

        PowerGlyph pg = new PowerGlyph(act);
        t.addView(pg, new LinearLayout.LayoutParams(V.dp(50), V.dp(50)));

        TextView tv = V.text(act, Tr.s(R.string.hm_quick_off), 12.5f, 700, V.TEXT);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        tp.topMargin = V.dp(10);
        t.addView(tv, tp);

        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(V.shape(has ? 0x44000000 : 0x2A000000, 18, has ? 0xB8FFFFFF : 0x28FFFFFF));
            t.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(V.FOCUS_MS).start();
            if (has) setBottomHint(null);
        });
        t.setOnClickListener(v -> {
            hide();
            Sleep.now(act, null);
        });
        return t;
    }

    private View wideTile(int iconType, int iconTint, String title, String sub, TextView[] subOut, Runnable onClick) {
        Icon ic = new Icon(act, iconType);
        ic.setColor(iconTint);
        return wideTile(ic, iconTint, title, sub, subOut, onClick);
    }

    private View wideTile(View ic, int iconTint, String title, String sub, TextView[] subOut, Runnable onClick) {
        LinearLayout t = U.row(act);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setContentDescription(title + (TextUtils.isEmpty(sub) ? "" : ", " + sub));
        t.setPadding(V.dp(12), V.dp(8), V.dp(12), V.dp(8));
        t.setBackground(V.shape(0x2A000000, 18, 0x28FFFFFF));

        FrameLayout badge = new FrameLayout(act);
        badge.setBackground(V.shape(U.alpha(iconTint, 0.22f), 14, 0));
        FrameLayout.LayoutParams icP = new FrameLayout.LayoutParams(V.dp(15), V.dp(15));
        icP.gravity = Gravity.CENTER;
        badge.addView(ic, icP);
        t.addView(badge, new LinearLayout.LayoutParams(V.dp(28), V.dp(28)));

        LinearLayout tx = U.col(act);
        TextView tv = V.text(act, title, 12, 700, V.TEXT);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        TextView sv = V.text(act, sub, 10.5f, 500, U.alpha(V.TEXT, 0.68f));
        sv.setMaxLines(1);
        sv.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(tv);
        tx.addView(sv);
        if (subOut != null) subOut[0] = sv;
        LinearLayout.LayoutParams txp = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
        txp.leftMargin = V.dp(10);
        t.addView(tx, txp);

        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(V.shape(has ? 0x44000000 : 0x2A000000, 18, has ? 0xB8FFFFFF : 0x28FFFFFF));
            t.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(V.FOCUS_MS).start();
            if (has) setBottomHint(null);
        });
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    private void setBottomHint(String text) {
        if (focusHint == null) return;
        if (text == null || text.isEmpty()) {
            focusHint.animate().alpha(0f).setDuration(120).start();
        } else {
            focusHint.setText(text);
            focusHint.animate().alpha(1f).setDuration(140).start();
        }
    }

    private View iconView(int iconType) {
        Icon ic = new Icon(act, iconType);
        ic.setColor(U.alpha(V.TEXT, 0.92f));
        return ic;
    }

    private View miniIconTile(View ic, String label, Runnable onClick) {
        FrameLayout t = new FrameLayout(act);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setContentDescription(label);
        t.setBackground(V.shape(0x2A000000, 18, 0x28FFFFFF));

        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(V.dp(22), V.dp(22));
        ip.gravity = Gravity.CENTER;
        t.addView(ic, ip);

        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(V.shape(has ? 0x44000000 : 0x2A000000, 18, has ? 0xB8FFFFFF : 0x28FFFFFF));
            t.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(V.FOCUS_MS).start();
            if (has) setBottomHint(label);
        });
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    private static final class WifiGlyph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc = new RectF();
        WifiGlyph(Context c) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0xFF38BDF8);
            dot.setColor(0xFF38BDF8);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h * 0.80f;
            p.setStrokeWidth(Math.max(1.6f, w * 0.11f));
            float[] rs = {w * 0.72f, w * 0.46f};
            for (float r : rs) {
                arc.set(cx - r, cy - r, cx + r, cy + r);
                c.drawArc(arc, -135f, 90f, false, p);
            }
            c.drawCircle(cx, cy - w * 0.04f, Math.max(1.5f, w * 0.09f), dot);
        }
    }

    private static final class BoltGlyph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        BoltGlyph(Context c) {
            super(c);
            p.setColor(0xFF34D399);
            p.setStyle(Paint.Style.FILL);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            path.reset();
            path.moveTo(w * 0.56f, h * 0.08f);
            path.lineTo(w * 0.22f, h * 0.54f);
            path.lineTo(w * 0.48f, h * 0.54f);
            path.lineTo(w * 0.42f, h * 0.92f);
            path.lineTo(w * 0.78f, h * 0.46f);
            path.lineTo(w * 0.52f, h * 0.46f);
            path.close();
            c.drawPath(path, p);
        }
    }

    private static final class BluetoothGlyph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        BluetoothGlyph(Context c) {
            super(c);
            p.setColor(0xFF60A5FA);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            p.setStrokeWidth(Math.max(1.6f, w * 0.095f));
            path.reset();
            path.moveTo(w * 0.28f, h * 0.30f);
            path.lineTo(w * 0.72f, h * 0.68f);
            path.lineTo(w * 0.48f, h * 0.88f);
            path.lineTo(w * 0.48f, h * 0.12f);
            path.lineTo(w * 0.72f, h * 0.32f);
            path.lineTo(w * 0.28f, h * 0.70f);
            c.drawPath(path, p);
        }
    }

    private static final class PowerGlyph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        PowerGlyph(Context c) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0xD8FFFFFF);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h) * 0.09f;
            p.setStrokeWidth(s);
            float r = Math.min(w, h) * 0.34f;
            float cx = w / 2f, cy = h / 2f + s * 0.3f;
            oval.set(cx - r, cy - r, cx + r, cy + r);
            c.drawArc(oval, -52f, 284f, false, p);
            c.drawLine(cx, cy - r - s * 0.45f, cx, cy - s * 0.1f, p);
        }
    }

    void refreshRam() {
        MemStats.Snapshot s = MemStats.snap(act, false);
        if (ramSub != null) ramSub.setText(ramSummary());
        if (ramFillBar != null) {
            int barColor = s.pct >= 85 ? 0xFFFF5A5F : (s.pct >= 65 ? 0xFFF5A623 : 0xFF34D399);
            ramFillBar.setBackground(V.shape(barColor, 2, 0));
            ramFillBar.setScaleX(Math.max(0.03f, Math.min(1f, s.pct / 100f)));
        }
    }

    private String ramSummary() {
        MemStats.Snapshot s = MemStats.snap(act, false);
        return s.pct + "% \u00b7 " + (s.availMb >= 1024 ? String.format(Locale.US, "%.1fG", s.availMb / 1024f) : s.availMb + "M");
    }

    private String wifiSummary() {
        try {
            ConnectivityManager cm = (ConnectivityManager) act.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                Network net = cm.getActiveNetwork();
                NetworkCapabilities nc = net != null ? cm.getNetworkCapabilities(net) : null;
                if (nc == null) return "Offline";
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "Ethernet";
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    WifiManager wm = (WifiManager) act.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                    WifiInfo wi = wm != null ? wm.getConnectionInfo() : null;
                    String ssid = wi != null ? wi.getSSID() : null;
                    if (ssid != null) {
                        ssid = ssid.replaceAll("^\"|\"$", "");
                        if (!ssid.isEmpty() && !"<unknown ssid>".equalsIgnoreCase(ssid)) return ssid;
                    }
                    return "Connected";
                }
            }
        } catch (Throwable ignored) {}
        return Tr.s(R.string.cc_settings_sub);
    }

    private String sleepSummary() {
        long at = U.prefs(act).getLong("sleep_at_ms", 0L);
        return at > System.currentTimeMillis() ? Tr.s(R.string.on) : Tr.s(R.string.off);
    }

    private String eveningSummary() {
        return U.prefs(act).getBoolean("evening", true) ? Tr.s(R.string.on) : Tr.s(R.string.off);
    }

    private void quickBoost() {
        U.IO.execute(() -> {
            long freedKb = MemStats.freeUp(act.getApplicationContext());
            MemStats.trimCaches(act.getApplicationContext());
            U.MAIN.post(() -> {
                if (act.isFinishing() || act.isDestroyed()) return;
                if (ramSub != null) ramSub.setText(ramSummary());
                host.onRamChanged();
                String msg = freedKb >= 1024 ? Tr.s(R.string.rec_freed, MemStats.mb(freedKb)) : Tr.s(R.string.rec_cleared);
                Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
            });
        });
    }
}
