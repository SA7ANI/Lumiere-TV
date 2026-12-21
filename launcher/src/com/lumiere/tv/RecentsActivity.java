package com.lumiere.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Recent apps & RAM manager: shows live RAM usage, a one-click "Clear all" background apps button,
 * and running/recent apps with memory usage or quick close/launch actions.
 */
public class RecentsActivity extends Activity {
    private FrameLayout root;
    private LinearLayout list;
    private TextView ramTitle, ramSub, clearLabel;
    private View ramFill;
    private LinearLayout clearBtn;
    private GlassMenu glassMenu;
    private boolean clearing;

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (U.isNetflixButton(e)) return true;
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.init(this);
        V.init(this);

        root = new FrameLayout(this);
        root.setBackgroundColor(V.BG);
        View bg = Ui.gradient(this, GradientDrawable.Orientation.TL_BR, 0xFF0A0D16, 0xFF151C2C);
        root.addView(bg, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);

        LinearLayout col = U.col(this);
        int edge = V.px(V.edge(this));
        col.setPadding(edge, V.dp(28), edge, V.dp(32));
        col.setClipChildren(false);
        col.setClipToPadding(false);

        // Header
        TextView title = V.text(this, Tr.s(R.string.rec_title), 24, 800, V.TEXT);
        title.setShadowLayer(V.dpf(10), 0, V.dpf(2), 0xB3000000);
        col.addView(title);

        // RAM summary + Clear all bar
        LinearLayout ramCard = U.row(this);
        ramCard.setGravity(Gravity.CENTER_VERTICAL);
        ramCard.setPadding(V.dp(16), V.dp(14), V.dp(16), V.dp(14));
        ramCard.setBackground(Finish.panel(ramCard, V.dpf(16), V.shape(0x28141A28, 16, 0x33FFFFFF)));
        ramCard.setClipChildren(false);

        LinearLayout ramInfo = U.col(this);
        ramTitle = V.text(this, "", 15, 700, V.TEXT);
        ramSub = V.text(this, "", 11.5f, 500, U.alpha(V.TEXT, 0.72f));
        ramInfo.addView(ramTitle);
        LinearLayout.LayoutParams subP = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        subP.topMargin = V.dp(3);
        ramInfo.addView(ramSub, subP);

        FrameLayout ramTrack = new FrameLayout(this);
        ramTrack.setBackground(V.shape(0x33FFFFFF, 3, 0));
        V.round(ramTrack, 3);
        ramFill = new View(this);
        ramFill.setBackground(V.shape(V.cinemaAccent(), 3, 0));
        ramFill.setPivotX(0);
        ramTrack.addView(ramFill, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        LinearLayout.LayoutParams trP = new LinearLayout.LayoutParams(U.MATCH, V.dp(6));
        trP.topMargin = V.dp(10);
        ramInfo.addView(ramTrack, trP);

        ramCard.addView(ramInfo, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

        clearBtn = U.row(this);
        clearBtn.setGravity(Gravity.CENTER);
        clearBtn.setFocusable(true);
        clearBtn.setFocusableInTouchMode(true);
        clearBtn.setPadding(V.dp(16), V.dp(10), V.dp(16), V.dp(10));
        clearLabel = V.text(this, Tr.s(R.string.rec_clear_all), 12.5f, 700, V.TEXT);
        clearBtn.addView(clearLabel);
        styleClearBtn(false);
        clearBtn.setOnFocusChangeListener((v, has) -> {
            styleClearBtn(has);
            clearBtn.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f).setDuration(V.FOCUS_MS).start();
        });
        clearBtn.setOnClickListener(v -> clearAll());
        LinearLayout.LayoutParams cbP = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        cbP.leftMargin = V.dp(18);
        ramCard.addView(clearBtn, cbP);

        LinearLayout.LayoutParams rcP = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        rcP.topMargin = V.dp(14);
        col.addView(ramCard, rcP);

        list = U.col(this);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        LinearLayout.LayoutParams lpList = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        lpList.topMargin = V.dp(14);
        col.addView(list, lpList);

        scroll.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
        root.addView(scroll, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        glassMenu = new GlassMenu(this, root);
        setContentView(root);
        V.unclipAll(root);
        updateRamSummary();
        loadApps();
        clearBtn.post(clearBtn::requestFocus);
    }

    @Override public void onBackPressed() {
        if (glassMenu != null && glassMenu.handleBack()) return;
        super.onBackPressed();
    }

    private void styleClearBtn(boolean focused) {
        if (clearBtn == null) return;
        GradientDrawable gd = V.shape(focused ? U.alpha(V.cinemaAccent(), 0.35f) : 0x24FFFFFF, 14, 0);
        gd.setStroke(Math.max(1, V.dp(focused ? 1.5f : 0.9f)), focused ? V.FOCUS : 0x44FFFFFF);
        clearBtn.setBackground(Finish.onPicture(clearBtn, V.dpf(14), focused, gd));
    }

    private static String fmtMb(long mb) {
        return mb >= 1024 ? String.format(Locale.US, "%.1f GB", mb / 1024f) : mb + " MB";
    }

    private void updateRamSummary() {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        if (am != null) {
            am.getMemoryInfo(mi);
            long totalMb = Math.max(1L, mi.totalMem >> 20);
            long availMb = Math.max(0L, mi.availMem >> 20);
            long usedMb = Math.max(0L, totalMb - availMb);
            float frac = Math.max(0.02f, Math.min(1f, usedMb / (float) totalMb));
            ramTitle.setText(Tr.s(R.string.rec_ram_line, fmtMb(usedMb), fmtMb(totalMb)));
            ramSub.setText(Tr.s(R.string.rec_ram_free, fmtMb(availMb), Math.round(frac * 100f)));
            ramFill.setScaleX(frac);
        }
    }

    private void clearAll() {
        if (clearing) return;
        clearing = true;
        clearLabel.setText(Tr.s(R.string.rec_clearing));
        U.IO.execute(() -> {
            long freedKb = MemStats.freeUp(getApplicationContext());
            U.MAIN.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                clearing = false;
                clearLabel.setText(Tr.s(R.string.rec_clear_all));
                updateRamSummary();
                loadApps();
                String msg = freedKb >= 1024
                        ? Tr.s(R.string.rec_freed, MemStats.mb(freedKb))
                        : Tr.s(R.string.rec_cleared);
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void loadApps() {
        U.IO.execute(() -> {
            final MemStats.Stats stats = MemStats.load(getApplicationContext(), true);
            final List<Apps.App> installed = Apps.load(getApplicationContext());
            final Map<String, Apps.App> byPkg = new HashMap<>();
            for (Apps.App a : installed) byPkg.put(a.pkg, a);

            final List<RowItem> rows = new ArrayList<>();
            PackageManager pm = getPackageManager();
            if (!stats.noPermission && !stats.apps.isEmpty()) {
                for (MemStats.App ma : stats.apps) {
                    if (ma.self || ma.system) continue;
                    Apps.App app = byPkg.get(ma.pkg);
                    Drawable icon = app != null ? app.icon : null;
                    if (icon == null) {
                        try { icon = pm.getApplicationIcon(ma.pkg); } catch (Throwable ignored) {}
                    }
                    rows.add(new RowItem(ma.pkg, app != null ? app.label : ma.label, icon, MemStats.mb(ma.kb), app));
                }
            }
            if (rows.isEmpty()) {
                for (Apps.App a : Apps.favourites(getApplicationContext(), installed, 20)) {
                    rows.add(new RowItem(a.pkg, a.label, a.icon, Tr.s(R.string.rec_recent_tag), a));
                }
            }
            U.MAIN.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                renderRows(rows);
            });
        });
    }

    private static final class RowItem {
        final String pkg, label, right;
        final Drawable icon;
        final Apps.App app;
        RowItem(String pkg, String label, Drawable icon, String right, Apps.App app) {
            this.pkg = pkg; this.label = label; this.icon = icon; this.right = right; this.app = app;
        }
    }

    private void renderRows(List<RowItem> rows) {
        list.removeAllViews();
        if (rows.isEmpty()) {
            TextView empty = V.text(this, Tr.s(R.string.rec_empty), 13, 500, U.alpha(V.TEXT, 0.65f));
            list.addView(empty);
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            final RowItem r = rows.get(i);
            final LinearLayout row = U.row(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setFocusableInTouchMode(true);
            row.setPadding(V.dp(14), V.dp(10), V.dp(16), V.dp(10));
            final GradientDrawable idleBg = V.shape(0x16FFFFFF, 14, 0x26FFFFFF);
            row.setBackground(Finish.onPicture(row, V.dpf(14), false, idleBg));

            ImageView iv = V.image(this, ImageView.ScaleType.CENTER_CROP);
            if (r.icon != null) iv.setImageDrawable(r.icon);
            V.round(iv, 8);
            row.addView(iv, new LinearLayout.LayoutParams(V.dp(32), V.dp(32)));

            LinearLayout tx = U.col(this);
            TextView nm = V.text(this, r.label, 13.5f, 600, V.TEXT);
            TextView pk = V.text(this, r.pkg, 10.5f, 500, U.alpha(V.TEXT, 0.55f));
            tx.addView(nm);
            tx.addView(pk);
            LinearLayout.LayoutParams txp = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
            txp.leftMargin = V.dp(12);
            row.addView(tx, txp);

            TextView mem = V.text(this, r.right, 12.5f, 600, U.alpha(V.TEXT, 0.85f));
            row.addView(mem);

            row.setOnFocusChangeListener((v, has) -> {
                row.setBackground(has ? V.cinemaSurface(true, 14) : Finish.onPicture(row, V.dpf(14), false, idleBg));
                row.animate().scaleX(has ? 1.015f : 1f).scaleY(has ? 1.015f : 1f).setDuration(V.FOCUS_MS).start();
            });
            row.setOnClickListener(v -> {
                if (r.app != null) Apps.launch(this, r.app);
                else {
                    Intent launch = getPackageManager().getLeanbackLaunchIntentForPackage(r.pkg);
                    if (launch == null) launch = getPackageManager().getLaunchIntentForPackage(r.pkg);
                    if (launch != null) Apps.start(this, launch);
                }
            });
            row.setOnLongClickListener(v -> {
                String[] opts = {Tr.s(R.string.rec_open), Tr.s(R.string.rec_close_app), Tr.s(R.string.hm_app_info)};
                glassMenu.show(r.label, opts, -1, which -> {
                    if (which == 0) row.performClick();
                    else if (which == 1) closeOneApp(r.pkg);
                    else Apps.start(this, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + r.pkg)));
                });
                return true;
            });
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            if (i > 0) rp.topMargin = V.dp(7);
            list.addView(row, rp);
        }
    }

    private void closeOneApp(final String pkg) {
        U.IO.execute(() -> {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am != null) try { am.killBackgroundProcesses(pkg); } catch (Throwable ignored) {}
            if (U.isValidPackageName(pkg)) AdbLocal.exec(getApplicationContext(), "am force-stop " + pkg);
            U.MAIN.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                updateRamSummary();
                loadApps();
            });
        });
    }
}
