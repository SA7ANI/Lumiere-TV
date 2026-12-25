package com.lumiere.tv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * One streaming service (e.g. Netflix, Apple TV+, Disney+) as it appears in Nuvio — upgraded to
 * v4.0 full-bleed cinema backdrops, Shade vignette, official TMDB logos, concentric outer focus
 * rings, and the native Liquid Glass Details Sheet on click.
 */
public class ServiceActivity extends Activity {
    private static final float EDGE = 48, TOP_H = 264;

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (U.isNetflixButton(e)) return true;
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) U.playUiTick(this, e.getKeyCode());
        return super.dispatchKeyEvent(e);
    }

    private Streaming.Service svc;
    private FrameLayout root;
    private HeroWall wall;
    private Shade shade;
    private LinearLayout info, grid, emptyActions;
    private View retryBtn, setupBtn;
    private ImageView titleLogo;
    private TextView kicker, titleText, meta, status, badgeSub;
    private ScrollView scroll;
    private DetailsSheet details;
    private GlassMenu glassMenu;
    private CatalogGridSheet gridSheet;
    private View lastFocusedCard;
    private List<Nuvio.Item> items = new ArrayList<>();
    private List<Streaming.Row> rows = new ArrayList<>();
    private final List<Runnable> pendingRowMaterializers = new ArrayList<>();
    private int shown = -1, pending = -1;
    private final Runnable showPending = () -> { if (pending >= 0) show(pending); };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.init(this);
        V.init(this);
        svc = Streaming.find(getIntent().getStringExtra("service"));

        root = new FrameLayout(this);
        root.setBackgroundColor(V.BG);
        getWindow().setBackgroundDrawable(null);

        // Full-bleed cinema backdrop + lockstep ambient Shade vignette (matches HomeActivity)
        wall = new HeroWall(this);
        wall.setDriftMs(26000);
        wall.setTone(V.eveningNow(this) ? 1f : 0f);
        root.addView(wall, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        shade = new Shade(this);
        root.addView(shade, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        shade.set(V.BG, null);

        // Soft bottom shelf scrim so poster rows always pop cleanly over bright artwork
        View shelfScrim = new View(this);
        shelfScrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[] {0xF206080E, 0xCC06080E, 0x5506080E, 0x0006080E}));
        root.addView(shelfScrim, U.flp(U.MATCH, V.dp(280), Gravity.BOTTOM));

        // Top-left: compact ultra-clear Liquid Glass service pill
        LinearLayout badge = U.row(this);
        badge.setGravity(Gravity.CENTER_VERTICAL);
        badge.setPadding(V.dp(8), V.dp(4), V.dp(12), V.dp(4));
        GradientDrawable badgeBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x1CFFFFFF, 0x0CFFFFFF});
        badgeBg.setCornerRadius(V.dpf(15));
        badgeBg.setStroke(Math.max(1, V.dp(0.9f)), 0x3AFFFFFF);
        badge.setBackground(Finish.onPicture(badge, V.dpf(15), false, badgeBg));

        final ImageView cover = new ImageView(this);
        final boolean coverFallbackLogo = svc.cover == null && svc.logo != null;
        cover.setScaleType(coverFallbackLogo ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(V.shape(svc.color, 6, 0));
        if (coverFallbackLogo) cover.setPadding(V.dp(3), V.dp(2), V.dp(3), V.dp(2));
        cover.setClipToOutline(true);
        badge.addView(cover, new LinearLayout.LayoutParams(V.dp(34), V.dp(20)));
        String thumbUrl = svc.cover != null ? svc.cover : svc.logo;
        Img.load(this, thumbUrl, V.dp(46), bm -> {
            if (bm != null) cover.setImageBitmap(coverFallbackLogo ? LogoFit.forDarkBg(bm) : bm);
        });

        TextView svcName = V.text(this, svc.name, 11.5f, 700, V.TEXT);
        svcName.setShadowLayer(V.dpf(4), 0, V.dpf(1), 0x80000000);
        badge.addView(svcName, lpm(U.WRAP, U.WRAP, 9, 0, 0, 0));

        View sep = new View(this);
        sep.setBackgroundColor(0x3DFFFFFF);
        badge.addView(sep, lpm(Math.max(1, V.dp(1)), V.dp(11), 9, 0, 9, 0));

        badgeSub = V.caps(this, Tr.s(R.string.sv_on, U.playerLabel(this, U.playerPkg(this))), 8, U.alpha(V.TEXT, 0.72f));
        badge.addView(badgeSub);

        FrameLayout.LayoutParams bp = U.flp(U.WRAP, V.dp(28), Gravity.TOP | Gravity.START);
        bp.leftMargin = V.px(EDGE);
        bp.topMargin = V.px(26);
        root.addView(badge, bp);
        root.setClipChildren(false); // the badge's shadow (Crystal, Basalt)

        // Pure Cinema Hero block (official TMDB logo / 2-line title + meta — full synopsis in Details)
        info = U.col(this);
        kicker = V.caps(this, "", 9, V.accent());
        kicker.setShadowLayer(V.dpf(8), 0, V.dpf(1.5f), 0xB3000000);
        info.addView(kicker);

        titleLogo = V.image(this, ImageView.ScaleType.FIT_START);
        titleLogo.setAdjustViewBounds(true);
        titleLogo.setMaxHeight(V.dp(V.still(80)));
        titleLogo.setMaxWidth(V.dp(V.still(400)));
        titleLogo.setVisibility(View.GONE);
        info.addView(titleLogo, lpm(U.WRAP, U.WRAP, 0, 7, 0, 0));

        titleText = V.text(this, "", V.still(38), 800, V.TEXT);
        titleText.setLetterSpacing(-0.025f);
        titleText.setMaxLines(2);
        titleText.setEllipsize(TextUtils.TruncateAt.END);
        titleText.setLineSpacing(0, 0.94f);
        titleText.setMaxWidth(V.dp(V.still(500)));
        titleText.setShadowLayer(V.dpf(12), 0, V.dpf(2.5f), 0xBF000000);
        info.addView(titleText, lpm(U.WRAP, U.WRAP, 0, 6, 0, 0));

        meta = V.text(this, "", 12.5f, 500, U.alpha(V.TEXT, 0.86f));
        meta.setShadowLayer(V.dpf(8), 0, V.dpf(1.5f), 0xB3000000);
        info.addView(meta, lpm(U.WRAP, U.WRAP, 0, 8, 0, 0));

        FrameLayout.LayoutParams ip = U.flp(U.WRAP, V.dp(V.still(TOP_H - 72)), Gravity.TOP | Gravity.START);
        ip.leftMargin = V.px(EDGE);
        ip.topMargin = V.dp(V.still(62));
        info.setGravity(Gravity.BOTTOM);
        root.addView(info, ip);

        // Rows: their own fixed area below the spotlight
        scroll = new AnchoredScroll(this);
        scroll.setFocusable(false); // only its posters: a menu over it blocks those, and Down went to the list itself
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(false);
        grid = U.col(this);
        grid.setPadding(0, V.dp(6), 0, V.dp(160));
        scroll.addView(grid, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
        FrameLayout.LayoutParams sp = U.flp(U.MATCH, U.MATCH, Gravity.TOP);
        sp.topMargin = V.dp(V.still(TOP_H)); // at Large the rows get the room, with their captions
        root.addView(scroll, sp);

        status = V.dim(V.text(this, Tr.s(R.string.sv_loading, svc.name), 11, 500, V.TEXT), 0.7f);
        FrameLayout.LayoutParams stp = U.flp(U.WRAP, U.WRAP, Gravity.TOP | Gravity.START);
        stp.leftMargin = V.px(EDGE);
        stp.topMargin = V.dp(V.still(TOP_H + 20));
        root.addView(status, stp);

        emptyActions = U.row(this);
        emptyActions.setGravity(Gravity.CENTER_VERTICAL);
        emptyActions.setVisibility(View.GONE);
        emptyActions.setClipChildren(false);
        emptyActions.setClipToPadding(false);
        LinearLayout retryPill = V.pill(this, 36, 16, 16);
        TextView retryLbl = V.text(this, Tr.s(R.string.retry), 11.5f, 600, V.TEXT);
        retryPill.addView(retryLbl);
        retryPill.setOnClickListener(v -> {
            emptyActions.setVisibility(View.GONE);
            status.setVisibility(View.VISIBLE);
            status.setText(Tr.s(R.string.sv_loading, svc.name));
            loadCatalog();
        });
        retryBtn = retryPill;
        emptyActions.addView(retryPill);

        LinearLayout setupPill = V.pill(this, 36, 16, 16);
        TextView setupLbl = V.text(this, Tr.s(R.string.open_phone_setup), 11.5f, 600, V.TEXT);
        setupPill.addView(setupLbl);
        setupPill.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)
                .putExtra(SettingsActivity.EXTRA_PAGE, "backup")));
        setupBtn = setupPill;
        emptyActions.addView(setupPill, lpm(U.WRAP, V.dp(36), 10, 0, 0, 0));

        FrameLayout.LayoutParams ep = U.flp(U.WRAP, U.WRAP, Gravity.TOP | Gravity.START);
        ep.leftMargin = V.px(EDGE);
        ep.topMargin = V.dp(V.still(TOP_H + 54));
        root.addView(emptyActions, ep);

        details = new DetailsSheet(this, root, false, () -> {
            if (lastFocusedCard != null) lastFocusedCard.post(lastFocusedCard::requestFocus);
        });
        glassMenu = new GlassMenu(this, root);
        gridSheet = new CatalogGridSheet(this, root, details, glassMenu);

        setContentView(root);
        V.unclipAll(grid);

        // Start on the service's own backdrop and logo
        kicker.setText(Tr.s(R.string.sv_streaming_on, U.playerLabel(this, U.playerPkg(this))));
        titleText.setText(svc.name);
        String heroUrl = Streaming.heroFor(this, svc, uri ->
                Img.load(this, uri, HomeActivity.WALL_W, bm -> { if (bm != null && shown < 0) showBack(bm); }));
        if (heroUrl != null) Img.load(this, heroUrl, HomeActivity.WALL_W, bm -> { if (bm != null && shown < 0) showBack(bm); });
        if (svc.logo != null) Img.load(this, svc.logo, V.dp(340), bm -> {
            if (bm != null && shown < 0) { titleLogo.setImageBitmap(LogoFit.forDarkBg(bm)); titleLogo.setVisibility(View.VISIBLE); titleText.setVisibility(View.GONE); }
        });
        loadCatalog();
    }

    private void loadCatalog() {
        Streaming.load(this, svc.key, rs -> {
            List<Nuvio.Item> list = new ArrayList<>();
            for (Streaming.Row r : rs) list.addAll(r.items);
            items = list;
            rows = rs;
            String fb = Streaming.fallbackRegion(svc.key);
            String noKey = Streaming.regionNeedsKey(this);
            if (list.isEmpty()) {
                status.setVisibility(View.VISIBLE);
                status.setText(noKey != null ? Tr.s(R.string.sv_key_needed, noKey) : Tr.s(R.string.sv_load_failed, svc.name));
                if (setupBtn != null) setupBtn.setVisibility(noKey != null ? View.VISIBLE : View.GONE);
                if (emptyActions != null) {
                    emptyActions.setVisibility(View.VISIBLE);
                    V.unclip(emptyActions);
                }
                if (retryBtn != null) retryBtn.post(retryBtn::requestFocus);
                return;
            }
            status.setVisibility(View.GONE);
            if (emptyActions != null) emptyActions.setVisibility(View.GONE);
            if (!TextUtils.isEmpty(fb)) badgeSub.setText(Tr.s(R.string.sv_catalog, fb));
            else if (noKey != null) badgeSub.setText(Tr.s(R.string.sv_key_needed, noKey));
            buildGrid();
        });
    }

    @Override public void onBackPressed() {
        if (glassMenu != null && glassMenu.handleBack()) return;
        if (details != null && details.handleBack()) return;
        if (gridSheet != null && gridSheet.handleBack()) return;
        super.onBackPressed();
    }

    @Override protected void onStop() {
        super.onStop();
        if (wall != null) wall.pause();
    }

    @Override protected void onStart() {
        super.onStart();
        if (wall != null) {
            wall.setTone(V.eveningNow(this) ? 1f : 0f);
            wall.resume();
        }
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) Img.clear();
    }

    @Override protected void onDestroy() {
        U.MAIN.removeCallbacks(showPending);
        pendingRowMaterializers.clear();
        if (grid != null) grid.removeAllViews();
        items = new ArrayList<>();
        rows = new ArrayList<>();
        super.onDestroy();
    }

    private LinearLayout.LayoutParams lpm(int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(V.dp(l), V.dp(t), V.dp(r), V.dp(b));
        return p;
    }

    // ------------------------------------------------------------------ rows

    private void buildGrid() {
        grid.removeAllViews();
        pendingRowMaterializers.clear();
        View f = null;
        int base = 0;
        for (int rowIdx = 0; rowIdx < rows.size(); rowIdx++) {
            Streaming.Row r = rows.get(rowIdx);
            List<Integer> idx = new ArrayList<>();
            for (int k = 0; k < r.items.size(); k++) idx.add(base + k);
            base += r.items.size();
            View first = section(r, idx, rowIdx);
            if (f == null) f = first;
        }
        if (scroll != null) {
            scroll.setOnScrollChangeListener((v, sx, sy, osx, osy) -> {
                for (int i = 0; i < pendingRowMaterializers.size(); i++) pendingRowMaterializers.get(i).run();
            });
        }
        V.unclip(grid);
        if (f != null) { final View ff = f; ff.post(ff::requestFocus); }
    }

    private View section(final Streaming.Row sr, final List<Integer> idx, int rowIdx) {
        if (idx.isEmpty()) return null;
        TextView h = V.text(this, sr.title, 12, 700, V.TEXT);
        h.setShadowLayer(V.dpf(8), 0, V.dpf(1.5f), 0xB3000000);
        LinearLayout.LayoutParams hp = lpm(U.WRAP, U.WRAP, 0, grid.getChildCount() == 0 ? 0 : 12, 0, 0);
        hp.leftMargin = V.px(EDGE);
        grid.addView(h, hp);

        final HorizontalScrollView hs = new HomeActivity.AnchoredRow(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setHorizontalFadingEdgeEnabled(false);
        hs.setFocusable(false);
        hs.setClipChildren(false);
        hs.setClipToPadding(false);
        final LinearLayout row = U.row(this);
        row.setGravity(Gravity.TOP);
        row.setPadding(V.px(EDGE), V.dp(14), V.px(EDGE), V.dp(14));
        row.setClipChildren(false);
        row.setClipToPadding(false);
        hs.addView(row);
        grid.addView(hs, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        final int lblMode = U.prefs(this).getInt(U.P_POSTER_LABELS, 1);
        final boolean seeAllStart = U.prefs(this).getBoolean(U.P_SEE_ALL_START, false);
        final int ph = V.dp(130), pw = Math.round(ph * 2f / 3f), pad = V.dp(3);
        final boolean hasSeeAll = sr.moreUrl != null || idx.size() >= 10;
        final int initialCount = Math.min(idx.size(), rowIdx < 3 ? 10 : 6);
        final boolean[] expanded = { initialCount >= idx.size() };
        final View[] bounds = new View[2]; // [0]=first, [1]=last
        final View[] seeAllEndHolder = new View[2]; // [0]=root view in row, [1]=focusable wrap

        final Runnable[] appendRest = new Runnable[1];
        final java.util.function.IntConsumer addCardAt = k -> {
            final int i = idx.get(k);
            final Nuvio.Item it = items.get(i);
            final LinearLayout captionBox = lblMode == 0 ? null : buildPosterCaption(it, pw + pad * 2, lblMode);
            final View card = posterCard(it, pw, ph, captionBox, lblMode, () -> {
                if (!expanded[0] && appendRest[0] != null) appendRest[0].run();
                pending = i;
                U.MAIN.removeCallbacks(showPending);
                U.MAIN.postDelayed(showPending, 180);
            });
            card.setOnClickListener(v -> {
                lastFocusedCard = card;
                details.show(it);
            });
            card.setOnLongClickListener(v -> {
                lastFocusedCard = card;
                final boolean saved = Watchlist.contains(this, it);
                final List<String> players = U.installedPlayerPkgs(this);
                final String openLbl = Tr.s(R.string.open_in, U.playerLabel(this, U.playerPkg(this)));
                final boolean multi = players.size() > 1;
                String[] opts = multi
                        ? new String[] {Tr.s(R.string.details), openLbl, Tr.s(R.string.open_with), saved ? Tr.s(R.string.wl_remove) : Tr.s(R.string.wl_add)}
                        : new String[] {Tr.s(R.string.details), openLbl, saved ? Tr.s(R.string.wl_remove) : Tr.s(R.string.wl_add)};
                glassMenu.show(it.title, opts, which -> {
                    if (which == 0) details.show(it);
                    else if (which == 1) Streaming.open(this, it);
                    else if (multi && which == 2) {
                        String[] pLabels = new String[players.size()];
                        for (int pi = 0; pi < players.size(); pi++) pLabels[pi] = U.playerLabel(this, players.get(pi));
                        glassMenu.show(Tr.s(R.string.open_with), pLabels, pi -> Streaming.openIn(this, it, players.get(pi)));
                    } else if (saved) {
                        Watchlist.remove(this, it, null);
                    } else {
                        Watchlist.add(this, it, null);
                    }
                });
                return true;
            });
            boolean isLast = k == idx.size() - 1 && !(hasSeeAll && !seeAllStart);
            View toAdd;
            LinearLayout.LayoutParams cp;
            if (captionBox == null) {
                cp = new LinearLayout.LayoutParams(pw + pad * 2, ph + pad * 2);
                cp.rightMargin = isLast ? 0 : V.dp(7);
                toAdd = card;
            } else {
                LinearLayout col = U.col(this);
                col.setClipChildren(false);
                col.setClipToPadding(false);
                col.addView(card, new LinearLayout.LayoutParams(pw + pad * 2, ph + pad * 2));
                col.addView(captionBox, lpm(pw + pad * 2, U.WRAP, 0, 4, 0, 0));
                cp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
                cp.rightMargin = isLast ? 0 : V.dp(7);
                toAdd = col;
            }
            int insertIdx = (seeAllEndHolder[0] != null) ? Math.max(0, row.indexOfChild(seeAllEndHolder[0])) : row.getChildCount();
            row.addView(toAdd, insertIdx, cp);
            if (bounds[0] == null) bounds[0] = card;
            if (seeAllEndHolder[1] == null) bounds[1] = card;
        };

        appendRest[0] = () -> {
            if (expanded[0]) return;
            expanded[0] = true;
            if (bounds[1] != null) bounds[1].setNextFocusRightId(View.NO_ID);
            for (int k = initialCount; k < idx.size(); k++) addCardAt.accept(k);
            View lastView = seeAllEndHolder[1] != null ? seeAllEndHolder[1] : bounds[1];
            if (lastView != null) {
                if (lastView != bounds[0] && lastView.getId() == View.NO_ID) lastView.setId(View.generateViewId());
                lastView.setNextFocusRightId(lastView.getId());
                bounds[1] = lastView;
            }
            V.unclip(row);
        };

        final boolean[] materialized = { false };
        final Runnable materializeRow = () -> {
            if (materialized[0]) return;
            materialized[0] = true;
            if (hasSeeAll && seeAllStart) {
                View[] more = seeAllCard(sr, pw, ph, pad, lblMode);
                LinearLayout.LayoutParams mp = (LinearLayout.LayoutParams) more[0].getLayoutParams();
                if (mp == null) mp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
                mp.rightMargin = V.dp(7);
                more[0].setLayoutParams(mp);
                bounds[0] = more[1];
                bounds[1] = more[1];
                row.addView(more[0]);
            }
            for (int k = 0; k < initialCount; k++) addCardAt.accept(k);
            if (hasSeeAll && !seeAllStart) {
                View[] more = seeAllCard(sr, pw, ph, pad, lblMode);
                seeAllEndHolder[0] = more[0];
                seeAllEndHolder[1] = more[1];
                bounds[1] = more[1];
                row.addView(more[0]);
            }
            hs.setOnScrollChangeListener((v, sx, sy, osx, osy) -> {
                if (!expanded[0] && sx > V.dp(120) && appendRest[0] != null) appendRest[0].run();
            });
            if (bounds[0] != null) {
                bounds[0].setId(View.generateViewId());
                bounds[0].setNextFocusLeftId(bounds[0].getId());
            }
            if (bounds[1] != null) {
                if (bounds[1] != bounds[0]) bounds[1].setId(View.generateViewId());
                bounds[1].setNextFocusRightId(bounds[1].getId());
            }
            V.unclip(row);
        };

        if (rowIdx < 4) {
            materializeRow.run();
        } else {
            hs.setMinimumHeight(ph + V.dp(28 + (lblMode > 0 ? 30 : 0)));
            pendingRowMaterializers.add(() -> {
                if (!materialized[0] && scroll != null
                        && hs.getTop() - scroll.getScrollY() < scroll.getHeight() + V.dp(320)) {
                    materialized[0] = true;
                    hs.post(materializeRow);
                }
            });
        }
        return bounds[0];
    }

    private View[] seeAllCard(final Streaming.Row sr, int w, int h, int pad, int lblMode) {
        final FrameLayout wrap = new FrameLayout(this);
        wrap.setFocusable(true);
        wrap.setFocusableInTouchMode(true);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);

        final FrameLayout card = new FrameLayout(this);
        card.setBackground(Finish.card(card, V.dpf(10), false, V.shape(0x1EFFFFFF, 10, 0)));
        V.round(card, 10);

        LinearLayout inner = U.col(this);
        inner.setGravity(Gravity.CENTER);
        TextView plus = V.text(this, "+", 22, 500, V.TEXT);
        inner.addView(plus, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
        TextView lbl = V.text(this, Tr.s(R.string.see_all), 11, 700, V.TEXT);
        lbl.setGravity(Gravity.CENTER);
        inner.addView(lbl, lpm(U.WRAP, U.WRAP, 4, 4, 4, 0));
        card.addView(inner, new FrameLayout.LayoutParams(U.WRAP, U.WRAP, Gravity.CENTER));
        wrap.addView(card, new FrameLayout.LayoutParams(w, h, Gravity.CENTER));

        final View ring = new View(this);
        ring.setBackground(V.focusRing(13, 1.5f));
        ring.setAlpha(0f);
        ring.setZ(2f);
        wrap.addView(ring, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        wrap.setContentDescription(Tr.s(R.string.see_all));
        wrap.setOnFocusChangeListener((v, has) -> {
            v.animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f).setDuration(V.FOCUS_MS)
                    .setInterpolator(new DecelerateInterpolator()).start();
            ring.animate().alpha(has ? 1f : 0f).setDuration(V.FOCUS_MS).start();
        });
        wrap.setOnClickListener(v -> {
            if (gridSheet == null) return;
            lastFocusedCard = wrap;
            CatalogGridSheet.MoreLoader loader = sr.moreUrl == null ? null : cb ->
                    U.IO.execute(() -> cb.onItems(Streaming.loadMorePages(this, sr, 6)));
            gridSheet.show(sr.title, svc.name, sr.items, loader, wrap);
        });
        if (lblMode == 0) {
            wrap.setLayoutParams(new LinearLayout.LayoutParams(w + pad * 2, h + pad * 2));
            return new View[] {wrap, wrap};
        }
        LinearLayout col = U.col(this);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        col.addView(wrap, new LinearLayout.LayoutParams(w + pad * 2, h + pad * 2));
        TextView sp = V.text(this, " ", 10, 600, 0x00000000);
        col.addView(sp, lpm(w + pad * 2, U.WRAP, 0, 4, 0, 0));
        TextView sp2 = V.text(this, " ", 8.5f, 400, 0x00000000);
        col.addView(sp2, lpm(w + pad * 2, U.WRAP, 0, 1, 0, 0));
        col.setLayoutParams(new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
        return new View[] {col, wrap};
    }

    private LinearLayout buildPosterCaption(Nuvio.Item it, int widthPx, int lblMode) {
        LinearLayout cap = U.col(this);
        cap.setPadding(V.dp(3), 0, V.dp(3), 0);
        cap.setAlpha(lblMode == 2 ? 0.88f : 0f);
        TextView title = V.text(this, it.title == null ? "" : it.title, 10, 600, V.TEXT);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setShadowLayer(V.dpf(6), 0, V.dpf(1), 0xCC000000);
        cap.addView(title, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
        TextView yr = V.text(this, TextUtils.isEmpty(it.year) ? " " : it.year, 8.5f, 400,
                TextUtils.isEmpty(it.year) ? 0x00000000 : U.alpha(V.TEXT, 0.65f));
        yr.setSingleLine(true);
        yr.setShadowLayer(V.dpf(5), 0, V.dpf(1), TextUtils.isEmpty(it.year) ? 0 : 0xCC000000);
        cap.addView(yr, lpm(U.MATCH, U.WRAP, 0, 1, 0, 0));
        return cap;
    }

    /** Tall poster card with concentric outer white focus ring (zero clipping). */
    private View posterCard(Nuvio.Item it, int w, int h, final View captionBox, final int lblMode, Runnable onFocus) {
        final FrameLayout wrap = new FrameLayout(this);
        wrap.setFocusable(true);
        wrap.setFocusableInTouchMode(true);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);

        final FrameLayout card = new FrameLayout(this);
        card.setBackground(V.shape(0xFF161922, 10, 0));
        V.round(card, 10);
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(iv, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        final TextView t = V.text(this, it.title, 10, 600, U.alpha(V.TEXT, 0.85f));
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(3);
        card.addView(t, U.flp(U.MATCH, U.WRAP, Gravity.CENTER, 6, 0, 6, 0));
        String art = it.posterTall != null ? it.posterTall : it.cardArt();
        Img.load(this, art, w, b -> { if (b != null) { iv.setImageBitmap(b); t.setVisibility(View.GONE); } });
        wrap.addView(card, new FrameLayout.LayoutParams(w, h, Gravity.CENTER));

        final View ring = new View(this);
        ring.setBackground(V.focusRing(13, 1.5f));
        ring.setAlpha(0f);
        ring.setZ(2f);
        wrap.addView(ring, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        wrap.setContentDescription(it.title);
        wrap.setOnFocusChangeListener((v, has) -> {
            v.animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f).setDuration(V.FOCUS_MS)
                    .setInterpolator(new DecelerateInterpolator()).start();
            ring.animate().alpha(has ? 1f : 0f).setDuration(V.FOCUS_MS).start();
            if (captionBox != null) {
                float targetAlpha = has ? 1f : (lblMode == 2 ? 0.84f : 0f);
                captionBox.animate().alpha(targetAlpha).setDuration(150).start();
            }
            if (has) onFocus.run();
        });
        return wrap;
    }

    // ------------------------------------------------------------------ spotlight

    private void show(final int i) {
        if (i < 0 || i >= items.size() || i == shown) return;
        shown = i;
        final Nuvio.Item it = items.get(i);
        kicker.setText("series".equals(it.type) ? Tr.s(R.string.one_series) : Tr.s(R.string.film));
        int tLen = it.title == null ? 0 : it.title.length();
        titleText.setTextSize(TypedValue.COMPLEX_UNIT_PX, V.dpf(V.still(tLen > 28 ? 30f : 38f)));
        titleText.setText(it.title);
        titleText.setVisibility(View.VISIBLE);
        titleLogo.setVisibility(View.GONE);
        titleLogo.setImageDrawable(null);

        final Img.Cb logoCb = bm -> {
            if (shown != i || bm == null) return;
            titleLogo.setImageBitmap(bm);
            titleLogo.setVisibility(View.VISIBLE);
            titleText.setVisibility(View.GONE);
        };
        if (!TextUtils.isEmpty(it.logo)) {
            Img.load(this, it.logo, V.dp(380), logoCb);
        } else if (it.tmdbId > 0) {
            final Context app = getApplicationContext();
            U.IO.execute(() -> {
                String l = Streaming.tmdbLogo(app, it);
                if (l != null) U.MAIN.post(() -> { it.logo = l; Img.load(this, l, V.dp(380), logoCb); });
            });
        }
        // Prefetch next item's logo
        if (i + 1 < items.size()) {
            final Nuvio.Item nx = items.get(i + 1);
            if (TextUtils.isEmpty(nx.logo) && nx.tmdbId > 0) {
                final Context app = getApplicationContext();
                U.IO.execute(() -> {
                    String l = Streaming.tmdbLogo(app, nx);
                    if (l != null) nx.logo = l;
                });
            }
        }

        String m = it.meta();
        meta.setText(TextUtils.isEmpty(m) ? "" : m);
        U.gone(meta, TextUtils.isEmpty(m));
        info.setAlpha(0.35f);
        info.animate().alpha(1f).setDuration(200).setInterpolator(V.EASE_OUT).start();
        Img.load(this, Img.sized(it.art(), HomeActivity.tmdbWallSize()), HomeActivity.WALL_W, bm -> {
            if (shown != i) return;
            if (bm != null) { showBack(bm); return; }
            // no picture for this title (or it didn't load): the service's own, never the last title's
            Img.load(this, svc.hero, HomeActivity.WALL_W, hb -> {
                if (shown != i) return;
                if (hb != null) showBack(hb);
                else { // the plain backdrop, and no colour: an older title's, still on its way, never lands on it (Codex)
                    if (wall != null) wall.release();
                    showColour(null, ++colourTurn);
                }
            });
        });
    }

    private void showBack(final Bitmap bm) {
        if (wall != null) {
            wall.show(bm);
            if (root.getBackground() != null) root.setBackground(null);
        }
        final int turn = ++colourTurn; // an older title's colour, worked out later, never wins
        // Colours from artwork off: the page stays neutral, as Home does
        if (!U.prefs(this).getBoolean("art_colours", true)) { showColour(null, turn); return; }
        final Bitmap sample = bm;
        U.ART.execute(() -> {
            final Integer c = ArtColor.extract(sample);
            U.MAIN.post(() -> showColour(c, turn));
        });
    }

    private int colourTurn;

    private void showColour(Integer c, int turn) {
        if (turn != colourTurn || isDestroyed()) return;
        if (shade != null) shade.set(V.BG, c != null ? ArtColor.asGlow(c) : null);
        if (kicker != null) kicker.setTextColor(c != null ? ArtColor.asAccent(c) : V.accent());
    }

    /** Vertical scroller that keeps the focused row's title at the top and clips rows cleanly. */
    static final class AnchoredScroll extends ScrollView {
        AnchoredScroll(Context c) { super(c); setOverScrollMode(View.OVER_SCROLL_NEVER); }
        @Override protected void dispatchDraw(Canvas c) {
            int save = c.save();
            c.clipRect(getScrollX(), getScrollY(), getScrollX() + getWidth(), getScrollY() + getHeight());
            super.dispatchDraw(c);
            c.restoreToCount(save);
        }
        @Override public boolean arrowScroll(int direction) {
            if ((direction == FOCUS_DOWN || direction == FOCUS_UP)
                    && android.view.FocusFinder.getInstance().findNextFocus(this, findFocus(), direction) == null) {
                return false;
            }
            return super.arrowScroll(direction);
        }
        @Override protected int computeScrollDeltaToGetChildRectOnScreen(Rect r) {
            if (getChildCount() == 0) return 0;
            int max = Math.max(0, getChildAt(0).getHeight() - getHeight());
            int target = Math.max(0, Math.min(max, r.top - V.dp(30)));
            return target - getScrollY();
        }
    }
}
