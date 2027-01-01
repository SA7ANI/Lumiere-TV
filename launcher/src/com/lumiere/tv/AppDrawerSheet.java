package com.lumiere.tv;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * In-Home animated App Drawer (tvOS 26 style): clicking the All Apps button on the Cinema Dock glides the dock
 * smoothly to the top of the screen while the category pills and 16:9 Liquid Glass app grid rise below it.
 */
final class AppDrawerSheet {
    interface Host {
        List<Apps.App> installedApps();
        SharedPreferences prefs();
        GlassMenu glassMenu();
        View focusDock();
        void onDrawerClosed();
    }

    private final Activity act;
    private final Host host;
    private final View scrim;
    private final FrameLayout box;
    private final ScrollView scroll;
    private final LinearLayout content;
    private final List<View> firstRowViews = new ArrayList<>();
    private boolean open;
    private boolean animateIn;
    private View returnTarget;

    AppDrawerSheet(Activity act, FrameLayout container, Host host) {
        this.act = act;
        this.host = host;

        scrim = new View(act);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xB8080A10, 0xD0080A12, 0xE606080E}));
        scrim.setAlpha(0f);
        scrim.setVisibility(View.GONE);
        container.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        box = new FrameLayout(act);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setAlpha(0f);
        box.setVisibility(View.GONE);

        scroll = new ScrollView(act);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(V.dp(24));
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);

        content = U.col(act);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        int edge = V.edge(act);
        content.setPadding(V.px(edge), V.dp(6), V.px(edge), V.dp(28));
        scroll.addView(content, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
        box.addView(scroll, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        container.addView(box, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
    }

    boolean isOpen() { return open; }

    void setTopMargin(int topPx) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) box.getLayoutParams();
        if (lp.topMargin != topPx) {
            lp.topMargin = topPx;
            box.setLayoutParams(lp);
        }
    }

    void open(int topPx, boolean reducedMotion, View returnFocusTo) {
        if (open) return;
        open = true;
        boolean lowRamDev = U.lowRam(act);
        animateIn = !reducedMotion && !lowRamDev;
        returnTarget = returnFocusTo;
        setTopMargin(topPx);
        rebuild(null);
        animateIn = false;

        scrim.animate().cancel();
        scrim.setVisibility(View.VISIBLE);
        box.animate().cancel();
        box.setVisibility(View.VISIBLE);

        if (reducedMotion) {
            scrim.setAlpha(1f);
            box.setAlpha(1f);
            box.setTranslationY(0f);
        } else {
            if (lowRamDev) {
                scrim.setAlpha(1f);
            } else {
                scrim.setAlpha(0f);
                scrim.animate().alpha(1f).setDuration(240).start();
            }
            box.setAlpha(0f);
            box.setTranslationY(V.dpf(lowRamDev ? 18 : 26));
            box.animate().alpha(1f).translationY(0f).setDuration(lowRamDev ? 170 : 280)
                    .setInterpolator(new DecelerateInterpolator(1.6f)).withLayer().start();
        }
        scroll.scrollTo(0, 0);
        focusFirst();
    }

    View close(boolean reducedMotion) {
        if (!open) return null;
        open = false;
        boolean lowRamDev = U.lowRam(act);
        scrim.animate().cancel();
        box.animate().cancel();
        if (reducedMotion) {
            scrim.setAlpha(0f);
            scrim.setVisibility(View.GONE);
            box.setAlpha(0f);
            box.setVisibility(View.GONE);
            host.onDrawerClosed();
        } else {
            if (lowRamDev) {
                scrim.setAlpha(0f);
                scrim.setVisibility(View.GONE);
            } else {
                scrim.animate().alpha(0f).setDuration(200).withEndAction(() -> {
                    if (!open) scrim.setVisibility(View.GONE);
                }).start();
            }
            box.animate().alpha(0f).translationY(V.dpf(lowRamDev ? 16 : 22)).setDuration(lowRamDev ? 150 : 220)
                    .setInterpolator(new DecelerateInterpolator(1.4f)).withLayer()
                    .withEndAction(() -> {
                        if (!open) {
                            box.setVisibility(View.GONE);
                            box.setTranslationY(0f);
                            host.onDrawerClosed();
                        }
                    }).start();
        }
        return returnTarget;
    }

    boolean focusFirst() {
        if (!firstRowViews.isEmpty()) {
            View t = firstRowViews.get(0);
            return t.post(t::requestFocus);
        }
        return false;
    }

    boolean focusFirstSync() {
        if (!firstRowViews.isEmpty()) {
            View t = firstRowViews.get(0);
            return t.requestFocus() || t.post(t::requestFocus);
        }
        return false;
    }

    void refreshIfOpen() {
        if (open) rebuild(focusPkg());
    }

    private String focusPkg() {
        View f = act.getCurrentFocus();
        return f != null && f.getTag() instanceof String ? (String) f.getTag() : null;
    }

    private void rebuild(String refocusPkg) {
        content.removeAllViews();
        firstRowViews.clear();
        SharedPreferences prefs = host.prefs();
        List<Apps.App> apps = host.installedApps();
        if (apps == null) apps = new ArrayList<>();
        int maxPins = prefs == null ? Apps.DOCK_DEFAULT
                : Math.max(1, Math.min(Apps.DOCK_MAX, prefs.getInt(U.P_DOCK_LIMIT, Apps.DOCK_DEFAULT)));
        List<Apps.App> dockApps = Apps.dock(act, apps);
        if (dockApps.size() > maxPins) dockApps = dockApps.subList(0, maxPins);

        // 5-column Liquid Glass App Grid (matching dock tile shape & glass finish)
        int pad = V.dp(3);
        int edge = V.edge(act);
        List<String> order = Apps.order(prefs);
        int per = V.across(5), gap = V.dp(10);
        int cellW = (U.W - V.px(edge * 2) - gap * (per - 1)) / per;
        int w = cellW - pad * 2;
        int ht = Math.round(w * 9f / 16f);
        int ts = prefs == null ? Dock.SQUARE : Dock.shape(prefs.getInt(U.P_DOCK_TILE_SHAPE, Dock.SQUARE));
        int radDp = (ts == Dock.ROUND || ts == Dock.PILL) ? 22 : ts == Dock.WIDE ? 12 : 14;

        List<Apps.App> ordered = new ArrayList<>();
        String[] cats = {Apps.WATCH, Apps.PLAY, Apps.LISTEN, Apps.TOOLS, Apps.OTHER};
        for (String cat : cats) {
            ordered.addAll(Apps.inCategory(apps, cat, order));
        }

        List<View> allTiles = new ArrayList<>();
        List<String> tilePkgs = new ArrayList<>();
        if (!ordered.isEmpty()) {
            LinearLayout rowsWrap = U.col(act);
            rowsWrap.setClipChildren(false);
            rowsWrap.setClipToPadding(false);
            LinearLayout.LayoutParams rwp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            rwp.topMargin = V.dp(6);

            for (int r = 0; r < ordered.size(); r += per) {
                LinearLayout row = U.row(act);
                row.setClipChildren(false);
                row.setClipToPadding(false);
                for (int c = 0; c < per && r + c < ordered.size(); c++) {
                    Apps.App appItem = ordered.get(r + c);
                    boolean inDock = dockApps.contains(appItem);
                    View t = appTile(appItem, inDock, w, ht, radDp);
                    if (animateIn) {
                        t.setAlpha(0f);
                        t.setTranslationY(V.dpf(28));
                        t.setScaleX(0.95f);
                        t.setScaleY(0.95f);
                        int delay = Math.min(220, (r / per) * 45 + c * 18);
                        t.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                                .setStartDelay(delay).setDuration(260)
                                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
                    }
                    final int rowIdx = r, colIdx = c, totalInRow = Math.min(per, ordered.size() - r);
                    t.setOnKeyListener((v, code, ev) -> {
                        if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
                        if (code == KeyEvent.KEYCODE_DPAD_UP && rowIdx == 0) {
                            View d = host.focusDock();
                            if (d != null) d.requestFocus();
                            return true;
                        }
                        if (code == KeyEvent.KEYCODE_DPAD_LEFT && colIdx == 0) return true;
                        if (code == KeyEvent.KEYCODE_DPAD_RIGHT && colIdx == totalInRow - 1) return true;
                        return false;
                    });
                    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(w + pad * 2, ht + pad * 2);
                    if (c > 0) tlp.leftMargin = gap;
                    row.addView(t, tlp);
                    allTiles.add(t);
                    tilePkgs.add(appItem.pkg);
                    if (r == 0) firstRowViews.add(t);
                }
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
                if (r > 0) rowLp.topMargin = gap;
                rowsWrap.addView(row, rowLp);
            }
            content.addView(rowsWrap, rwp);
        }

        if (refocusPkg != null) {
            int idx = tilePkgs.indexOf(refocusPkg);
            if (idx >= 0) {
                final View target = allTiles.get(idx);
                target.post(target::requestFocus);
                return;
            }
        }
        if (!allTiles.isEmpty()) {
            final View target = allTiles.get(0);
            target.post(target::requestFocus);
        }
    }

    private View appTile(final Apps.App a, final boolean inDock, int w, int ht, int radDp) {
        final FrameLayout wrap = new FrameLayout(act);
        wrap.setTag(a.pkg);
        wrap.setFocusable(true);
        wrap.setFocusableInTouchMode(true);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);

        final boolean lowRamDev = U.lowRam(act);
        final FrameLayout inner = new FrameLayout(act);
        inner.setClipChildren(true);
        inner.setClipToPadding(true);
        V.round(inner, radDp);
        if (!lowRamDev) inner.setAlpha(0.86f);
        inner.setBackground(Finish.card(inner, V.dpf(radDp), false, V.shape(0x1EFFFFFF, radDp, 0x26FFFFFF)));

        if (a.banner != null) {
            inner.setBackgroundColor(0x88141822);
            ImageView iv = V.image(act, ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(copyDrawable(a.banner));
            inner.addView(iv, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        } else {
            inner.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {U.alpha(U.mix(a.color, 0xFFFFFFFF, 0.14f), 0.72f), U.alpha(U.mix(a.color, 0xFF000000, 0.55f), 0.78f)}));
            ImageView iv = V.image(act, ImageView.ScaleType.FIT_CENTER);
            iv.setImageDrawable(copyDrawable(a.icon));
            int is = Math.round(ht * 0.42f);
            inner.addView(iv, U.flp(is, is, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, ht * 0.14f / U.k, 0, 0));
            TextView tv = V.text(act, a.label, 11.5f, 600, V.TEXT);
            tv.setGravity(Gravity.CENTER);
            V.ellipsize(tv);
            inner.addView(tv, U.flp(U.MATCH, U.WRAP, Gravity.BOTTOM, 8, 0, 8, 8));
        }

        if (inDock) {
            final int insetPx = V.dp(7);
            View badge = new View(act) {
                private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(android.graphics.Canvas c) {
                    int bw = getWidth(), bh = getHeight();
                    if (bw <= 0 || bh <= 0) return;
                    float cx = bw * 0.5f, cy = bh * 0.5f;
                    float stroke = Math.max(1f, V.dpf(1f));
                    float rad = Math.min(bw, bh) * 0.5f - stroke;
                    // Subtle dark halo so the accent dot stays crisp on bright tiles too
                    p.setStyle(android.graphics.Paint.Style.FILL);
                    p.setColor(0xCC0A0D14);
                    c.drawCircle(cx, cy, rad + stroke, p);
                    // Glowing accent dot
                    p.setColor(V.accent());
                    c.drawCircle(cx, cy, rad, p);
                }
            };
            FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(V.dp(8), V.dp(8), Gravity.TOP | Gravity.END);
            dp.setMargins(0, insetPx, insetPx, 0);
            inner.addView(badge, dp);
        }

        wrap.addView(inner, new FrameLayout.LayoutParams(w, ht, Gravity.CENTER));

        final View glassCap = new View(act);
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x26FFFFFF, 0x05FFFFFF, 0x00FFFFFF, 0x10FFFFFF});
        gd.setCornerRadius(V.dpf(radDp));
        gd.setStroke(Math.max(1, V.dp(0.75f)), V.EDGE_LIGHT);
        glassCap.setBackground(Finish.cap(glassCap, V.dpf(radDp), gd));
        wrap.addView(glassCap, new FrameLayout.LayoutParams(w, ht, Gravity.CENTER));

        final View ring = new View(act);
        if (Finish.kind == Finish.LIQUID_GLASS) {
            final float radPx = V.dpf(radDp + 1.5f);
            ring.setBackground(new Drawable() {
                private final android.graphics.Paint glow = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                private final android.graphics.Paint rim = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                private final android.graphics.RectF rect = new android.graphics.RectF();
                private int lastW = -1, lastH = -1;
                {
                    glow.setStyle(android.graphics.Paint.Style.STROKE);
                    glow.setStrokeWidth(V.dpf(3.5f));
                    glow.setColor(0x26FFFFFF);
                    if (!U.lowRam(act) && android.os.Build.VERSION.SDK_INT >= 33) {
                        glow.setMaskFilter(new android.graphics.BlurMaskFilter(V.dpf(3.5f), android.graphics.BlurMaskFilter.Blur.NORMAL));
                    }
                    rim.setStyle(android.graphics.Paint.Style.STROKE);
                    rim.setStrokeWidth(Math.max(1f, V.dpf(0.95f)));
                }
                @Override public void draw(android.graphics.Canvas c) {
                    int cw = getBounds().width(), ch = getBounds().height();
                    if (cw <= 0 || ch <= 0) return;
                    if (cw != lastW || ch != lastH) {
                        lastW = cw; lastH = ch;
                        rim.setShader(new android.graphics.LinearGradient(0, 0, cw, ch,
                                new int[] {0xD8FFFFFF, 0x48FFFFFF, 0x28FFFFFF, 0x8CFFFFFF},
                                new float[] {0f, 0.35f, 0.65f, 1f}, android.graphics.Shader.TileMode.CLAMP));
                    }
                    float ins = V.dpf(1.8f);
                    rect.set(ins, ins, cw - ins, ch - ins);
                    c.drawRoundRect(rect, radPx, radPx, glow);
                    c.drawRoundRect(rect, radPx, radPx, rim);
                }
                @Override public void setAlpha(int a) { glow.setAlpha(a); rim.setAlpha(a); invalidateSelf(); }
                @Override public void setColorFilter(android.graphics.ColorFilter cf) { glow.setColorFilter(cf); rim.setColorFilter(cf); }
                @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
            });
        } else {
            GradientDrawable rg = V.shape(0, radDp + 3, 0);
            rg.setStroke(V.dp(1.5f), V.FOCUS);
            ring.setBackground(rg);
        }
        ring.setAlpha(0f);
        wrap.addView(ring, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        wrap.setContentDescription(a.label);
        wrap.setOnFocusChangeListener((v, has) -> {
            boolean liquid = Finish.kind == Finish.LIQUID_GLASS;
            int ms = lowRamDev ? 65 : V.FOCUS_MS;
            wrap.animate().scaleX(has ? (liquid ? 1.07f : V.FOCUS_ZOOM) : 1f)
                    .scaleY(has ? (liquid ? 1.07f : V.FOCUS_ZOOM) : 1f)
                    .setDuration(ms).setInterpolator(new DecelerateInterpolator()).withLayer().start();
            wrap.setElevation(has && !lowRamDev ? V.dpf(14) : 0f);
            if (!lowRamDev) {
                inner.animate().alpha(has ? 1f : 0.84f).setDuration(ms).start();
                glassCap.animate().alpha(has ? 0.40f : 1f).setDuration(ms).start();
            }
            ring.animate().alpha(has ? 1f : 0f).setDuration(ms).start();
        });
        wrap.setOnClickListener(v -> Apps.launch(act, a));
        wrap.setOnLongClickListener(v -> {
            showMenu(a, inDock);
            return true;
        });
        return wrap;
    }

    private void showMenu(final Apps.App a, final boolean inDock) {
        GlassMenu menu = host.glassMenu();
        if (menu == null) return;
        final List<String> labels = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        labels.add(Tr.s(R.string.ds_open));
        acts.add(() -> Apps.launch(act, a));
        labels.add(inDock ? Tr.s(R.string.aa_unpin) : Tr.s(R.string.aa_pin));
        acts.add(() -> {
            List<Apps.App> dockApps = Apps.dock(act, host.installedApps());
            List<String> order = new ArrayList<>();
            for (Apps.App d : dockApps) if (!d.pkg.equals(a.pkg)) order.add(d.pkg);
            if (!inDock) {
                if (order.size() >= Apps.DOCK_MAX) {
                    Say.show(act, Tr.s(R.string.aa_dock_full), android.widget.Toast.LENGTH_SHORT);
                    return;
                }
                order.add(a.pkg);
            }
            Apps.saveDock(act, order);
            rebuild(a.pkg);
        });
        labels.add(Tr.s(R.string.aa_hide));
        acts.add(() -> {
            SharedPreferences prefs = host.prefs();
            if (prefs != null) prefs.edit().putBoolean("hide_" + a.pkg, true).apply();
            if (inDock) {
                List<Apps.App> dockApps = Apps.dock(act, host.installedApps());
                List<String> order = new ArrayList<>();
                for (Apps.App d : dockApps) if (!d.pkg.equals(a.pkg)) order.add(d.pkg);
                Apps.saveDock(act, order);
            }
            rebuild(null);
        });
        if (Apps.removable(act, a.pkg)) {
            labels.add(Tr.s(R.string.aa_uninstall));
            acts.add(() -> Apps.uninstall(act, a.pkg));
        }
        labels.add(Tr.s(R.string.hm_app_info));
        acts.add(() -> Apps.start(act, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", a.pkg, null))));
        menu.show(a.label, labels.toArray(new String[0]), which -> acts.get(which).run());
    }

    private Drawable copyDrawable(Drawable d) {
        if (d == null) return null;
        Drawable.ConstantState cs = d.getConstantState();
        return cs != null ? cs.newDrawable(act.getResources()).mutate() : d;
    }
}
