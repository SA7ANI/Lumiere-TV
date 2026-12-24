package com.lumiere.tv;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * "What's new": a glass card with the highlights of this release. Home shows it once after Lumiere was updated on
 * the TV (a first install doesn't need it), and Settings › Backup &amp; updates opens it again. The notes, and when
 * they're due, are plain Java (the host checks run them); {@link Card} is the view.
 */
final class WhatsNew {
    private WhatsNew() {}

    /** One highlight: a line icon ({@link Icon}), its colour, a short title and a line or two (strings.xml ids). */
    static final class Item {
        final int icon, color, title, text;

        Item(int icon, int color, int title, int text) {
            this.icon = icon;
            this.color = color;
            this.title = title;
            this.text = text;
        }
    }

    /** The release these notes are for: Home shows them once per TV for this name. */
    static final String RELEASE = "1.4.14";

    /**
     * At most {@link #MAX_ITEMS}, so the card fits a TV screen as it is (it scrolls on a smaller one). The badges
     * take the profile colours ({@link Profiles#PALETTE}).
     */
    static final Item[] ITEMS = {
            new Item(Icon.PLAY, Profiles.PALETTE[0], R.string.wn_ott_title, R.string.wn_ott),
            new Item(Icon.SLIDERS, Profiles.PALETTE[1], R.string.cc_title, R.string.wn_cc),
            new Item(Icon.USER, Profiles.PALETTE[2], R.string.wn_topbar_title, R.string.wn_topbar),
            new Item(Icon.APPS, Profiles.PALETTE[3], R.string.wn_recents_title, R.string.wn_recents),
    };

    static final int MAX_ITEMS = 6, MAX_TITLE = 30, MAX_TEXT = 120;

    /**
     * The highlights this TV gets. A Fire TV can't turn itself off from Lumiere (its Accessibility page doesn't list
     * Lumiere's service), so it isn't promised that. Pure.
     */
    static Item[] items(boolean fireTv) {
        if (!fireTv) return ITEMS;
        java.util.List<Item> out = new java.util.ArrayList<>();
        for (Item it : ITEMS) if (it.icon != Icon.MOON) out.add(it); // the moon: turning the TV off
        return out.toArray(new Item[0]);
    }

    // ------------------------------------------------------------------ when Home shows it

    /** What Home does with the notes: show them, only remember them as seen, or nothing. */
    static final int NOTHING = 0, SHOW = 1, MARK_SEEN = 2;

    /**
     * {@code seen}: the notes this TV had last (null: none yet). {@code updated}: Lumiere was updated on this TV, not
     * installed fresh. A first install's news isn't news: it's remembered as seen, so a later small update that
     * keeps the same notes doesn't bring them up either.
     */
    static int decide(String seen, String release, boolean updated) {
        if (release == null || release.isEmpty() || release.equals(seen)) return NOTHING;
        return updated ? SHOW : MARK_SEEN;
    }

    // Its own small file, not "home": it isn't in a backup, so a restore doesn't bring the card back (or skip it).
    private static final String PREFS = "whats_new", K_SEEN = "last_seen_ver";

    /** Whether Home shows the notes now (a first install remembers them as seen instead). */
    static boolean due(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int d = decide(p.getString(K_SEEN, null), RELEASE, updated(c));
        if (d == MARK_SEEN) markSeen(c);
        return d == SHOW;
    }

    /** Shown: not again for this release. */
    static void markSeen(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(K_SEEN, RELEASE).apply();
    }

    /** Lumiere was updated on this TV (in the app, with Downloader, with adb...), not only installed. */
    private static boolean updated(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.lastUpdateTime > pi.firstInstallTime;
        } catch (Throwable t) {
            return false;
        }
    }

    // ------------------------------------------------------------------ the card

    /**
     * The card over a dimmed screen, with a Continue button that has the focus: OK or Back closes it, Up and Down
     * scroll the highlights when a screen is too small for all of them. Like the other overlays, the screen behind
     * can't take the focus while it's open.
     */
    static final class Card {
        private final Activity act;
        private final FrameLayout host;
        private final boolean inSettings;
        private final Runnable onClosed;
        private FrameLayout scrim;
        private ScrollView scroll;
        private boolean open;
        private final List<ViewGroup> blocked = new ArrayList<>();
        private final List<Integer> savedFocus = new ArrayList<>();

        /** {@code inSettings}: opened from Settings (no "find this again" line); {@code onClosed} runs once it's gone. */
        Card(Activity act, FrameLayout host, boolean inSettings, Runnable onClosed) {
            this.act = act;
            this.host = host;
            this.inSettings = inSettings;
            this.onClosed = onClosed;
        }

        boolean isOpen() {
            return open;
        }

        boolean handleBack() {
            if (!open) return false;
            dismiss();
            return true;
        }

        void show() {
            if (open) return;
            final int accent = V.accent();
            scrim = new FrameLayout(act) {
                @Override public boolean dispatchKeyEvent(KeyEvent e) {
                    int k = e.getKeyCode();
                    boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
                    if (k == KeyEvent.KEYCODE_BACK) {
                        if (down) dismiss();
                        return true;
                    }
                    if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
                        // the focus stays on Continue; the highlights scroll if there are more than fit
                        if (down && scroll != null) scroll.smoothScrollBy(0, (k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1) * V.dp(96));
                        return true;
                    }
                    if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
                    return super.dispatchKeyEvent(e);
                }
            };
            scrim.setBackgroundColor(0xC8060910);
            scrim.setClickable(true);
            scrim.setFocusable(false);
            scrim.setAlpha(0f);

            // Sized to fit a 16:9 TV (540 dp high) whole: the highlights scroll only on a smaller screen
            final LinearLayout card = U.col(act);
            card.setPadding(V.dp(32), V.dp(22), V.dp(32), V.dp(inSettings ? 22 : 14));
            card.setBackground(Finish.panel(card, U.f(22f), new Glass.Panel(card, 22f, U.alpha(U.mix(0xFF0B0F18, accent, 0.08f), 0.82f), 235)));
            card.setElevation(U.f(16));
            card.setClipChildren(false);
            card.setClipToPadding(false);

            // The header, as in an app's own "What's new": the brand, a big title, the release in a pill
            LinearLayout brand = U.row(act);
            brand.setGravity(Gravity.CENTER_VERTICAL);
            Icon star = new Icon(act, Icon.LUMIERE_STAR);
            star.setColor(accent);
            star.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            brand.addView(star, lp(15, 15, 0, 0, 7, 0));
            TextView word = V.caps(act, "Lumiere", 10.5f, 0xD9F4F5F7);
            word.setLetterSpacing(0.26f);
            brand.addView(word);
            card.addView(brand, lp(U.WRAP, U.WRAP, 0, 0, 0, 9));

            TextView title = V.text(act, Tr.s(R.string.set_backup_whats_new), 28, 800, V.TEXT);
            title.setLetterSpacing(-0.02f);
            card.addView(title, lp(U.WRAP, U.WRAP, 0, 0, 0, 9));

            TextView pill = V.text(act, "Lumiere " + RELEASE, 11, 700, U.mix(accent, 0xFFFFFFFF, 0.38f));
            pill.setPadding(V.dp(11), V.dp(5), V.dp(11), V.dp(5));
            pill.setBackground(V.shape(U.alpha(accent, 0.20f), 11, U.alpha(accent, 0.34f)));
            card.addView(pill, lp(U.WRAP, U.WRAP, 0, 0, 0, 16));

            // The highlights, two by two: a tinted round badge with its icon, a bold title, a line or two
            scroll = new ScrollView(act) {
                // Clips its own content: Home's unclip passes (and a parent that doesn't clip its children) would
                // otherwise let scrolled highlights show over the header
                @Override protected void dispatchDraw(Canvas c) {
                    int save = c.save();
                    c.clipRect(getScrollX(), getScrollY(), getScrollX() + getWidth(), getScrollY() + getHeight());
                    super.dispatchDraw(c);
                    c.restoreToCount(save);
                }
            };
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            scroll.setFocusable(false);
            scroll.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            LinearLayout grid = U.col(act);
            final Item[] shown = items(SettingsActivity.isFireTv(android.os.Build.MANUFACTURER,
                    act.getPackageManager().hasSystemFeature("amazon.hardware.fire_tv")));
            for (int i = 0; i < shown.length; i += 2) {
                LinearLayout row = U.row(act);
                row.setBaselineAligned(false);
                row.setGravity(Gravity.TOP); // two titles side by side start on one line, however long their texts are
                row.addView(item(shown[i]), new LinearLayout.LayoutParams(0, U.WRAP, 1f));
                if (i + 1 < shown.length) { // a highlight on its own takes the whole row (1.8.2 has one)
                    LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
                    rp.leftMargin = V.dp(30);
                    row.addView(item(shown[i + 1]), rp);
                }
                grid.addView(row, lp(U.MATCH, U.WRAP, 0, i == 0 ? 0 : 14, 0, 0));
            }
            scroll.addView(grid, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
            // weight: on a screen too small for the whole card the highlights give way (and scroll), not Continue
            card.addView(scroll, new LinearLayout.LayoutParams(U.MATCH, U.WRAP, 1f));

            // One wide glass pill, as the buttons in Details: frosted, with the focus ring while it has the focus
            final TextView cont = V.text(act, Tr.s(R.string.wn_continue), 14, 700, V.TEXT);
            cont.setGravity(Gravity.CENTER);
            cont.setFocusable(true);
            cont.setFocusableInTouchMode(true);
            cont.setClickable(true);
            final GradientDrawable off = V.shape(0x1FFFFFFF, 21, 0);
            off.setStroke(Math.max(1, V.dp(0.9f)), 0x44FFFFFF);
            final GradientDrawable on = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x30FFFFFF, 0x6E0C1018});
            on.setCornerRadius(V.dpf(21));
            on.setStroke(Math.max(1, V.dp(1.5f)), V.FOCUS);
            cont.setBackground(off);
            cont.setOnFocusChangeListener((v, has) -> {
                cont.setBackground(has ? on : off);
                cont.setTextColor(has ? V.TEXT : U.alpha(V.TEXT, 0.80f));
                cont.animate().scaleX(has ? 1.02f : 1f).scaleY(has ? 1.02f : 1f).setDuration(V.FOCUS_MS).start();
            });
            cont.setOnClickListener(v -> dismiss());
            card.addView(cont, lp(U.MATCH, 42, 0, 18, 0, 0));

            if (!inSettings) {
                TextView again = V.text(act, Tr.s(R.string.wn_find_again, Tr.s(R.string.search_rail_page) + " \u203a " + Tr.s(R.string.page_backup)), 10, 500, U.alpha(V.TEXT, 0.42f));
                again.setGravity(Gravity.CENTER);
                card.addView(again, lp(U.MATCH, U.WRAP, 0, 9, 0, 0));
            }

            FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(Math.min(V.dp(720), host.getWidth() > 0 ? host.getWidth() - V.dp(80) : V.dp(720)), U.WRAP, Gravity.CENTER);
            cp.topMargin = cp.bottomMargin = V.dp(20);
            scrim.addView(card, cp);

            blockSiblings();
            // Above anything raised on the screen (elevation draws over later children), as the other overlays do.
            float topZ = 0f;
            for (int i = 0; i < host.getChildCount(); i++) topZ = Math.max(topZ, host.getChildAt(i).getZ());
            scrim.setOutlineProvider(null);
            scrim.setTranslationZ(topZ + 2f);
            host.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            scrim.bringToFront();
            open = true;
            card.setScaleX(0.965f);
            card.setScaleY(0.965f);
            scrim.animate().alpha(1f).setDuration(200).start();
            card.animate().scaleX(1f).scaleY(1f).setDuration(280).setInterpolator(new DecelerateInterpolator(1.6f)).start();
            cont.post(cont::requestFocus);
        }

        private View item(Item it) {
            LinearLayout row = U.row(act);
            row.setGravity(Gravity.TOP);
            FrameLayout badge = new FrameLayout(act);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(U.alpha(it.color, 0.17f));
            bg.setStroke(Math.max(1, V.dp(1)), U.alpha(it.color, 0.30f));
            badge.setBackground(bg);
            Icon ic = new Icon(act, it.icon);
            ic.setColor(it.color);
            ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            badge.addView(ic, U.flp(V.dp(20), V.dp(20), Gravity.CENTER));
            row.addView(badge, lp(42, 42, 0, 0, 15, 0));

            LinearLayout words = U.col(act);
            TextView t = V.text(act, Tr.t(it.title), 13.5f, 700, V.TEXT);
            words.addView(t, lp(U.WRAP, U.WRAP, 0, 2, 0, 5));
            TextView d = V.text(act, Tr.t(it.text), 11, 400, U.alpha(V.TEXT, 0.64f));
            d.setLineSpacing(V.dpf(2.5f), 1f);
            words.addView(d, lp(U.MATCH, U.WRAP, 0, 0, 0, 0));
            row.addView(words, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
            return row;
        }

        void dismiss() {
            if (!open) return;
            open = false;
            restoreSiblings(); // first, so the focus can go back to the screen behind
            // onClosed hands the focus back while the card is still here: removing the focused Continue first would
            // give it to the first view on screen (in Settings the top category, which switches the page and drops
            // the row the focus should go back to)
            if (onClosed != null) onClosed.run();
            // Home takes its focus back in a post: the card goes right after that, or Search would flash first
            final FrameLayout gone = scrim;
            scrim = null;
            scroll = null;
            host.post(() -> {
                if (gone != null) host.removeView(gone);
            });
        }

        /** Takes the card away without onClosed: the screen behind is being rebuilt, so there's nothing to focus. */
        void discard() {
            if (open) close();
        }

        private void close() {
            open = false;
            restoreSiblings(); // first, so the focus can go back to the screen behind
            removeCard();
        }

        private void removeCard() {
            if (scrim != null) {
                ViewGroup parent = (ViewGroup) scrim.getParent();
                if (parent != null) parent.removeView(scrim);
            }
            scrim = null;
            scroll = null;
        }

        private void blockSiblings() {
            restoreSiblings();
            for (int i = 0; i < host.getChildCount(); i++) {
                View ch = host.getChildAt(i);
                if (ch instanceof ViewGroup) {
                    ViewGroup vg = (ViewGroup) ch;
                    blocked.add(vg);
                    savedFocus.add(vg.getDescendantFocusability());
                    vg.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
                }
            }
        }

        private void restoreSiblings() {
            for (int i = 0; i < blocked.size(); i++) blocked.get(i).setDescendantFocusability(savedFocus.get(i));
            blocked.clear();
            savedFocus.clear();
        }

        private static LinearLayout.LayoutParams lp(int w, float l, float t, float r, float b) {
            return lp(w, U.WRAP, l, t, r, b);
        }

        private static LinearLayout.LayoutParams lp(int w, int h, float l, float t, float r, float b) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w < 0 ? w : V.dp(w), h < 0 ? h : V.dp(h));
            p.setMargins(V.dp(l), V.dp(t), V.dp(r), V.dp(b));
            return p;
        }
    }

    /** Full-screen Liquid Glass Changelog viewer reading Lumiere TV entries from assets/changelog.md. */
    static final class ChangelogCard {
        private final Activity act;
        private final ViewGroup host;
        private final Runnable onClosed;
        private final List<ViewGroup> blocked = new ArrayList<>();
        private final List<Integer> savedFocus = new ArrayList<>();
        private FrameLayout scrim;

        ChangelogCard(Activity act, ViewGroup host, Runnable onClosed) {
            this.act = act;
            this.host = host;
            this.onClosed = onClosed;
        }

        boolean isOpen() { return scrim != null; }

        boolean handleBack() {
            if (!isOpen()) return false;
            dismiss();
            return true;
        }

        void dismiss() {
            restoreSiblings();
            if (scrim != null) {
                final FrameLayout s = scrim;
                scrim = null;
                s.animate().alpha(0f).setDuration(150).withEndAction(() -> {
                    ViewGroup p = (ViewGroup) s.getParent();
                    if (p != null) p.removeView(s);
                }).start();
            }
            if (onClosed != null) onClosed.run();
        }

        void show() {
            if (scrim != null) return;
            final int accent = V.accent();
            scrim = new FrameLayout(act) {
                @Override public boolean dispatchKeyEvent(KeyEvent e) {
                    if (e.getAction() == KeyEvent.ACTION_UP && e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                        dismiss();
                        return true;
                    }
                    return super.dispatchKeyEvent(e);
                }
            };
            scrim.setBackgroundColor(0xC8060910);
            scrim.setClickable(true);
            scrim.setFocusable(false);
            scrim.setAlpha(0f);

            final LinearLayout card = U.col(act);
            card.setPadding(V.dp(28), V.dp(22), V.dp(28), V.dp(20));
            card.setBackground(Finish.panel(card, U.f(22f),
                    new Glass.Panel(card, 22f, U.alpha(U.mix(0xFF0B0F18, accent, 0.08f), 0.85f), 235)));
            card.setElevation(U.f(16));
            card.setClipChildren(false);
            card.setClipToPadding(false);

            // Header matching What's new aesthetic
            LinearLayout top = U.row(act);
            top.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout left = U.col(act);

            LinearLayout brand = U.row(act);
            brand.setGravity(Gravity.CENTER_VERTICAL);
            Icon star = new Icon(act, Icon.LUMIERE_STAR);
            star.setColor(accent);
            star.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            brand.addView(star, lp(14, 14, 0, 0, 6, 0));
            TextView word = V.caps(act, "Lumiere", 10f, 0xD9F4F5F7);
            word.setLetterSpacing(0.24f);
            brand.addView(word);
            left.addView(brand, lp(U.WRAP, U.WRAP, 0, 0, 0, 4));

            LinearLayout titleRow = U.row(act);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = V.text(act, Tr.s(R.string.set_backup_changelog), 24, 800, V.TEXT);
            title.setLetterSpacing(-0.02f);
            titleRow.addView(title);
            TextView pill = V.text(act, "v" + RELEASE, 10.5f, 700, U.mix(accent, 0xFFFFFFFF, 0.38f));
            pill.setPadding(V.dp(10), V.dp(4), V.dp(10), V.dp(4));
            pill.setBackground(V.shape(U.alpha(accent, 0.20f), 10, U.alpha(accent, 0.34f)));
            titleRow.addView(pill, lp(U.WRAP, U.WRAP, 10, 0, 0, 0));
            left.addView(titleRow);
            top.addView(left, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

            final TextView close = V.text(act, Tr.s(R.string.ds_back), 11.5f, 600, V.TEXT);
            close.setPadding(V.dp(16), V.dp(8), V.dp(16), V.dp(8));
            final GradientDrawable cIdle = V.shape(0x1CFFFFFF, 16, 0x33FFFFFF);
            final GradientDrawable cFocus = V.shape(0x38FFFFFF, 16, 0);
            cFocus.setStroke(Math.max(1, V.dp(1.6f)), V.FOCUS);
            close.setBackground(cIdle);
            close.setFocusable(true);
            close.setFocusableInTouchMode(true);
            close.setOnFocusChangeListener((v, has) -> v.setBackground(has ? cFocus : cIdle));
            close.setOnClickListener(v -> dismiss());
            top.addView(close);

            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            tp.bottomMargin = V.dp(14);
            card.addView(top, tp);

            final ScrollView sv = new ScrollView(act) {
                @Override protected void dispatchDraw(Canvas c) {
                    int save = c.save();
                    c.clipRect(getScrollX(), getScrollY(), getScrollX() + getWidth(), getScrollY() + getHeight());
                    super.dispatchDraw(c);
                    c.restoreToCount(save);
                }

                @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect r) {
                    if (getChildCount() == 0) return 0;
                    int max = Math.max(0, getChildAt(0).getHeight() - getHeight());
                    int topPad = V.dp(12), botPad = V.dp(16);
                    int cur = getScrollY(), target = cur;
                    if (r.bottom + botPad > cur + getHeight()) target = r.bottom + botPad - getHeight();
                    if (r.top - topPad < cur) target = r.top - topPad;
                    target = Math.max(0, Math.min(max, target));
                    return target - cur;
                }
            };
            sv.setSmoothScrollingEnabled(true);
            sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            sv.setVerticalScrollBarEnabled(false);
            sv.setClipChildren(false);
            sv.setClipToPadding(false);

            LinearLayout box = U.col(act);
            box.setPadding(V.dp(4), V.dp(8), V.dp(4), V.dp(12));
            box.setClipChildren(false);
            box.setClipToPadding(false);
            sv.addView(box, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
            card.addView(sv, new LinearLayout.LayoutParams(U.MATCH, 0, 1f));

            View firstItem = renderMarkdown(box, readAsset(), accent);
            blockSiblings();
            scrim.addView(card, new FrameLayout.LayoutParams(
                    Math.min(V.dp(620), U.W - V.dp(80)),
                    Math.min(V.dp(460), U.H - V.dp(64)),
                    Gravity.CENTER));
            host.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            scrim.animate().alpha(1f).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();

            View target = firstItem != null ? firstItem : close;
            target.post(target::requestFocus);
        }

        private String readAsset() {
            try (java.io.InputStream in = act.getAssets().open("changelog.md");
                 java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(in, "UTF-8"))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
                return sb.toString();
            } catch (Throwable e) {
                return "";
            }
        }

        private View renderMarkdown(LinearLayout box, String md, int accent) {
            String currentHeading = null;
            LinearLayout currentCard = null;
            View firstCard = null;
            int bulletsInCard = 0;
            for (String raw : md.split("\n")) {
                String line = raw.trim();
                if (line.startsWith("## ")) {
                    String h = line.substring(3).trim();
                    if (h.startsWith("v1.8.") || h.startsWith("v1.7.") || h.startsWith("v1.6.") || h.startsWith("v1.5.")
                            || h.startsWith("v1.2.") || h.startsWith("v1.1.") || h.startsWith("v1.0.")) {
                        break;
                    }
                    currentHeading = h;
                    currentCard = makeReleaseCard(box, h, accent);
                    bulletsInCard = 0;
                    if (firstCard == null) firstCard = currentCard;
                } else if (currentHeading != null && line.startsWith("- ")) {
                    if (bulletsInCard >= 4) {
                        currentCard = makeReleaseCard(box, currentHeading + " (cont.)", accent);
                        bulletsInCard = 0;
                    }
                    String clean = line.substring(2).replace("**", "").replace("`", "").replace("*", "");
                    TextView tv = V.text(act, "\u2022  " + clean, 11.2f, 400, U.alpha(V.TEXT, 0.90f));
                    tv.setLineSpacing(V.dpf(2.5f), 1f);
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
                    p.bottomMargin = V.dp(4);
                    currentCard.addView(tv, p);
                    bulletsInCard++;
                }
            }
            return firstCard;
        }

        private LinearLayout makeReleaseCard(LinearLayout box, String heading, int accent) {
            LinearLayout c = U.col(act);
            c.setPadding(V.dp(16), V.dp(12), V.dp(16), V.dp(12));
            final GradientDrawable idle = V.shape(0x10FFFFFF, 14, 0x1EFFFFFF);
            final GradientDrawable foc = V.shape(0x20FFFFFF, 14, 0);
            foc.setStroke(Math.max(1, V.dp(1.6f)), V.FOCUS);
            c.setBackground(idle);
            c.setFocusable(true);
            c.setFocusableInTouchMode(true);
            c.setOnFocusChangeListener((v, has) -> v.setBackground(has ? foc : idle));

            TextView hv = V.text(act, heading, 13.5f, 700, U.mix(accent, 0xFFFFFFFF, 0.35f));
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            hp.bottomMargin = V.dp(6);
            c.addView(hv, hp);

            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            cp.bottomMargin = V.dp(10);
            box.addView(c, cp);
            return c;
        }

        private void blockSiblings() {
            restoreSiblings();
            for (int i = 0; i < host.getChildCount(); i++) {
                View ch = host.getChildAt(i);
                if (ch instanceof ViewGroup && ch != scrim) {
                    ViewGroup vg = (ViewGroup) ch;
                    blocked.add(vg);
                    savedFocus.add(vg.getDescendantFocusability());
                    vg.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
                }
            }
        }

        private void restoreSiblings() {
            for (int i = 0; i < blocked.size(); i++) blocked.get(i).setDescendantFocusability(savedFocus.get(i));
            blocked.clear();
            savedFocus.clear();
        }

        private static LinearLayout.LayoutParams lp(int w, int h, float l, float t, float r, float b) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w < 0 ? w : V.dp(w), h < 0 ? h : V.dp(h));
            p.setMargins(V.dp(l), V.dp(t), V.dp(r), V.dp(b));
            return p;
        }
    }
}
