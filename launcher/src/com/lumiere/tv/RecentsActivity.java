package com.lumiere.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Recent apps & RAM manager: TV-first horizontal Liquid Glass app switcher with live RAM meter,
 * one-click "Clear all" background apps button, and per-app Open / Close / Info actions.
 */
public class RecentsActivity extends Activity {
    private FrameLayout root;
    private HorizontalScrollView hScroll;
    private LinearLayout cardRow;
    private TextView countSub, ramTitle, ramPct, ramSub, clearLabel;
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
        View bg = Ui.gradient(this, GradientDrawable.Orientation.TL_BR, 0xFF090D16, 0xFF141D30);
        root.addView(bg, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        android.graphics.Bitmap art = Glass.soft();
        if (art != null && !art.isRecycled()) {
            ImageView wall = V.image(this, ImageView.ScaleType.CENTER_CROP);
            wall.setImageBitmap(art);
            wall.setAlpha(0.75f);
            root.addView(wall, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            View scrim = new View(this);
            scrim.setBackgroundColor(0x66090D16);
            root.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        }

        // Subtle ambient top glow so Liquid Glass cards refract cleanly
        GradientDrawable glow = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {U.alpha(V.cinemaAccent(), 0.18f), 0x00000000});
        View glowView = new View(this);
        glowView.setBackground(glow);
        root.addView(glowView, new FrameLayout.LayoutParams(U.MATCH, V.dp(240)));

        LinearLayout page = U.col(this);
        int edge = V.px(V.edge(this));
        page.setPadding(edge, V.dp(24), edge, V.dp(20));
        page.setClipChildren(false);
        page.setClipToPadding(false);

        // Top Header: Title on left, RAM meter + Clear all on right
        LinearLayout header = U.row(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClipChildren(false);
        header.setClipToPadding(false);

        LinearLayout titleCol = U.col(this);
        TextView title = V.text(this, Tr.s(R.string.rec_title), 26, 800, V.TEXT);
        title.setShadowLayer(V.dpf(10), 0, V.dpf(2), 0xB3000000);
        titleCol.addView(title);
        countSub = V.text(this, "", 12, 500, U.alpha(V.TEXT, 0.68f));
        LinearLayout.LayoutParams csP = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        csP.topMargin = V.dp(3);
        titleCol.addView(countSub, csP);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

        // Compact Liquid Glass RAM Meter pill
        LinearLayout ramCard = U.col(this);
        ramCard.setPadding(V.dp(16), V.dp(11), V.dp(16), V.dp(11));
        ramCard.setBackground(Finish.panel(ramCard, V.dpf(18), V.shape(0x24161E30, 18, 0x33FFFFFF)));
        ramCard.setClipChildren(false);

        LinearLayout ramTop = U.row(this);
        ramTop.setGravity(Gravity.CENTER_VERTICAL);
        ramTitle = V.text(this, "", 12.5f, 700, V.TEXT);
        ramTop.addView(ramTitle, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        ramPct = V.text(this, "", 11.5f, 700, V.cinemaAccent());
        LinearLayout.LayoutParams pctP = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        pctP.leftMargin = V.dp(12);
        ramTop.addView(ramPct, pctP);
        ramCard.addView(ramTop, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        FrameLayout ramTrack = new FrameLayout(this);
        ramTrack.setBackground(V.shape(0x2EFFFFFF, 3, 0));
        V.round(ramTrack, 3);
        ramFill = new View(this);
        ramFill.setBackground(V.shape(V.cinemaAccent(), 3, 0));
        ramFill.setPivotX(0);
        ramTrack.addView(ramFill, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        LinearLayout.LayoutParams trP = new LinearLayout.LayoutParams(V.dp(220), V.dp(5));
        trP.topMargin = V.dp(7);
        ramCard.addView(ramTrack, trP);

        ramSub = V.text(this, "", 10.5f, 500, U.alpha(V.TEXT, 0.68f));
        LinearLayout.LayoutParams subP = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        subP.topMargin = V.dp(5);
        ramCard.addView(ramSub, subP);

        header.addView(ramCard, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));

        // Clear all Liquid Glass pill button
        clearBtn = U.row(this);
        clearBtn.setGravity(Gravity.CENTER);
        clearBtn.setFocusable(true);
        clearBtn.setFocusableInTouchMode(true);
        clearBtn.setPadding(V.dp(20), V.dp(13), V.dp(20), V.dp(13));
        clearLabel = V.text(this, Tr.s(R.string.rec_clear_all), 13, 700, V.TEXT);
        clearBtn.addView(clearLabel);
        styleClearBtn(false);
        clearBtn.setOnFocusChangeListener((v, has) -> {
            styleClearBtn(has);
            clearBtn.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(V.FOCUS_MS).start();
        });
        clearBtn.setOnClickListener(v -> clearAll());
        LinearLayout.LayoutParams cbP = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        cbP.leftMargin = V.dp(14);
        header.addView(clearBtn, cbP);

        page.addView(header, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        // Centerpiece: Horizontal TV App Switcher Carousel
        hScroll = new HorizontalScrollView(this);
        hScroll.setHorizontalScrollBarEnabled(false);
        hScroll.setClipChildren(false);
        hScroll.setClipToPadding(false);

        cardRow = U.row(this);
        cardRow.setGravity(Gravity.CENTER_VERTICAL);
        cardRow.setClipChildren(false);
        cardRow.setClipToPadding(false);
        cardRow.setPadding(V.dp(4), V.dp(10), V.dp(24), V.dp(10));
        hScroll.addView(cardRow, new FrameLayout.LayoutParams(U.WRAP, U.WRAP));

        LinearLayout.LayoutParams hsP = new LinearLayout.LayoutParams(U.MATCH, 0, 1f);
        hsP.topMargin = V.dp(10);
        page.addView(hScroll, hsP);

        // Bottom D-pad hint pill
        TextView hint = V.text(this, Tr.s(R.string.rec_open) + "  ·  " + Tr.s(R.string.rec_close_app)
                + "  ·  " + Tr.s(R.string.rec_clear_all), 11.5f, 500, U.alpha(V.TEXT, 0.58f));
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        hp.topMargin = V.dp(8);
        hp.bottomMargin = V.dp(4);
        page.addView(hint, hp);

        root.addView(page, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        glassMenu = new GlassMenu(this, root);
        setContentView(root);
        V.unclipAll(root);
        updateRamSummary();
        loadApps();
    }

    @Override public void onBackPressed() {
        if (glassMenu != null && glassMenu.handleBack()) return;
        super.onBackPressed();
    }

    private void styleClearBtn(boolean focused) {
        if (clearBtn == null) return;
        GradientDrawable gd = V.shape(focused ? U.alpha(V.cinemaAccent(), 0.34f) : 0x22FFFFFF, 18,
                focused ? V.FOCUS : 0x38FFFFFF);
        clearBtn.setBackground(Finish.card(clearBtn, V.dpf(18), focused, gd));
        clearBtn.setElevation(V.dpf(focused ? 10 : 2));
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
            int pct = Math.round(frac * 100f);
            int barColor = pct >= 85 ? 0xFFFF5A5F : (pct >= 65 ? 0xFFF5A623 : V.cinemaAccent());
            ramTitle.setText(usedMb > 0 ? fmtMb(usedMb) + " / " + fmtMb(totalMb) : fmtMb(totalMb));
            ramPct.setText(pct + "%");
            ramPct.setTextColor(barColor);
            ramSub.setText(Tr.s(R.string.rec_ram_free, fmtMb(availMb), pct));
            ramFill.setBackground(V.shape(barColor, 3, 0));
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
            final java.util.Set<String> seen = new java.util.HashSet<>();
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
                    seen.add(ma.pkg);
                }
            }
            for (Apps.App a : Apps.favourites(getApplicationContext(), installed, 16)) {
                if (seen.add(a.pkg)) {
                    rows.add(new RowItem(a.pkg, a.label, a.icon, Tr.s(R.string.rec_recent_tag), a));
                }
            }
            U.MAIN.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                renderCards(rows);
            });
        });
    }

    private static final class RowItem {
        final String pkg, label, badge;
        final Drawable icon;
        final Apps.App app;
        RowItem(String pkg, String label, Drawable icon, String badge, Apps.App app) {
            this.pkg = pkg; this.label = label; this.icon = icon; this.badge = badge; this.app = app;
        }
    }

    private void renderCards(List<RowItem> rows) {
        cardRow.removeAllViews();
        countSub.setText(rows.size() + " " + (rows.size() == 1 ? "app" : "apps"));
        if (rows.isEmpty()) {
            TextView empty = V.text(this, Tr.s(R.string.rec_empty), 14, 500, U.alpha(V.TEXT, 0.65f));
            cardRow.addView(empty);
            clearBtn.post(clearBtn::requestFocus);
            return;
        }

        View firstCard = null;
        for (int i = 0; i < rows.size(); i++) {
            final RowItem r = rows.get(i);
            final LinearLayout card = U.col(this);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);
            card.setLongClickable(true);
            card.setPadding(V.dp(16), V.dp(14), V.dp(16), V.dp(16));
            card.setBackground(Finish.card(card, V.dpf(22), false, V.shape(0x18FFFFFF, 22, 0x2EFFFFFF)));
            card.setElevation(V.dpf(3));

            // Top-right badge pill (RAM size or Recent tag)
            LinearLayout topRow = U.row(this);
            topRow.setGravity(Gravity.END);
            TextView badge = V.text(this, r.badge, 10.5f, 700, U.alpha(V.TEXT, 0.88f));
            badge.setPadding(V.dp(9), V.dp(3), V.dp(9), V.dp(3));
            badge.setBackground(V.shape(0x22FFFFFF, 10, 0x28FFFFFF));
            topRow.addView(badge);
            card.addView(topRow, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

            // Center app icon in soft glass well
            FrameLayout iconWell = new FrameLayout(this);
            iconWell.setBackground(V.shape(0x16FFFFFF, 20, 0x24FFFFFF));
            ImageView iv = V.image(this, ImageView.ScaleType.CENTER_CROP);
            if (r.icon != null) iv.setImageDrawable(r.icon);
            V.round(iv, 15);
            FrameLayout.LayoutParams ivP = new FrameLayout.LayoutParams(V.dp(68), V.dp(68));
            ivP.gravity = Gravity.CENTER;
            iconWell.addView(iv, ivP);
            LinearLayout.LayoutParams iwP = new LinearLayout.LayoutParams(V.dp(88), V.dp(88));
            iwP.topMargin = V.dp(14);
            card.addView(iconWell, iwP);

            // App name (no raw package name)
            TextView nm = V.text(this, r.label, 14.5f, 700, V.TEXT);
            nm.setGravity(Gravity.CENTER);
            nm.setMaxLines(2);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nmP = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            nmP.topMargin = V.dp(14);
            card.addView(nm, nmP);

            // Subtle action hint
            final TextView sub = V.text(this, Tr.s(R.string.rec_open), 11, 500, U.alpha(V.TEXT, 0.55f));
            sub.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            sp.topMargin = V.dp(6);
            card.addView(sub, sp);

            card.setOnFocusChangeListener((v, has) -> {
                card.setBackground(Finish.card(card, V.dpf(22), has,
                        V.shape(has ? 0x36FFFFFF : 0x18FFFFFF, 22, has ? V.FOCUS : 0x2EFFFFFF)));
                card.setElevation(V.dpf(has ? 16 : 3));
                sub.setTextColor(has ? V.TEXT : U.alpha(V.TEXT, 0.55f));
                card.animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f).setDuration(V.FOCUS_MS).start();
            });
            card.setOnClickListener(v -> {
                if (r.app != null) Apps.launch(this, r.app);
                else {
                    Intent launch = getPackageManager().getLeanbackLaunchIntentForPackage(r.pkg);
                    if (launch == null) launch = getPackageManager().getLaunchIntentForPackage(r.pkg);
                    if (launch != null) Apps.start(this, launch);
                }
            });
            final Runnable showMenu = () -> {
                String[] opts = {Tr.s(R.string.rec_open), Tr.s(R.string.rec_close_app), Tr.s(R.string.hm_app_info)};
                glassMenu.show(r.label, opts, -1, which -> {
                    if (which == 0) card.performClick();
                    else if (which == 1) closeOneApp(r.pkg);
                    else Apps.start(this, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + r.pkg)));
                });
            };
            card.setOnLongClickListener(v -> {
                showMenu.run();
                return true;
            });
            final boolean[] holdHandled = {false};
            card.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_MENU && event.getAction() == KeyEvent.ACTION_UP) {
                    showMenu.run();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (event.getRepeatCount() == 0) holdHandled[0] = false;
                        if (event.isLongPress() || event.getRepeatCount() == 1) {
                            if (!holdHandled[0]) {
                                holdHandled[0] = true;
                                showMenu.run();
                            }
                            return true;
                        }
                    } else if (event.getAction() == KeyEvent.ACTION_UP && holdHandled[0]) {
                        holdHandled[0] = false;
                        return true;
                    }
                }
                return false;
            });

            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(V.dp(186), V.dp(226));
            if (i > 0) cp.leftMargin = V.dp(18);
            cardRow.addView(card, cp);
            if (firstCard == null) firstCard = card;
        }
        final View focusTarget = firstCard;
        focusTarget.post(focusTarget::requestFocus);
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
