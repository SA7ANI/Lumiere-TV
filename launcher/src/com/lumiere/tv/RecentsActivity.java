package com.lumiere.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * tvOS-style Recent apps & RAM switcher: 16:9 Liquid Glass app window cards with floating
 * icon + title headers above each card, live RAM meter, and working Clear all / Close app actions.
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
    private boolean clearedAll;
    private final Set<String> closedPkgs = new HashSet<>();
    private final List<String> shownPkgs = new ArrayList<>();
    private final List<RowItem> lastRows = new ArrayList<>();
    private static final String P_RECENTS_LOCKED = "recents_locked";

    @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) {
        return U.handleRightClickBack(this, e) || super.dispatchGenericMotionEvent(e);
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        return U.handleRightClickBack(this, e) || super.dispatchTouchEvent(e);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (U.isNetflixButton(e)) return true;
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) U.playUiTick(this, e.getKeyCode());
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

        Bitmap art = Glass.soft();
        if (art != null && !art.isRecycled()) {
            ImageView wall = V.image(this, ImageView.ScaleType.CENTER_CROP);
            wall.setImageBitmap(art);
            wall.setAlpha(0.78f);
            root.addView(wall, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            View scrim = new View(this);
            scrim.setBackgroundColor(0x66090D16);
            root.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        }

        LinearLayout page = U.col(this);
        int edge = V.px(V.edge(this));
        page.setPadding(edge, V.dp(24), edge, V.dp(18));
        page.setClipChildren(false);
        page.setClipToPadding(false);

        // Top Header: Title on left, RAM meter + Clear all on right
        LinearLayout header = U.row(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClipChildren(false);
        header.setClipToPadding(false);

        LinearLayout titleCol = U.col(this);
        TextView title = V.text(this, Tr.s(R.string.rec_title), 25, 800, V.TEXT);
        title.setShadowLayer(V.dpf(10), 0, V.dpf(2), 0xB3000000);
        titleCol.addView(title);
        countSub = V.text(this, "", 12, 500, U.alpha(V.TEXT, 0.68f));
        LinearLayout.LayoutParams csP = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        csP.topMargin = V.dp(3);
        titleCol.addView(countSub, csP);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

        // Compact Liquid Glass RAM Meter pill
        LinearLayout ramCard = U.col(this);
        ramCard.setPadding(V.dp(18), V.dp(11), V.dp(18), V.dp(11));
        ramCard.setBackground(Finish.dock(ramCard, V.dpf(22), new Glass.Panel(ramCard, V.dp(22) / U.k, 0x0A0C121A, 34)));
        ramCard.setElevation(0f);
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
        trP.topMargin = V.dp(6);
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
        clearBtn.setBackground(Finish.dock(clearBtn, V.dpf(22), new Glass.Panel(clearBtn, V.dp(22) / U.k, 0x0A0C121A, 34)));
        clearBtn.setElevation(0f);
        styleClearBtn(false);
        clearBtn.setOnFocusChangeListener((v, has) -> {
            styleClearBtn(has);
            clearBtn.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(V.FOCUS_MS).start();
        });
        clearBtn.setOnClickListener(v -> clearAll());
        LinearLayout.LayoutParams cbP = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        cbP.leftMargin = V.dp(14);
        header.addView(clearBtn, cbP);

        // Trim cache Liquid Glass pill button
        final LinearLayout trimBtn = U.row(this);
        trimBtn.setGravity(Gravity.CENTER);
        trimBtn.setFocusable(true);
        trimBtn.setFocusableInTouchMode(true);
        trimBtn.setPadding(V.dp(16), V.dp(13), V.dp(16), V.dp(13));
        trimBtn.addView(V.text(this, Tr.s(R.string.rec_trim_cache), 13, 700, V.TEXT));
        final android.graphics.drawable.Drawable trimIdle = Finish.dock(trimBtn, V.dpf(22), new Glass.Panel(trimBtn, V.dp(22) / U.k, 0x0A0C121A, 34));
        trimBtn.setBackground(trimIdle);
        trimBtn.setElevation(0f);
        trimBtn.setOnFocusChangeListener((v, has) -> {
            trimBtn.setBackground(has ? Finish.onPicture(trimBtn, V.dpf(22), true, V.shape(0x28FFFFFF, 22, 0xB8FFFFFF)) : trimIdle);
            trimBtn.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(V.FOCUS_MS).start();
        });
        trimBtn.setOnClickListener(v -> trimCaches());
        LinearLayout.LayoutParams tbP = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        tbP.leftMargin = V.dp(10);
        header.addView(trimBtn, tbP);

        page.addView(header, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        // Centerpiece: tvOS Horizontal 16:9 App Switcher Carousel
        hScroll = new HorizontalScrollView(this);
        hScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hScroll.setHorizontalScrollBarEnabled(false);
        hScroll.setClipChildren(false);
        hScroll.setClipToPadding(false);

        cardRow = U.row(this);
        cardRow.setGravity(Gravity.CENTER_VERTICAL);
        cardRow.setClipChildren(false);
        cardRow.setClipToPadding(false);
        cardRow.setPadding(V.dp(8), V.dp(12), V.dp(32), V.dp(12));
        hScroll.addView(cardRow, new FrameLayout.LayoutParams(U.WRAP, U.MATCH));

        LinearLayout.LayoutParams hsP = new LinearLayout.LayoutParams(U.MATCH, 0, 1f);
        hsP.topMargin = V.dp(8);
        page.addView(hScroll, hsP);

        // Bottom D-pad hint pill
        TextView hint = V.text(this, Tr.s(R.string.rec_open) + "  ·  " + Tr.s(R.string.rec_close_app)
                + "  ·  " + Tr.s(R.string.rec_clear_all), 11.5f, 500, U.alpha(V.TEXT, 0.58f));
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        hp.topMargin = V.dp(6);
        hp.bottomMargin = V.dp(2);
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
        clearBtn.setElevation(0f);
        clearBtn.setBackground(focused
                ? Finish.onPicture(clearBtn, V.dpf(22), true, V.shape(0x28FFFFFF, 22, 0xB8FFFFFF))
                : Finish.dock(clearBtn, V.dpf(22), new Glass.Panel(clearBtn, V.dp(22) / U.k, 0x0A0C121A, 34)));
    }

    private static String fmtMb(long mb) {
        return mb >= 1024 ? String.format(Locale.US, "%.1f GB", mb / 1024f) : mb + " MB";
    }

    private void updateRamSummary() {
        MemStats.Snapshot s = MemStats.snap(this, true);
        float frac = Math.max(0.02f, Math.min(1f, s.usedMb / (float) s.totalMb));
        int barColor = s.pct >= 85 ? 0xFFFF5A5F : (s.pct >= 65 ? 0xFFF5A623 : 0xFF34D399);
        ramTitle.setText(s.usedMb > 0 ? fmtMb(s.usedMb) + " / " + fmtMb(s.totalMb) : fmtMb(s.totalMb));
        ramPct.setText(s.pct + "%");
        ramPct.setTextColor(barColor);
        ramSub.setText(fmtMb(s.availMb) + " free");
        ramFill.setBackground(V.shape(barColor, 3, 0));
        ramFill.setScaleX(frac);
    }

    private void trimCaches() {
        U.IO.execute(() -> {
            MemStats.trimCaches(getApplicationContext());
            U.MAIN.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                updateRamSummary();
                Say.show(this, Tr.s(R.string.rec_cache_trimmed), Toast.LENGTH_SHORT);
            });
        });
    }

    private void clearAll() {
        if (clearing) return;
        final Set<String> locked = getLockedPkgs();
        final List<String> toClose = new ArrayList<>();
        for (String p : shownPkgs) if (!locked.contains(p)) toClose.add(p);
        if (toClose.isEmpty()) {
            Say.show(this, "All visible apps are locked", Toast.LENGTH_SHORT);
            return;
        }
        clearing = true;
        clearLabel.setText(Tr.s(R.string.rec_clearing));
        U.IO.execute(() -> {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am != null) {
                for (String pkg : toClose) {
                    try { am.killBackgroundProcesses(pkg); } catch (Throwable ignored) {}
                }
            }
            long freedKb = MemStats.freeUp(getApplicationContext());
            U.MAIN.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                clearing = false;
                clearedAll = locked.isEmpty();
                closedPkgs.addAll(toClose);
                clearLabel.setText(Tr.s(R.string.rec_clear_all));
                updateRamSummary();
                List<RowItem> remaining = new ArrayList<>();
                for (RowItem r : lastRows) if (locked.contains(r.pkg)) remaining.add(r);
                renderCards(remaining);
                String msg = freedKb >= 1024
                        ? Tr.s(R.string.rec_freed, MemStats.mb(freedKb))
                        : Tr.s(R.string.rec_cleared);
                Say.show(this, msg, Toast.LENGTH_SHORT);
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
            final Set<String> seen = new HashSet<>();
            PackageManager pm = getPackageManager();
            if (!stats.noPermission && !stats.apps.isEmpty()) {
                for (MemStats.App ma : stats.apps) {
                    if (ma.self || ma.system || closedPkgs.contains(ma.pkg)) continue;
                    Apps.App app = byPkg.get(ma.pkg);
                    Drawable icon = app != null ? app.icon : null;
                    Drawable banner = app != null ? app.banner : null;
                    if (icon == null) {
                        try { icon = pm.getApplicationIcon(ma.pkg); } catch (Throwable ignored) {}
                    }
                    if (banner == null) {
                        try { banner = pm.getApplicationBanner(ma.pkg); } catch (Throwable ignored) {}
                    }
                    if (banner == null && app != null && app.component != null) {
                        try { banner = pm.getActivityBanner(app.component); } catch (Throwable ignored) {}
                    }
                    rows.add(new RowItem(ma.pkg, app != null ? app.label : ma.label, icon, banner, MemStats.mb(ma.kb), app));
                    seen.add(ma.pkg);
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
        final Drawable icon, banner;
        final Apps.App app;
        RowItem(String pkg, String label, Drawable icon, Drawable banner, String badge, Apps.App app) {
            this.pkg = pkg; this.label = label; this.icon = icon; this.banner = banner; this.badge = badge; this.app = app;
        }
    }

    private Set<String> getLockedPkgs() {
        return new HashSet<>(U.prefs(this).getStringSet(P_RECENTS_LOCKED, new HashSet<>()));
    }

    private void toggleLock(String pkg) {
        Set<String> s = getLockedPkgs();
        boolean nowLocked = !s.contains(pkg);
        if (nowLocked) s.add(pkg);
        else s.remove(pkg);
        U.prefs(this).edit().putStringSet(P_RECENTS_LOCKED, s).apply();
        Say.show(this, nowLocked ? "App locked (kept on Clear all)" : "App unlocked", Toast.LENGTH_SHORT);
        renderCards(new ArrayList<>(lastRows));
    }

    private void renderCards(List<RowItem> rows) {
        lastRows.clear();
        lastRows.addAll(rows);
        final Set<String> locked = getLockedPkgs();
        cardRow.removeAllViews();
        shownPkgs.clear();
        for (RowItem r : rows) shownPkgs.add(r.pkg);
        countSub.setText(rows.isEmpty() ? Tr.s(R.string.rec_cleared)
                : rows.size() + " " + (rows.size() == 1 ? "app" : "apps"));
        if (rows.isEmpty()) {
            LinearLayout emptyBox = U.col(this);
            emptyBox.setGravity(Gravity.CENTER);
            emptyBox.setPadding(V.dp(28), V.dp(20), V.dp(28), V.dp(20));
            emptyBox.setBackground(Finish.dock(emptyBox, V.dpf(22), new Glass.Panel(emptyBox, V.dp(22) / U.k, 0x0A0C121A, 34)));
            TextView empty = V.text(this, Tr.s(R.string.rec_empty), 15, 600, U.alpha(V.TEXT, 0.85f));
            emptyBox.addView(empty);
            cardRow.addView(emptyBox);
            clearBtn.post(clearBtn::requestFocus);
            return;
        }

        View firstCard = null;
        for (int i = 0; i < rows.size(); i++) {
            final RowItem r = rows.get(i);
            // tvOS-style slot: floating header (small icon + app name + RAM pill) above a 16:9 Liquid Glass window card
            final LinearLayout slot = U.col(this);
            slot.setGravity(Gravity.CENTER_HORIZONTAL);
            slot.setClipChildren(false);
            slot.setClipToPadding(false);

            final LinearLayout hdr = U.row(this);
            hdr.setGravity(Gravity.CENTER_VERTICAL);
            hdr.setAlpha(0.75f);
            ImageView mini = V.image(this, ImageView.ScaleType.CENTER_CROP);
            if (r.icon != null) mini.setImageDrawable(r.icon);
            V.round(mini, 6);
            hdr.addView(mini, new LinearLayout.LayoutParams(V.dp(22), V.dp(22)));

            TextView nm = V.text(this, r.label, 14, 700, V.TEXT);
            nm.setMaxLines(1);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nmP = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
            nmP.leftMargin = V.dp(9);
            hdr.addView(nm, nmP);

            final boolean isLocked = locked.contains(r.pkg);
            TextView badge = V.text(this, (isLocked ? "\uD83D\uDD12 " : "") + r.badge, 10.5f, 700, U.alpha(V.TEXT, 0.88f));
            badge.setPadding(V.dp(8), V.dp(3), V.dp(8), V.dp(3));
            badge.setBackground(V.shape(isLocked ? 0x3834D399 : 0x22FFFFFF, 10, isLocked ? 0x8034D399 : 0x26FFFFFF));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
            bp.leftMargin = V.dp(8);
            hdr.addView(badge, bp);
            slot.addView(hdr, new LinearLayout.LayoutParams(V.dp(286), U.WRAP));

            // 16:9 widescreen Liquid Glass preview window with concentric dock-style glass bezel around the banner
            final FrameLayout card = new FrameLayout(this);
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);
            card.setLongClickable(true);
            card.setPadding(V.dp(8), V.dp(8), V.dp(8), V.dp(8));
            card.setBackground(Finish.dock(card, V.dpf(28), new Glass.Panel(card, V.dp(28) / U.k, 0x0A0C121A, 34)));
            card.setElevation(0f);
            card.setAlpha(0.88f);
            card.setScaleX(0.96f);
            card.setScaleY(0.96f);

            if (r.banner != null) {
                ImageView pv = V.image(this, ImageView.ScaleType.CENTER_CROP);
                pv.setImageDrawable(r.banner);
                V.round(pv, 20);
                card.addView(pv, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

                View cap = new View(this);
                GradientDrawable cg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[] {0x22FFFFFF, 0x00FFFFFF, 0x18000000});
                cg.setCornerRadius(V.dpf(20));
                cap.setBackground(Finish.cap(cap, V.dpf(20), cg));
                card.addView(cap, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            } else {
                // Fallback for apps without a 16:9 TV banner: soft glass well + centered icon
                FrameLayout iconWell = new FrameLayout(this);
                iconWell.setBackground(V.shape(0x18FFFFFF, 20, 0x26FFFFFF));
                ImageView iv = V.image(this, ImageView.ScaleType.CENTER_CROP);
                if (r.icon != null) iv.setImageDrawable(r.icon);
                V.round(iv, 15);
                FrameLayout.LayoutParams ivP = new FrameLayout.LayoutParams(V.dp(68), V.dp(68));
                ivP.gravity = Gravity.CENTER;
                iconWell.addView(iv, ivP);
                FrameLayout.LayoutParams iwP = new FrameLayout.LayoutParams(V.dp(92), V.dp(92));
                iwP.gravity = Gravity.CENTER;
                card.addView(iconWell, iwP);
            }

            // Subtle concentric focus halo on the outer bezel when selected
            final View focusHalo = new View(this);
            GradientDrawable haloGd = V.shape(0, 28, 0);
            haloGd.setStroke(V.dp(1.2f), 0x80FFFFFF);
            focusHalo.setBackground(haloGd);
            focusHalo.setAlpha(0f);
            FrameLayout.LayoutParams haloLp = new FrameLayout.LayoutParams(U.MATCH, U.MATCH);
            haloLp.setMargins(-V.dp(8), -V.dp(8), -V.dp(8), -V.dp(8));
            card.addView(focusHalo, haloLp);

            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(V.dp(292), V.dp(180));
            cardLp.topMargin = V.dp(10);
            slot.addView(card, cardLp);

            card.setOnFocusChangeListener((v, has) -> {
                focusHalo.animate().alpha(has ? 1f : 0f).setDuration(V.FOCUS_MS).start();
                hdr.animate().alpha(has ? 1f : 0.72f).translationY(has ? -V.dpf(8) : 0f).setDuration(V.FOCUS_MS).start();
                card.animate().alpha(has ? 1f : 0.92f)
                        .scaleX(has ? 1.06f : 0.96f).scaleY(has ? 1.06f : 0.96f)
                        .translationY(has ? -V.dpf(8) : 0f).setDuration(V.FOCUS_MS).start();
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
                String[] opts = {Tr.s(R.string.rec_open), Tr.s(R.string.rec_close_app),
                        isLocked ? "Unlock app" : "Lock app (keep on Clear all)", Tr.s(R.string.hm_app_info)};
                glassMenu.show(r.label, opts, -1, which -> {
                    if (which == 0) card.performClick();
                    else if (which == 1) closeOneApp(r.pkg, slot);
                    else if (which == 2) toggleLock(r.pkg);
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

            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
            if (i > 0) sp.leftMargin = V.dp(22);
            cardRow.addView(slot, sp);
            if (firstCard == null) firstCard = card;
        }
        final View focusTarget = firstCard;
        focusTarget.post(focusTarget::requestFocus);
    }

    private void closeOneApp(final String pkg, final View slot) {
        closedPkgs.add(pkg);
        if (slot != null) {
            slot.animate()
                    .translationY(-V.dpf(140))
                    .alpha(0f)
                    .scaleX(0.90f)
                    .scaleY(0.90f)
                    .setDuration(200)
                    .withEndAction(() -> finishCloseOneApp(pkg))
                    .start();
        } else {
            finishCloseOneApp(pkg);
        }
    }

    private void finishCloseOneApp(final String pkg) {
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
