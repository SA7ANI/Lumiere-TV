package com.lumiere.tv;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Canvas;
import android.graphics.Movie;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;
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
    static final String RELEASE = "1.5.1";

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
     * Premium interactive Liquid Glass walkthrough: split left info/controls + right animated preview stage (plays
     * optional {@code assets/whatsnew_<step>.gif} or crisp built-in animated TV micro-demos).
     */
    static final class Card {
        private final Activity act;
        private final FrameLayout host;
        private final boolean inSettings;
        private final Runnable onClosed;
        private final boolean still;
        private FrameLayout scrim;
        private LinearLayout card;
        private Item[] shown;
        private int step;
        private TextView stepCount, featTitle, featDesc, prevBtn, nextBtn;
        private FrameLayout iconBadge;
        private LinearLayout dotsRow;
        private StagePreview stage;
        private boolean open;
        private final List<ViewGroup> blocked = new ArrayList<>();
        private final List<Integer> savedFocus = new ArrayList<>();

        Card(Activity act, FrameLayout host, boolean inSettings, Runnable onClosed) {
            this.act = act;
            this.host = host;
            this.inSettings = inSettings;
            this.onClosed = onClosed;
            this.still = V.reducedMotion(act);
        }

        boolean isOpen() { return open; }

        boolean handleBack() {
            if (!open) return false;
            dismiss();
            return true;
        }

        void show() {
            if (open) return;
            shown = items(SettingsActivity.isFireTv(android.os.Build.MANUFACTURER,
                    act.getPackageManager().hasSystemFeature("amazon.hardware.fire_tv")));
            if (shown.length == 0) return;
            step = 0;
            final int accent = V.accent();
            scrim = new FrameLayout(act) {
                @Override public boolean dispatchKeyEvent(KeyEvent e) {
                    int k = e.getKeyCode();
                    boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
                    if (k == KeyEvent.KEYCODE_BACK) {
                        if (down) dismiss();
                        return true;
                    }
                    if (down && k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        if (nextBtn != null && nextBtn.hasFocus() && step < shown.length - 1) {
                            setStep(step + 1);
                            return true;
                        }
                    }
                    if (down && k == KeyEvent.KEYCODE_DPAD_LEFT) {
                        if (prevBtn != null && prevBtn.hasFocus() && step > 0) {
                            setStep(step - 1);
                            return true;
                        }
                    }
                    return super.dispatchKeyEvent(e);
                }
            };
            scrim.setBackgroundColor(0xD205080F);
            scrim.setClickable(true);
            scrim.setFocusable(false);
            scrim.setAlpha(0f);

            card = U.col(act);
            card.setPadding(V.dp(28), V.dp(22), V.dp(28), V.dp(inSettings ? 20 : 14));
            card.setBackground(Finish.panel(card, U.f(24f),
                    new Glass.Panel(card, 24f, U.alpha(U.mix(0xFF0A0E17, accent, 0.08f), 0.86f), 238)));
            card.setElevation(U.f(18));
            card.setClipChildren(false);
            card.setClipToPadding(false);

            // Split body: Left info & controls, Right animated TV preview stage
            LinearLayout body = U.row(act);
            body.setGravity(Gravity.CENTER_VERTICAL);
            body.setClipChildren(false);
            body.setClipToPadding(false);

            LinearLayout left = U.col(act);
            left.setClipChildren(false);
            left.setClipToPadding(false);

            LinearLayout topRow = U.row(act);
            topRow.setGravity(Gravity.CENTER_VERTICAL);
            Icon star = new Icon(act, Icon.LUMIERE_STAR);
            star.setColor(accent);
            star.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            topRow.addView(star, lp(14, 14, 0, 0, 6, 0));
            TextView word = V.caps(act, "Lumiere", 10f, 0xD9F4F5F7);
            word.setLetterSpacing(0.24f);
            topRow.addView(word, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
            TextView pill = V.text(act, "v" + RELEASE, 10.5f, 700, U.mix(accent, 0xFFFFFFFF, 0.38f));
            pill.setPadding(V.dp(10), V.dp(4), V.dp(10), V.dp(4));
            pill.setBackground(V.shape(U.alpha(accent, 0.20f), 11, U.alpha(accent, 0.36f)));
            topRow.addView(pill);
            left.addView(topRow, lp(U.MATCH, U.WRAP, 0, 0, 0, 6));

            LinearLayout headRow = U.row(act);
            headRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView headline = V.text(act, Tr.s(R.string.set_backup_whats_new), 22, 800, V.TEXT);
            headline.setLetterSpacing(-0.02f);
            headRow.addView(headline, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
            stepCount = V.text(act, "", 11, 700, U.alpha(V.TEXT, 0.55f));
            headRow.addView(stepCount);
            left.addView(headRow, lp(U.MATCH, U.WRAP, 0, 0, 0, 16));

            // Feature highlight block
            LinearLayout featHead = U.row(act);
            featHead.setGravity(Gravity.CENTER_VERTICAL);
            iconBadge = new FrameLayout(act);
            featHead.addView(iconBadge, lp(38, 38, 0, 0, 12, 0));

            featTitle = V.text(act, "", 16, 700, V.TEXT);
            featTitle.setMaxLines(2);
            featHead.addView(featTitle, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
            left.addView(featHead, lp(U.MATCH, U.WRAP, 0, 0, 0, 10));

            featDesc = V.text(act, "", 12, 400, U.alpha(V.TEXT, 0.72f));
            featDesc.setLineSpacing(V.dpf(3f), 1f);
            left.addView(featDesc, lp(U.MATCH, 76, 0, 0, 0, 12));

            // Step indicator dots
            dotsRow = U.row(act);
            dotsRow.setGravity(Gravity.CENTER_VERTICAL);
            left.addView(dotsRow, lp(U.MATCH, U.WRAP, 0, 0, 0, 14));

            // Action buttons
            LinearLayout btns = U.row(act);
            btns.setClipChildren(false);
            btns.setClipToPadding(false);
            prevBtn = pillBtn(Tr.s(R.string.ds_back), false, () -> {
                if (step > 0) setStep(step - 1);
            });
            nextBtn = pillBtn("", true, () -> {
                if (step < shown.length - 1) setStep(step + 1);
                else dismiss();
            });
            btns.addView(prevBtn, new LinearLayout.LayoutParams(0, V.dp(40), 1f));
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, V.dp(40), 1.35f);
            np.leftMargin = V.dp(10);
            btns.addView(nextBtn, np);
            left.addView(btns, lp(U.MATCH, U.WRAP, 0, 0, 0, 0));

            LinearLayout.LayoutParams leftP = new LinearLayout.LayoutParams(V.dp(295), U.WRAP);
            leftP.rightMargin = V.dp(24);
            body.addView(left, leftP);

            // Right: Animated GIF / live motion preview stage
            FrameLayout stageWrap = new FrameLayout(act);
            GradientDrawable stageBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {0xFF101624, 0xFF070A12});
            stageBg.setCornerRadius(V.dpf(18));
            stageBg.setStroke(Math.max(1, V.dp(1)), 0x33FFFFFF);
            stageWrap.setBackground(stageBg);
            stageWrap.setClipToOutline(true);
            stageWrap.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), V.dpf(18));
                }
            });
            stage = new StagePreview(act, still);
            stageWrap.addView(stage, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            body.addView(stageWrap, new LinearLayout.LayoutParams(0, V.dp(250), 1f));

            card.addView(body, lp(U.MATCH, U.WRAP, 0, 0, 0, 0));

            if (!inSettings) {
                TextView again = V.text(act, Tr.s(R.string.wn_find_again, Tr.s(R.string.search_rail_page) + " \u203a " + Tr.s(R.string.page_backup)), 10, 500, U.alpha(V.TEXT, 0.42f));
                again.setGravity(Gravity.CENTER);
                card.addView(again, lp(U.MATCH, U.WRAP, 0, 12, 0, 0));
            }

            int maxW = host.getWidth() > 0 ? host.getWidth() - V.dp(72) : V.dp(780);
            FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(Math.min(V.dp(780), maxW), U.WRAP, Gravity.CENTER);
            cp.topMargin = cp.bottomMargin = V.dp(20);
            scrim.addView(card, cp);

            blockSiblings();
            float topZ = 0f;
            for (int i = 0; i < host.getChildCount(); i++) topZ = Math.max(topZ, host.getChildAt(i).getZ());
            scrim.setOutlineProvider(null);
            scrim.setTranslationZ(topZ + 2f);
            host.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            scrim.bringToFront();
            open = true;
            bindStep(false);

            if (still) {
                scrim.setAlpha(1f);
                card.setScaleX(1f);
                card.setScaleY(1f);
            } else {
                card.setScaleX(0.955f);
                card.setScaleY(0.955f);
                card.setTranslationY(V.dpf(10));
                scrim.animate().alpha(1f).setDuration(190).setInterpolator(V.EASE_OUT).start();
                card.animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(240).setInterpolator(V.EASE_OUT).start();
            }
            nextBtn.post(nextBtn::requestFocus);
        }

        private TextView pillBtn(String label, final boolean primary, final Runnable click) {
            final TextView b = V.text(act, label, 12.5f, 700, V.TEXT);
            b.setGravity(Gravity.CENTER);
            b.setFocusable(true);
            b.setFocusableInTouchMode(true);
            b.setClickable(true);
            final GradientDrawable off = V.shape(primary ? 0x26FFFFFF : 0x12FFFFFF, 20, 0);
            off.setStroke(Math.max(1, V.dp(0.9f)), primary ? 0x48FFFFFF : 0x28FFFFFF);
            final GradientDrawable on = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[] {0x38FFFFFF, 0x700C1018});
            on.setCornerRadius(V.dpf(20));
            on.setStroke(Math.max(1, V.dp(1.5f)), V.FOCUS);
            b.setBackground(off);
            b.setOnFocusChangeListener((v, has) -> {
                b.setBackground(has ? on : off);
                b.setTextColor(has ? V.TEXT : U.alpha(V.TEXT, primary ? 0.88f : 0.72f));
                b.animate().scaleX(has ? 1.03f : 1f).scaleY(has ? 1.03f : 1f)
                        .setDuration(V.FOCUS_MS).setInterpolator(V.EASE_OUT).start();
            });
            b.setOnClickListener(v -> click.run());
            return b;
        }

        private void setStep(int nextStep) {
            if (nextStep < 0 || nextStep >= shown.length || nextStep == step) return;
            step = nextStep;
            bindStep(true);
        }

        private void bindStep(boolean animate) {
            Item it = shown[step];
            stepCount.setText((step + 1) + " / " + shown.length);

            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(U.alpha(it.color, 0.20f));
            bg.setStroke(Math.max(1, V.dp(1.2f)), U.alpha(it.color, 0.42f));
            iconBadge.setBackground(bg);
            iconBadge.removeAllViews();
            Icon ic = new Icon(act, it.icon);
            ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            ic.setColor(it.color);
            iconBadge.addView(ic, U.flp(V.dp(19), V.dp(19), Gravity.CENTER));

            if (animate && !still) {
                featTitle.setAlpha(0f);
                featDesc.setAlpha(0f);
                featTitle.setText(Tr.t(it.title));
                featDesc.setText(Tr.t(it.text));
                featTitle.animate().alpha(1f).setDuration(180).setInterpolator(V.EASE_OUT).start();
                featDesc.animate().alpha(1f).setDuration(210).setInterpolator(V.EASE_OUT).start();
            } else {
                featTitle.setText(Tr.t(it.title));
                featDesc.setText(Tr.t(it.text));
            }

            dotsRow.removeAllViews();
            for (int i = 0; i < shown.length; i++) {
                View d = new View(act);
                boolean active = i == step;
                d.setBackground(V.shape(active ? it.color : 0x38FFFFFF, 99, 0));
                LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(V.dp(active ? 22 : 7), V.dp(6));
                if (i > 0) dp.leftMargin = V.dp(6);
                dotsRow.addView(d, dp);
            }

            prevBtn.setVisibility(step > 0 ? View.VISIBLE : View.GONE);
            boolean last = step >= shown.length - 1;
            nextBtn.setText(last ? Tr.s(R.string.wn_continue) : "Next  \u203a");
            if (last && prevBtn.hasFocus()) nextBtn.requestFocus();

            stage.showStep(step, it.color);
        }

        void dismiss() {
            if (!open) return;
            open = false;
            if (stage != null) stage.stop();
            restoreSiblings();
            if (onClosed != null) onClosed.run();
            final FrameLayout gone = scrim;
            scrim = null;
            stage = null;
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
            if (stage != null) stage.stop();
            restoreSiblings();
            removeCard();
        }

        private void removeCard() {
            if (scrim != null) {
                ViewGroup parent = (ViewGroup) scrim.getParent();
                if (parent != null) parent.removeView(scrim);
            }
            scrim = null;
            stage = null;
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

        private static LinearLayout.LayoutParams lp(int w, int h, float l, float t, float r, float b) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w < 0 ? w : V.dp(w), h < 0 ? h : V.dp(h));
            p.setMargins(V.dp(l), V.dp(t), V.dp(r), V.dp(b));
            return p;
        }
    }

    /**
     * Animated TV preview viewport for {@link Card}. Plays {@code assets/whatsnew_<step>.gif} via {@link Movie} when
     * bundled, or renders a smooth 30 fps Liquid Glass motion preview matching each feature.
     */
    @SuppressWarnings("deprecation")
    private static final class StagePreview extends View {
        private final boolean still;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private int step, accent = 0xFFFFA45C;
        private Movie gif;
        private long startMs;
        private boolean running;

        private final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!running) return;
                invalidate();
                postDelayed(this, 33L);
            }
        };

        StagePreview(Context c, boolean still) {
            super(c);
            this.still = still;
        }

        void showStep(int s, int color) {
            step = s;
            accent = color;
            gif = loadGif("whatsnew_" + s + ".gif");
            startMs = SystemClock.uptimeMillis();
            stop();
            if (!still) {
                running = true;
                post(tick);
            } else {
                invalidate();
            }
        }

        void stop() {
            running = false;
            removeCallbacks(tick);
        }

        @Override protected void onDetachedFromWindow() {
            stop();
            super.onDetachedFromWindow();
        }

        private Movie loadGif(String name) {
            try (InputStream in = getContext().getAssets().open(name)) {
                return Movie.decodeStream(in);
            } catch (Throwable ignored) {
                return null;
            }
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (gif != null && gif.width() > 0 && gif.height() > 0) {
                int dur = Math.max(1000, gif.duration());
                gif.setTime(still ? dur / 3 : (int) ((SystemClock.uptimeMillis() - startMs) % dur));
                float sx = w / (float) gif.width(), sy = h / (float) gif.height();
                float sc = Math.max(sx, sy);
                c.save();
                c.translate((w - gif.width() * sc) * 0.5f, (h - gif.height() * sc) * 0.5f);
                c.scale(sc, sc);
                gif.draw(c, 0, 0);
                c.restore();
                return;
            }

            float t = still ? 0.35f : ((SystemClock.uptimeMillis() - startMs) % 4200L) / 4200f;
            float wave = 0.5f - 0.5f * (float) Math.cos(t * Math.PI * 2.0);
            float dp = w / 400f;

            // Soft radial ambient glow (no hard circle edge)
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new android.graphics.RadialGradient(
                    w * (0.35f + 0.30f * wave), h * 0.35f, h * 0.72f,
                    new int[] {U.alpha(accent, 0.24f), U.alpha(accent, 0.06f), 0x00000000},
                    new float[] {0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            if (step == 0) drawSettingsRedesign(c, w, h, dp, t, wave);
            else if (step == 1) drawControlCenter(c, w, h, dp, t, wave);
            else if (step == 2) drawWhatsNewAndPhone(c, w, h, dp, t, wave);
            else drawSmoothAndRam(c, w, h, dp, t, wave);
        }

        private void txt(Canvas c, String s, float x, float y, float szDp, int color, boolean bold, float dp) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            paint.setTextSize(szDp * dp);
            paint.setTypeface(bold ? U.BOLD : U.MED);
            c.drawText(s, x, y, paint);
        }

        private void drawSettingsRedesign(Canvas c, int w, int h, float dp, float t, float wave) {
            // 2-column floating Liquid Glass Settings sheet (2 categories + collapsible Bento rows)
            float sx = 24 * dp, sy = 18 * dp, sw = w - 48 * dp, sh = h - 36 * dp;
            rf.set(sx, sy, sx + sw, sy + sh);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x1EFFFFFF);
            c.drawRoundRect(rf, 18 * dp, 18 * dp, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.1f * dp);
            paint.setColor(0x3DFFFFFF);
            c.drawRoundRect(rf, 18 * dp, 18 * dp, paint);

            // Left rail: 2 categories
            float railW = 114 * dp;
            txt(c, "APPEARANCE", sx + 14 * dp, sy + 28 * dp, 8f, accent, true, dp);
            String[] cats = {"Look & feel", "Cinema Dock", "Backup & updates"};
            int sel = (int) (t * 3f) % 3;
            for (int i = 0; i < 3; i++) {
                float ry = sy + 38 * dp + i * 32 * dp + (i == 2 ? 18 * dp : 0);
                if (i == 2) txt(c, "CONTENT & SYSTEM", sx + 14 * dp, ry - 8 * dp, 7.5f, 0x88FFFFFF, true, dp);
                rf.set(sx + 10 * dp, ry, sx + railW - 6 * dp, ry + 26 * dp);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(i == sel ? U.alpha(accent, 0.30f) : 0x10FFFFFF);
                c.drawRoundRect(rf, 9 * dp, 9 * dp, paint);
                txt(c, cats[i], sx + 18 * dp, ry + 16.5f * dp, 8.8f, 0xFFFFFFFF, i == sel, dp);
            }

            // Right pane: collapsible Bento groups
            float rx = sx + railW + 10 * dp, rw = sw - railW - 22 * dp;
            String[] rows = {"Theme & glass", "Spotlight filters  \u25be", "Dock appearance  \u25be", "Ambient & saver  \u25be"};
            for (int i = 0; i < 4; i++) {
                float ry = sy + 22 * dp + i * 42 * dp;
                boolean foc = i == (int) (t * 4f) % 4;
                rf.set(rx, ry, rx + rw, ry + 32 * dp);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(foc ? 0x26FFFFFF : 0x12FFFFFF);
                c.drawRoundRect(rf, 10 * dp, 10 * dp, paint);
                if (foc) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.4f * dp);
                    paint.setColor(0xE6FFFFFF);
                    c.drawRoundRect(rf, 10 * dp, 10 * dp, paint);
                }
                txt(c, rows[i], rx + 12 * dp, ry + 20 * dp, 9.2f, 0xFFFFFFFF, foc, dp);
            }
        }

        private void drawControlCenter(Canvas c, int w, int h, float dp, float t, float wave) {
            float slide = (1f - wave) * 7 * dp;
            float sx = 34 * dp, sy = 16 * dp + slide, sw = w - 68 * dp, sh = h - 32 * dp;
            rf.set(sx, sy, sx + sw, sy + sh);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x20FFFFFF);
            c.drawRoundRect(rf, 18 * dp, 18 * dp, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.1f * dp);
            paint.setColor(0x3DFFFFFF);
            c.drawRoundRect(rf, 18 * dp, 18 * dp, paint);

            int active = (int) (t * 4f) % 4;
            float p = 12 * dp, bw = (sw - p * 3) * 0.46f, rw = sw - p * 3 - bw;

            // Row 1: Turn off (left) + Wi-Fi & Evening (right)
            rf.set(sx + p, sy + p, sx + p + bw, sy + p + 64 * dp);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(active == 0 ? U.alpha(0xFFFF6B6B, 0.36f) : 0x18FFFFFF);
            c.drawRoundRect(rf, 12 * dp, 12 * dp, paint);
            txt(c, "Turn off", sx + p + 12 * dp, sy + p + 40 * dp, 10.5f, 0xFFFFFFFF, true, dp);

            rf.set(sx + p * 2 + bw, sy + p, sx + sw - p, sy + p + 29 * dp);
            paint.setColor(active == 1 ? U.alpha(0xFF60A5FA, 0.38f) : 0x18FFFFFF);
            c.drawRoundRect(rf, 10 * dp, 10 * dp, paint);
            txt(c, "Wi-Fi  \u00b7  Connected", sx + p * 2 + bw + 10 * dp, sy + p + 18.5f * dp, 9f, 0xE6FFFFFF, true, dp);

            rf.set(sx + p * 2 + bw, sy + p + 35 * dp, sx + sw - p, sy + p + 64 * dp);
            paint.setColor(active == 2 ? U.alpha(0xFF34D399, 0.38f) : 0x18FFFFFF);
            c.drawRoundRect(rf, 10 * dp, 10 * dp, paint);
            txt(c, "Evening  \u00b7  On", sx + p * 2 + bw + 10 * dp, sy + p + 53.5f * dp, 9f, 0xE6FFFFFF, true, dp);

            // Row 2: Recent & RAM bar + Sleep
            float r2y = sy + p + 73 * dp, r2w = (sw - p * 3) * 0.64f;
            rf.set(sx + p, r2y, sx + p + r2w, r2y + 42 * dp);
            paint.setColor(0x18FFFFFF);
            c.drawRoundRect(rf, 11 * dp, 11 * dp, paint);
            txt(c, "RAM 45%", sx + p + 10 * dp, r2y + 17 * dp, 9f, 0xE6FFFFFF, true, dp);
            rf.set(sx + p + 10 * dp, r2y + 26 * dp, sx + p + r2w - 10 * dp, r2y + 32 * dp);
            paint.setColor(0x28FFFFFF);
            c.drawRoundRect(rf, 3 * dp, 3 * dp, paint);
            rf.set(sx + p + 10 * dp, r2y + 26 * dp, sx + p + 10 * dp + (r2w - 20 * dp) * (0.45f + 0.15f * wave), r2y + 32 * dp);
            paint.setColor(accent);
            c.drawRoundRect(rf, 3 * dp, 3 * dp, paint);

            rf.set(sx + p * 2 + r2w, r2y, sx + sw - p, r2y + 42 * dp);
            paint.setColor(0x18FFFFFF);
            c.drawRoundRect(rf, 11 * dp, 11 * dp, paint);
            txt(c, "Sleep", sx + p * 2 + r2w + 12 * dp, r2y + 25 * dp, 9.5f, 0xE6FFFFFF, true, dp);

            // Row 3: Boost, Ambient, Bluetooth, Settings
            String[] labels = {"Boost", "Ambient", "BT", "Settings"};
            float mw = (sw - p * 5) / 4f, my = r2y + 52 * dp, mh = sy + sh - p - my;
            for (int i = 0; i < 4; i++) {
                float mx = sx + p + i * (mw + p);
                boolean foc = active == 3 && i == 2;
                rf.set(mx, my, mx + mw, my + mh);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(foc ? U.alpha(accent, 0.42f) : 0x18FFFFFF);
                c.drawRoundRect(rf, 11 * dp, 11 * dp, paint);
                if (foc) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.6f * dp);
                    paint.setColor(0xF0FFFFFF);
                    c.drawRoundRect(rf, 11 * dp, 11 * dp, paint);
                }
                txt(c, labels[i], mx + 10 * dp, my + mh * 0.62f, 8.8f, 0xE6FFFFFF, true, dp);
            }
        }

        private void drawWhatsNewAndPhone(Canvas c, int w, int h, float dp, float t, float wave) {
            // Left: mini Phone Setup frosted card; Right: What's New live preview card
            float pw = 148 * dp, px = 22 * dp, py = 20 * dp, ph = h - 40 * dp;
            rf.set(px, py, px + pw, py + ph);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x20FFFFFF);
            c.drawRoundRect(rf, 16 * dp, 16 * dp, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.1f * dp);
            paint.setColor(0x3DFFFFFF);
            c.drawRoundRect(rf, 16 * dp, 16 * dp, paint);
            txt(c, "Lumiere TV", px + 14 * dp, py + 24 * dp, 10f, 0xFFFFFFFF, true, dp);
            rf.set(px + 14 * dp, py + 32 * dp, px + 88 * dp, py + 48 * dp);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x266EE787);
            c.drawRoundRect(rf, 8 * dp, 8 * dp, paint);
            txt(c, "TV Connected", px + 20 * dp, py + 43 * dp, 7.8f, 0xFF9EF0B0, true, dp);
            for (int i = 0; i < 3; i++) {
                float cy = py + 58 * dp + i * 44 * dp;
                rf.set(px + 12 * dp, cy, px + pw - 12 * dp, cy + 36 * dp);
                paint.setColor(0x14FFFFFF);
                c.drawRoundRect(rf, 10 * dp, 10 * dp, paint);
            }
            rf.set(px + 14 * dp, py + ph - 32 * dp, px + pw - 14 * dp, py + ph - 12 * dp);
            paint.setColor(U.alpha(accent, 0.78f));
            c.drawRoundRect(rf, 8 * dp, 8 * dp, paint);
            txt(c, "Save to TV", px + 44 * dp, py + ph - 19 * dp, 8.5f, 0xFF11141C, true, dp);

            // Right: What's new showcase preview
            float wx = px + pw + 14 * dp, ww = w - wx - 22 * dp;
            rf.set(wx, py + 12 * dp, wx + ww, py + ph - 12 * dp);
            paint.setColor(0x22FFFFFF);
            c.drawRoundRect(rf, 16 * dp, 16 * dp, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(U.alpha(accent, 0.55f + 0.35f * wave));
            c.drawRoundRect(rf, 16 * dp, 16 * dp, paint);
            txt(c, "What's new  \u00b7  v" + RELEASE, wx + 14 * dp, py + 38 * dp, 9.5f, 0xFFFFFFFF, true, dp);
            rf.set(wx + 14 * dp, py + 50 * dp, wx + ww - 14 * dp, py + ph - 34 * dp);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(U.alpha(accent, 0.22f + 0.14f * wave));
            c.drawRoundRect(rf, 12 * dp, 12 * dp, paint);
            txt(c, "Live GIF & Motion", wx + 36 * dp, py + ph * 0.54f, 10f, 0xFFFFFFFF, true, dp);
        }

        private void drawSmoothAndRam(Canvas c, int w, int h, float dp, float t, float wave) {
            // Top bar with Date pill + Live updating RAM pill + 60 FPS Smooth badge
            float y = 30 * dp, bh = 32 * dp;
            rf.set(22 * dp, y, 106 * dp, y + bh);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x24FFFFFF);
            c.drawRoundRect(rf, 16 * dp, 16 * dp, paint);
            txt(c, "8:47 PM", 36 * dp, y + 20 * dp, 9.5f, 0xFFFFFFFF, true, dp);

            boolean full = wave > 0.45f;
            float ramW = full ? 158 * dp : 78 * dp;
            rf.set(114 * dp, y, 114 * dp + ramW, y + bh);
            paint.setColor(U.alpha(accent, 0.32f));
            c.drawRoundRect(rf, 16 * dp, 16 * dp, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f * dp);
            paint.setColor(0xF0FFFFFF);
            c.drawRoundRect(rf, 16 * dp, 16 * dp, paint);
            txt(c, full ? "RAM 903 MB / 1.9 GB" : "RAM 46%", 126 * dp, y + 20 * dp, 9.2f, 0xFFFFFFFF, true, dp);

            // Smooth 60 FPS performance card below
            float cy = 88 * dp;
            rf.set(22 * dp, cy, w - 22 * dp, h - 22 * dp);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x1EFFFFFF);
            c.drawRoundRect(rf, 16 * dp, 16 * dp, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.1f * dp);
            paint.setColor(0x3DFFFFFF);
            c.drawRoundRect(rf, 16 * dp, 16 * dp, paint);
            txt(c, "Zero Blur Thrashing  \u00b7  tvOS Ease-Out", 36 * dp, cy + 28 * dp, 10.5f, 0xFFFFFFFF, true, dp);
            txt(c, "\u2022  Instant live RAM pill switching", 36 * dp, cy + 54 * dp, 9.2f, 0xCCFFFFFF, false, dp);
            txt(c, "\u2022  Isolated UI click audio & API 25 fixes", 36 * dp, cy + 74 * dp, 9.2f, 0xCCFFFFFF, false, dp);

            // Animated smoothness bar
            rf.set(36 * dp, cy + 92 * dp, w - 36 * dp, cy + 100 * dp);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x22FFFFFF);
            c.drawRoundRect(rf, 4 * dp, 4 * dp, paint);
            rf.set(36 * dp, cy + 92 * dp, 36 * dp + (w - 72 * dp) * (0.35f + 0.65f * wave), cy + 100 * dp);
            paint.setColor(accent);
            c.drawRoundRect(rf, 4 * dp, 4 * dp, paint);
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
