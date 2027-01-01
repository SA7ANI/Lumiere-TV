package com.lumiere.tv;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.widget.Toast;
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
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * All apps, v4.0 Liquid Glass: floats over your live blurred cinema backdrop with translucent
 * glass cards, concentric outer white focus rings, and an inline Cinema Dock reorder strip.
 */
public class AllAppsActivity extends Activity {
    private LinearLayout list;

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
    private ScrollView scroll;
    private GlassMenu glassMenu;
    private SharedPreferences prefs;
    private List<Apps.App> allApps = new ArrayList<>();
    private List<Apps.App> dockApps = new ArrayList<>();
    private String activeCat = "";
    private String appQuery = "";
    /** The tile being moved within its group (Change order, 1.8.0), and the line at the bottom that says how. */
    private View movingTile;
    private TextView moveHint;
    /** An app changed while one was being moved, in the dock or in its group: the list is read again once the move ends. */
    private boolean readAfterMove;
    /** A dock chip's tag: this before its app, so the focus can go back to the chip rather than the app's tile. */
    static final String DOCK_TAG = "dock:";
    /** Android's count of app changes when this list was read ({@link Apps#changeCount}), and which read is newest. */
    private int appsSeen = -1;
    private int loadGen;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.init(this);
        V.init(this);
        prefs = U.prefs(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(V.BG);

        // Live blurred cinema backdrop from HomeActivity shining gently behind the glass UI
        Bitmap blurred = Glass.latestBlurred();
        if (blurred != null && !blurred.isRecycled()) {
            ImageView bg = V.image(this, ImageView.ScaleType.CENTER_CROP);
            bg.setImageBitmap(blurred);
            bg.setAlpha(0.42f);
            root.addView(bg, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        }

        View veil = new View(this);
        veil.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xB8080A10, 0xCC090B12, 0xDF07090F}));
        root.addView(veil, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        View glow = Ui.gradient(this, GradientDrawable.Orientation.BL_TR, U.alpha(V.accent(), 0.14f), 0x00000000, 0x00000000);
        root.addView(glow, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        ScrollView sv = new ScrollView(this);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll = sv;
        sv.setVerticalScrollBarEnabled(false);
        sv.setVerticalFadingEdgeEnabled(true);
        sv.setFadingEdgeLength(V.dp(30));
        sv.setClipToPadding(false);
        sv.setClipChildren(false);
        list = U.col(this);
        int edge = V.edge(this);
        list.setPadding(V.px(edge), V.dp(30), V.px(edge), V.dp(42));
        list.setClipChildren(false);
        list.setClipToPadding(false);
        sv.addView(list, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
        root.addView(sv, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        moveHint = V.text(this, Tr.s(R.string.aa_order_hint) + "  \u00b7  " + Tr.s(R.string.aa_ok_drop), 10.5f, 600, V.TEXT);
        moveHint.setPadding(V.dp(14), V.dp(6), V.dp(14), V.dp(6));
        GradientDrawable mh = V.shape(0xF0141822, 14, 0);
        mh.setStroke(Math.max(1, V.dp(1)), V.accent());
        moveHint.setBackground(mh);
        moveHint.setVisibility(View.GONE);
        FrameLayout.LayoutParams mhp = new FrameLayout.LayoutParams(U.WRAP, U.WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        mhp.bottomMargin = V.dp(12);
        root.addView(moveHint, mhp);
        glassMenu = new GlassMenu(this, root);
        glassMenu.near = new GlassMenu.Near() {
            @Override public boolean now() { return true; }
            @Override public float corner(View item) { return V.dpf(15); }
            @Override public float ring() { return V.ring(); }
            @Override public int pad(View item) { return V.dp(3); }
        };
        setContentView(root);
        V.unclipAll(root);

        IntentFilter f = new IntentFilter(Intent.ACTION_PACKAGE_REMOVED);
        f.addDataScheme("package");
        registerReceiver(gone, f);
        load(null);
    }

    /**
     * Back from another app (the Play Store, say): an app installed or removed meanwhile shows here at once, so it
     * can be pinned without leaving (Codex's beta.6 review, F3). Not while an app is being moved.
     * On resume, not restart: Android TV's Settings and App info open as a see-through side panel, so All apps
     * stays visible behind them and is never stopped; an app uninstalled there would keep its tile (beta.7 on the
     * Shield). The check is one cheap call; right after onCreate it finds nothing new. While an app is being moved
     * (in the dock, or in its group), a change waits until the move ends (Codex's final review, F3).
     */
    @Override protected void onResume() {
        super.onResume();
        if (!Apps.changedSince(this, appsSeen)) return;
        if (moving()) readAfterMove = true;
        else load(focusKey());
    }

    private final BroadcastReceiver gone = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (!i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) onResume();
        }
    };

    @Override protected void onDestroy() {
        super.onDestroy();
        try {
            unregisterReceiver(gone);
        } catch (IllegalArgumentException ignored) {}
    }

    /** What has the focus: an app's tile (its package) or a dock chip ({@link #DOCK_TAG} and its package); else null. */
    private String focusKey() {
        View f = getCurrentFocus();
        return f != null && f.getTag() instanceof String ? (String) f.getTag() : null;
    }

    /** Whether an app is being moved, in the dock or in its group. */
    private boolean moving() {
        return movingTile != null;
    }

    /** A move ended (OK or Back), the focus on {@code key} ({@link #focusKey}): a change held back meanwhile is read now. */
    private void moveEnded(String key) {
        if (!readAfterMove) return;
        readAfterMove = false;
        load(key);
    }

    /**
     * Reads the apps and builds the screen; only the newest read is shown. The focus goes back to where it is when
     * the read comes in, or else to {@code refocusKey} ({@link #focusKey}) if that's still there.
     */
    private void load(final String refocusKey) {
        final int gen = ++loadGen;
        appsSeen = Apps.changeCount(this); // before reading: a change while it reads is seen again
        U.IO.execute(() -> {
            final List<Apps.App> apps = Apps.load(getApplicationContext());
            U.MAIN.post(() -> {
                if (gen != loadGen || isDestroyed()) return;
                // A move started while it read: not rebuilt under it; read again once it ends (counted already)
                if (moving()) { readAfterMove = true; return; }
                allApps = apps;
                String now = focusKey();
                build(apps, now != null ? now : refocusKey);
            });
        });
    }

    @Override public void onBackPressed() {
        if (glassMenu != null && glassMenu.handleBack()) return;
        if (movingTile != null) {
            endTileMove();
            return;
        }
        super.onBackPressed();
    }

    private void build(List<Apps.App> apps, String refocusKey) {
        list.removeAllViews();
        dockApps = Apps.dock(this, apps);

        // Header
        LinearLayout hdr = U.row(this);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = V.text(this, Tr.s(R.string.hm_all_apps) + " (" + apps.size() + ")", 24, 800, V.TEXT);
        title.setShadowLayer(V.dpf(10), 0, V.dpf(2), 0xB3000000);
        hdr.addView(title);
        TextView sub = V.text(this, Tr.s(R.string.aa_ok_open) + "  \u00b7  " + Tr.s(R.string.aa_long_press), 10.5f, 500, U.alpha(V.TEXT, 0.58f));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        sp.leftMargin = V.dp(14);
        hdr.addView(sub, sp);
        list.addView(hdr, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        // Category & search filter bar
        LinearLayout filterBar = U.row(this);
        filterBar.setGravity(Gravity.CENTER_VERTICAL);
        filterBar.setClipChildren(false);
        String[][] filters = {
                {"", Tr.s(R.string.aa_filter_all)},
                {Apps.WATCH, Tr.s(R.string.aa_watch)},
                {Apps.PLAY, Tr.s(R.string.aa_play)},
                {Apps.LISTEN, Tr.s(R.string.aa_listen)},
                {Apps.TOOLS, Tr.s(R.string.aa_tools)},
        };
        for (int i = 0; i < filters.length; i++) {
            final String code = filters[i][0];
            final boolean sel = code.equals(activeCat);
            LinearLayout pill = filterPill(filters[i][1], sel, false, () -> {
                if (!code.equals(activeCat)) {
                    activeCat = code;
                    build(allApps, null);
                }
            });
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(U.WRAP, V.dp(28));
            if (i > 0) fp.leftMargin = V.dp(8);
            filterBar.addView(pill, fp);
        }
        final String searchLabel = appQuery.isEmpty() ? Tr.s(R.string.search) : "\u00d7 " + appQuery;
        LinearLayout searchPill = filterPill(searchLabel, !appQuery.isEmpty(), true, () -> {
            if (!appQuery.isEmpty()) {
                appQuery = "";
                build(allApps, null);
            } else {
                askAppSearch();
            }
        });
        LinearLayout.LayoutParams spSearch = new LinearLayout.LayoutParams(U.WRAP, V.dp(28));
        spSearch.leftMargin = V.dp(12);
        filterBar.addView(searchPill, spSearch);
        LinearLayout.LayoutParams fbp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        fbp.topMargin = V.dp(12);
        list.addView(filterBar, fbp);

        // Liquid Glass App Grid (unified N-column grid by default, or grouped by category)
        List<View> tiles = new ArrayList<>();
        List<String> tilePkgs = new ArrayList<>();
        int pad = V.dp(3);
        int edge = V.edge(this);
        List<String> order = Apps.order(prefs);
        int per = V.across(5), gap = V.dp(10);
        int cellW = (U.W - V.px(edge * 2) - gap * (per - 1)) / per;
        int w = cellW - pad * 2;
        int ht = Math.round(w * 9f / 16f);

        List<Apps.App> ordered = new ArrayList<>();
        String[] cats = activeCat.isEmpty()
                ? new String[] {Apps.WATCH, Apps.PLAY, Apps.LISTEN, Apps.TOOLS, Apps.OTHER}
                : new String[] {activeCat};
        String q = appQuery.trim().toLowerCase(java.util.Locale.ROOT);
        for (String cat : cats) {
            for (Apps.App a : Apps.inCategory(apps, cat, order)) {
                if (q.isEmpty() || a.label.toLowerCase(java.util.Locale.ROOT).contains(q)) ordered.add(a);
            }
        }
        if (!ordered.isEmpty()) {
            LinearLayout.LayoutParams spTop = new LinearLayout.LayoutParams(U.MATCH, V.dp(16));
            list.addView(new View(this), spTop);
            addAppGroup(ordered, per, w, ht, pad, gap, tiles, tilePkgs);
        }
        list.setPadding(list.getPaddingLeft(), list.getPaddingTop(), list.getPaddingRight(), V.dp(32));
        V.unclip(list);
        int at = focusAt(tilePkgs, refocusKey);
        if (at >= 0) {
            final View target = tiles.get(at);
            target.post(target::requestFocus);
        }
    }

    private void addAppGroup(List<Apps.App> in, int per, int w, int ht, int pad, int gap, List<View> tiles, List<String> tilePkgs) {
        final Group group = new Group(this, per, w + pad * 2, ht + pad * 2, gap);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        gp.bottomMargin = gap;
        list.addView(group, gp);
        for (int i = 0; i < in.size(); i++) {
            Apps.App appItem = in.get(i);
            View t = tile(appItem, w, ht, pad);
            t.setOnKeyListener((v, code, ev) -> {
                int at = group.tiles.indexOf(v);
                if (v == movingTile) return moveKey(group, at, code, ev);
                return (code == KeyEvent.KEYCODE_DPAD_LEFT && at % per == 0)
                        || (code == KeyEvent.KEYCODE_DPAD_RIGHT && (at % per == per - 1 || at == group.tiles.size() - 1));
            });
            group.add(t);
            tiles.add(t);
            tilePkgs.add(appItem.pkg);
        }
    }

    /**
     * Which tile gets the focus, in the order the tiles are laid out: {@code pkg}'s if it's there, else the first;
     * -1 with no tiles. After a new read the apps can be in another order, and the app may be gone.
     */
    static int focusAt(List<String> laidOut, String pkg) {
        if (laidOut.isEmpty()) return -1;
        int at = pkg == null ? -1 : laidOut.indexOf(pkg);
        return at >= 0 ? at : 0;
    }

    /**
     * One group's tiles (Watch, say), {@code per} across. They share one box, each placed by its margins, so a tile
     * can change places (Change order, 1.8.0) without being taken off the screen: the focus stays on it.
     */
    private static final class Group extends FrameLayout {
        final List<View> tiles = new ArrayList<>(); // in reading order
        final int per, tileW, tileH, gap;

        Group(Activity a, int per, int tileW, int tileH, int gap) {
            super(a);
            this.per = per;
            this.tileW = tileW;
            this.tileH = tileH;
            this.gap = gap;
            setClipChildren(false);
        }

        int x(int at) { return at % per * (tileW + gap); }
        int y(int at) { return at / per * (tileH + gap); }

        void add(View t) {
            int at = tiles.size();
            tiles.add(t);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(tileW, tileH);
            p.leftMargin = x(at);
            p.topMargin = y(at);
            addView(t, p);
        }

        /** Puts a tile in another place; those in between make room, sliding there from where they're seen now. */
        void move(int from, int to, boolean slide) {
            tiles.add(to, tiles.remove(from));
            for (int at = Math.min(from, to); at <= Math.max(from, to); at++) {
                View t = tiles.get(at);
                FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) t.getLayoutParams();
                float dx = p.leftMargin + t.getTranslationX() - x(at), dy = p.topMargin + t.getTranslationY() - y(at);
                p.leftMargin = x(at);
                p.topMargin = y(at);
                t.setLayoutParams(p);
                if (!slide) continue;
                t.setTranslationX(dx);
                t.setTranslationY(dy);
                t.animate().translationX(0).translationY(0).setDuration(V.FOCUS_MS).setInterpolator(new DecelerateInterpolator()).start();
            }
        }
    }

    /**
     * Where an arrow takes the tile at {@code at} of {@code size}, {@code per} across: Left and Right go on over the
     * ends of a row, Up and Down keep the column (Down to a shorter last row: its last place). It stays in its group.
     */
    static int moveTo(int code, int at, int per, int size) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: return Math.max(0, at - 1);
            case KeyEvent.KEYCODE_DPAD_RIGHT: return Math.min(size - 1, at + 1);
            case KeyEvent.KEYCODE_DPAD_UP: return at >= per ? at - per : at;
            case KeyEvent.KEYCODE_DPAD_DOWN: return at / per < (size - 1) / per ? Math.min(size - 1, at + per) : at;
            default: return at;
        }
    }

    /** Change order: from now on the arrows move this tile within its group, until OK or Back. */
    private void startTileMove(View t) {
        if (!t.isAttachedToWindow() || !t.requestFocus()) return; // the list was built again behind the menu
        movingTile = t;
        t.setActivated(true); // its ring in the accent colour
        moveHint.setVisibility(View.VISIBLE);
        Group group = (Group) t.getParent();
        follow(group, group.tiles.indexOf(t));
    }

    /** A key on the tile being moved: the arrows are its own, and each step is saved. */
    private boolean moveKey(Group group, int at, int code, KeyEvent ev) {
        if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT
                && code != KeyEvent.KEYCODE_DPAD_UP && code != KeyEvent.KEYCODE_DPAD_DOWN) return false;
        int to = moveTo(code, at, group.per, group.tiles.size());
        if (ev.getAction() != KeyEvent.ACTION_DOWN || to == at) return true;
        group.move(at, to, !prefs.getBoolean(U.P_REDUCED_MOTION, false));
        List<String> pkgs = new ArrayList<>();
        for (View t : group.tiles) pkgs.add((String) t.getTag());
        prefs.edit().putString(U.P_APPS_ORDER, TextUtils.join(",", Apps.reordered(Apps.order(prefs), pkgs))).apply();
        follow(group, to);
        return true;
    }

    /** Keeps the tile being moved in the middle of the screen, as far as the page goes: the focus doesn't change, so nothing else does. */
    private void follow(Group group, int at) {
        int y = group.getTop() + group.y(at) - (scroll.getHeight() - group.tileH) / 2;
        if (prefs.getBoolean(U.P_REDUCED_MOTION, false)) scroll.scrollTo(0, y);
        else scroll.smoothScrollTo(0, y);
    }

    private void endTileMove() {
        View t = movingTile;
        movingTile = null;
        t.setActivated(false);
        moveHint.setVisibility(View.GONE);
        moveEnded((String) t.getTag());
    }

    private LinearLayout filterPill(String text, boolean selected, boolean withSearchIcon, final Runnable onClick) {
        final LinearLayout p = U.row(this);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setFocusable(true);
        p.setFocusableInTouchMode(true);
        p.setPadding(V.dp(12), 0, V.dp(12), 0);
        final int idleFill = selected ? U.alpha(V.accent(), 0.28f) : 0x16FFFFFF;
        final int idleStroke = selected ? V.accent() : 0x33FFFFFF;
        final GradientDrawable idle = V.shape(idleFill, 14, idleStroke);
        p.setBackground(Finish.onPicture(p, V.dpf(14), selected, idle));
        if (withSearchIcon) {
            Icon ic = new Icon(this, Icon.SEARCH);
            ic.setColor(V.TEXT);
            p.addView(ic, new LinearLayout.LayoutParams(V.dp(12), V.dp(12)));
        }
        TextView tv = V.text(this, text, 11f, selected ? 700 : 500, V.TEXT);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        if (withSearchIcon) tp.leftMargin = V.dp(6);
        p.addView(tv, tp);
        p.setOnFocusChangeListener((v, has) -> {
            p.setBackground(has ? V.cinemaSurface(true, 14) : Finish.onPicture(p, V.dpf(14), selected, idle));
            p.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f).setDuration(V.FOCUS_MS).start();
        });
        p.setOnClickListener(v -> onClick.run());
        return p;
    }

    private void askAppSearch() {
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setHint(Tr.s(R.string.search));
        et.setSingleLine(true);
        et.setTextColor(0xFFFFFFFF);
        et.setHintTextColor(0x88FFFFFF);
        et.setPadding(V.dp(16), V.dp(12), V.dp(16), V.dp(12));
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(Tr.s(R.string.search))
                .setView(et)
                .setPositiveButton(Tr.s(R.string.ok), (d, w) -> {
                    appQuery = et.getText() == null ? "" : et.getText().toString().trim();
                    build(allApps, null);
                })
                .setNegativeButton(Tr.s(R.string.cancel), null)
                .show();
    }

    /** Concentric outer-ring translucent Liquid Glass app card. */
    private View tile(final Apps.App a, int w, int h, int pad) {
        final int ts = prefs == null ? Dock.SQUARE : Dock.shape(prefs.getInt(U.P_DOCK_TILE_SHAPE, Dock.SQUARE));
        final int radDp = (ts == Dock.ROUND || ts == Dock.PILL) ? 17 : ts == Dock.WIDE ? 9 : 10;
        final FrameLayout wrap = new FrameLayout(this);
        wrap.setFocusable(true);
        wrap.setFocusableInTouchMode(true);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);

        final boolean lowRamDev = U.lowRam(this);
        final FrameLayout t = new FrameLayout(this);
        V.round(t, radDp);
        if (a.banner != null) {
            t.setBackgroundColor(0x88141822);
            ImageView iv = V.image(this, ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(a.banner);
            t.addView(iv, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        } else {
            t.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {U.alpha(U.mix(a.color, 0xFFFFFFFF, 0.14f), 0.72f), U.alpha(U.mix(a.color, 0xFF000000, 0.55f), 0.78f)}));
            ImageView iv = V.image(this, ImageView.ScaleType.FIT_CENTER);
            iv.setImageDrawable(a.icon);
            int is = Math.round(h * 0.42f);
            t.addView(iv, U.flp(is, is, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, h * 0.14f / U.k, 0, 0));
            TextView tv = V.text(this, a.label, 11.5f, 600, V.TEXT);
            tv.setGravity(Gravity.CENTER);
            V.ellipsize(tv);
            t.addView(tv, U.flp(U.MATCH, U.WRAP, Gravity.BOTTOM, 8, 0, 8, 8));
        }
        if (!lowRamDev) t.setAlpha(0.80f);
        wrap.addView(t, new FrameLayout.LayoutParams(w, h, Gravity.CENTER));

        // Subtle Liquid Glass sheen + fine edge rim over each tile
        final View sheen = new View(this);
        GradientDrawable sg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x22FFFFFF, 0x04FFFFFF, 0x00FFFFFF, 0x0DFFFFFF});
        sg.setCornerRadius(V.dpf(radDp));
        sg.setStroke(Math.max(1, V.dp(0.8f)), 0x33FFFFFF);
        sheen.setBackground(Finish.cap(sheen, V.dpf(radDp), sg));
        wrap.addView(sheen, new FrameLayout.LayoutParams(w, h, Gravity.CENTER));

        // Subtle accent dot in top-right corner when pinned in the Cinema Dock
        boolean inDock = false;
        for (Apps.App d : dockApps) if (d.pkg.equals(a.pkg)) { inDock = true; break; }
        if (inDock) {
            View pinDot = new View(this);
            GradientDrawable pd = V.shape(V.accent(), 4, 0);
            pd.setStroke(Math.max(1, V.dp(1)), 0xCC0A0D14);
            pinDot.setBackground(pd);
            FrameLayout.LayoutParams pdp = new FrameLayout.LayoutParams(V.dp(7), V.dp(7), Gravity.TOP | Gravity.END);
            pdp.topMargin = pad + V.dp(6);
            pdp.rightMargin = pad + V.dp(6);
            wrap.addView(pinDot, pdp);
        }

        // Concentric outer neutral focus ring (zero clipping)
        final View ring = new View(this);
        GradientDrawable rg = V.shape(0, radDp + 3, 0), mg = V.shape(0, radDp + 3, 0);
        rg.setStroke(V.dp(1.5f), V.FOCUS);
        mg.setStroke(V.dp(2.5f), V.accent()); // while it's being moved
        StateListDrawable rings = new StateListDrawable();
        rings.addState(new int[] {android.R.attr.state_activated}, mg);
        rings.addState(new int[0], rg);
        ring.setBackground(rings);
        ring.setAlpha(0f);
        wrap.addView(ring, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        wrap.setOnFocusChangeListener((v, has) -> {
            int ms = lowRamDev ? 65 : V.FOCUS_MS;
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f)
                    .translationZ(has && !lowRamDev ? V.dpf(12) : 0)
                    .setDuration(ms).setInterpolator(new DecelerateInterpolator()).withLayer().start();
            if (!lowRamDev) t.animate().alpha(has ? 1f : 0.80f).setDuration(ms).start();
            ring.animate().alpha(has ? 1f : 0f).setDuration(ms).start();
            if (!has && v == movingTile) endTileMove();
        });
        wrap.setOnClickListener(v -> {
            if (v == movingTile) endTileMove();
            else Apps.launch(this, a);
        });
        wrap.setOnLongClickListener(v -> {
            if (v == movingTile) { endTileMove(); return true; }
            final boolean pinnedNow = isInDock(a.pkg);
            // Menu labels and what each one does (0 dock, 1-4 move to a group, 5 hide, 6 app info, 7 change order).
            // "Move to" leaves out the group the app is already in.
            final List<String> labels = new ArrayList<>();
            final List<Integer> actions = new ArrayList<>();
            labels.add(pinnedNow ? Tr.s(R.string.aa_unpin) : Tr.s(R.string.aa_pin)); actions.add(0);
            if (((Group) wrap.getParent()).tiles.size() > 1) { labels.add(Tr.s(R.string.aa_change_order)); actions.add(7); }
            String[][] groups = {{Apps.WATCH, Tr.s(R.string.aa_watch)}, {Apps.PLAY, Tr.s(R.string.aa_play)}, {Apps.LISTEN, Tr.s(R.string.aa_listen)}, {Apps.TOOLS, Tr.s(R.string.aa_tools)}};
            for (int g = 0; g < groups.length; g++) {
                if (!groups[g][0].equals(a.category)) { labels.add(Tr.s(R.string.aa_move_to, groups[g][1])); actions.add(g + 1); }
            }
            labels.add(Tr.s(R.string.aa_choose_icon)); actions.add(9);
            labels.add(Tr.s(R.string.aa_hide)); actions.add(5);
            if (Apps.removable(this, a.pkg)) { labels.add(Tr.s(R.string.aa_uninstall)); actions.add(8); }
            labels.add(Tr.s(R.string.hm_app_force_stop)); actions.add(10);
            labels.add(Tr.s(R.string.hm_app_info)); actions.add(6);
            glassMenu.show(a.label, labels.toArray(new String[0]), pick -> {
                final int which = actions.get(pick);
                SharedPreferences.Editor e = prefs.edit();
                String refocus = a.pkg;
                switch (which) {
                    case 0: {
                        List<String> order = new ArrayList<>();
                        for (Apps.App d : dockApps) if (!d.pkg.equals(a.pkg)) order.add(d.pkg);
                        if (!pinnedNow) {
                            if (order.size() >= Apps.DOCK_MAX) {
                                Say.show(this, Tr.s(R.string.aa_dock_full), Toast.LENGTH_SHORT);
                                return;
                            }
                            order.add(a.pkg); // at the end, as on Home; move it from there if you like
                        }
                        Apps.saveDock(this, order);
                        break;
                    }
                    case 1: e.putString("cat_" + a.pkg, Apps.WATCH); break;
                    case 2: e.putString("cat_" + a.pkg, Apps.PLAY); break;
                    case 3: e.putString("cat_" + a.pkg, Apps.LISTEN); break;
                    case 4: e.putString("cat_" + a.pkg, Apps.TOOLS); break;
                    case 5: {
                        e.putBoolean("hide_" + a.pkg, true);
                        refocus = null;
                        if (isInDock(a.pkg)) { // hidden apps leave the dock; nothing takes their place
                            List<String> order = new ArrayList<>();
                            for (Apps.App d : dockApps) if (!d.pkg.equals(a.pkg)) order.add(d.pkg);
                            Apps.saveDock(this, order);
                        }
                        break;
                    }
                    case 7: startTileMove(wrap); return;
                    case 8: Apps.uninstall(this, a.pkg); return;
                    case 9: Ui.pickAppIcon(this, glassMenu, a, () -> load(a.pkg)); return;
                    case 10: Ui.forceStopApp(this, a); return;
                    case 6: Apps.start(this, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg))); return;
                }
                if (which >= 1 && which <= 4) { // in its new group it has no place of its own yet
                    List<String> order = Apps.order(prefs);
                    if (order.remove(a.pkg)) e.putString(U.P_APPS_ORDER, TextUtils.join(",", order));
                }
                e.apply();
                load(refocus);
            });
            return true;
        });
        wrap.setContentDescription(a.label);
        wrap.setTag(a.pkg); // keeps the focus on this app when the list is read again
        return wrap;
    }

    private boolean isInDock(String pkg) {
        for (Apps.App d : dockApps) if (d.pkg.equals(pkg)) return true;
        return false;
    }
}
