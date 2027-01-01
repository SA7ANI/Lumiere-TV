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
    static final String RELEASE = "1.6.1";

    /**
     * At most {@link #MAX_ITEMS}, so the card fits a TV screen as it is (it scrolls on a smaller one). The badges
     * take the profile colours ({@link Profiles#PALETTE}).
     */
    static final Item[] ITEMS = {
            new Item(Icon.LUMIERE_STAR, Profiles.PALETTE[0], R.string.wn_ott_title, R.string.wn_ott),
            new Item(Icon.SLIDERS, Profiles.PALETTE[1], R.string.cc_title, R.string.wn_cc),
            new Item(Icon.PLAY, Profiles.PALETTE[2], R.string.wn_topbar_title, R.string.wn_topbar),
            new Item(Icon.APPS, Profiles.PALETTE[3], R.string.wn_recents_title, R.string.wn_recents),
            new Item(Icon.BELL, Profiles.PALETTE[0], R.string.wn_notif_title, R.string.wn_notif),
            new Item(Icon.GRID9, Profiles.PALETTE[1], R.string.wn_grid_title, R.string.wn_grid),
            new Item(Icon.PHONE, Profiles.PALETTE[2], R.string.wn_phone_title, R.string.wn_phone),
            new Item(Icon.SUN, Profiles.PALETTE[3], R.string.wn_sky_title, R.string.wn_sky),
    };

    static final int MAX_ITEMS = 8, MAX_TITLE = 30, MAX_TEXT = 120;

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
    private static final String PREFS = "whats_new", K_SEEN = "last_seen_ver", K_NY_2027 = "ny_2027_seen";

    static boolean newYearDue(Context c) {
        if (c == null) return false;
        Dates.Day d = Dates.Day.today();
        boolean inWindow = (d.year == 2026 && d.month == 12 && d.day >= 30)
                || (d.year == 2027 && d.month == 1 && d.day <= 7);
        return inWindow && !c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(K_NY_2027, false);
    }

    static void markNewYearSeen(Context c) {
        if (c != null) c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(K_NY_2027, true).apply();
    }

    /** Vibrant, multi-scale colorful fireworks bursting all across the screen behind the glass card. */
    private static final class FireworksView extends View {
        private static final int BURSTS = 10, SPARKS = 44;
        private static final int[] COLORS = {
                0xFFFFD166, 0xFFFF4D8D, 0xFF38BDF8, 0xFF34D399,
                0xFFA78BFA, 0xFFFF6B6B, 0xFFFDE68A, 0xFFFB7185
        };
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final java.util.Random rnd = new java.util.Random();
        private final float[] bx = new float[BURSTS], by = new float[BURSTS], age = new float[BURSTS],
                life = new float[BURSTS], scale = new float[BURSTS];
        private final int[] col = new int[BURSTS], col2 = new int[BURSTS];
        private final float[][] vx = new float[BURSTS][SPARKS], vy = new float[BURSTS][SPARKS];
        private long lastNs;
        private boolean alive = true;

        FireworksView(Context c) {
            super(c);
            for (int i = 0; i < BURSTS; i++) {
                age[i] = -i * 0.24f;
                life[i] = 1.4f + rnd.nextFloat() * 0.7f;
            }
        }

        void stop() { alive = false; }

        private void spawn(int i, int w, int h) {
            bx[i] = w * (0.06f + rnd.nextFloat() * 0.88f);
            by[i] = h * (0.08f + rnd.nextFloat() * 0.72f);
            age[i] = 0f;
            scale[i] = 0.55f + rnd.nextFloat() * 1.15f;
            life[i] = (1.25f + rnd.nextFloat() * 0.65f) * (0.8f + 0.25f * scale[i]);
            col[i] = COLORS[rnd.nextInt(COLORS.length)];
            col2[i] = COLORS[rnd.nextInt(COLORS.length)];
            float baseSpd = Math.min(w, h) * (0.15f + rnd.nextFloat() * 0.14f) * scale[i];
            for (int s = 0; s < SPARKS; s++) {
                double ang = (Math.PI * 2.0 * s / SPARKS) + (rnd.nextFloat() - 0.5f) * 0.20;
                float ring = (s % 2 == 0) ? 1.0f : 0.62f;
                float spd = baseSpd * ring * (0.78f + rnd.nextFloat() * 0.35f);
                vx[i][s] = (float) (Math.cos(ang) * spd);
                vy[i][s] = (float) (Math.sin(ang) * spd);
            }
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            long now = System.nanoTime();
            float dt = lastNs == 0 ? 0.016f : Math.min(0.05f, (now - lastNs) / 1_000_000_000f);
            lastNs = now;

            float grav = h * 0.12f;
            float baseDot = Math.max(2.2f, h * 0.0036f);
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < BURSTS; i++) {
                if (age[i] < 0f) {
                    age[i] += dt;
                    if (age[i] >= 0f) spawn(i, w, h);
                    continue;
                }
                if (age[i] == 0f && bx[i] == 0f) spawn(i, w, h);
                age[i] += dt;
                if (age[i] >= life[i]) {
                    spawn(i, w, h);
                    continue;
                }
                float t = age[i];
                float prog = t / life[i];
                float alpha = prog < 0.12f ? (prog / 0.12f) : (1f - (prog - 0.12f) / 0.88f);
                float dotR = baseDot * (0.75f + 0.45f * scale[i]);

                if (prog < 0.24f) {
                    float fa = 1f - prog / 0.24f;
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(U.alpha(col[i], 0.45f * fa));
                    c.drawCircle(bx[i], by[i], dotR * (5f + 16f * prog) * scale[i], p);
                    p.setColor(U.alpha(0xFFFFFFFF, 0.55f * fa));
                    c.drawCircle(bx[i], by[i], dotR * 3.5f * fa, p);
                }

                for (int s = 0; s < SPARKS; s++) {
                    int sc = (s % 2 == 0) ? col[i] : col2[i];
                    float drag = 1f - 0.24f * prog;
                    float sx = bx[i] + vx[i][s] * t * drag;
                    float sy = by[i] + vy[i][s] * t * drag + 0.5f * grav * t * t;
                    float pt = Math.max(0f, t - 0.11f);
                    float pdrag = 1f - 0.24f * (pt / life[i]);
                    float tx = bx[i] + vx[i][s] * pt * pdrag;
                    float ty = by[i] + vy[i][s] * pt * pdrag + 0.5f * grav * pt * pt;
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(dotR * 1.25f);
                    p.setColor(U.alpha(sc, 0.82f * alpha));
                    c.drawLine(tx, ty, sx, sy, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(U.alpha(0xFFFFFFFF, 0.92f * alpha));
                    c.drawCircle(sx, sy, dotR * (1f - 0.35f * prog), p);
                }
            }
            if (alive) postInvalidateOnAnimation();
        }
    }

    /** Frameless bold Happy New Year 2027 typography over a tinted dark backdrop and colorful fireworks. */
    static void showNewYear2027(final Activity act, final Runnable onWhatsNew, final Runnable onDone) {
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        final android.app.Dialog dlg = new android.app.Dialog(act, android.R.style.Theme_Translucent_NoTitleBar);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xC806080E));
            dlg.getWindow().setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT);
            dlg.getWindow().setDimAmount(0.78f);
        }

        LinearLayout content = U.col(act);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        content.setPadding(V.dp(32), V.dp(28), V.dp(32), V.dp(32));

        Icon star = new Icon(act, Icon.LUMIERE_STAR);
        star.setColor(0xFFD8B66A);
        content.addView(star, new LinearLayout.LayoutParams(V.dp(36), V.dp(36)));

        TextView title = V.text(act, "Happy New Year", 34f, 800, 0xFFF3EBDD);
        title.setGravity(Gravity.CENTER);
        title.setShadowLayer(V.dpf(18), 0, V.dpf(3), 0xCC000000);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        tp.topMargin = V.dp(10);
        content.addView(title, tp);

        TextView year = V.text(act, "2027", 54f, 800, 0xFFD8B66A);
        year.setLetterSpacing(0.06f);
        year.setGravity(Gravity.CENTER);
        year.setShadowLayer(V.dpf(22), 0, V.dpf(4), 0xCC000000);
        LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        yp.topMargin = V.dp(-4);
        content.addView(year, yp);

        TextView sub = V.text(act, "Wishing you another year of great cinema on Lumiere TV.",
                12.5f, 400, 0xD8F3EBDD);
        sub.setGravity(Gravity.CENTER);
        sub.setShadowLayer(V.dpf(10), 0, V.dpf(2), 0xCC000000);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(V.dp(420), U.WRAP);
        sp.topMargin = V.dp(8);
        content.addView(sub, sp);

        final boolean[] goWhatsNew = {false};

        TextView cont = V.text(act, "What's New", 11.5f, 700, 0xFFFFFFFF);
        cont.setGravity(Gravity.CENTER);
        cont.setSingleLine(true);
        cont.setFocusable(true);
        cont.setFocusableInTouchMode(false);
        cont.setClickable(true);
        V.round(cont, 18f);
        final android.graphics.drawable.Drawable contIdle = Finish.onPicture(cont, V.dpf(18), false,
                V.shape(0x26FFFFFF, 18, 0x3CFFFFFF));
        final android.graphics.drawable.Drawable contFoc = Finish.onPicture(cont, V.dpf(18), true,
                V.cinemaSurface(true, 18));
        cont.setBackground(contFoc);
        cont.setOnFocusChangeListener((v, has) -> {
            cont.setBackground(has ? contFoc : contIdle);
            cont.setTextColor(has ? 0xFFFFFFFF : 0xE6F3EBDD);
            V.focusShadow(cont, has);
            cont.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f)
                    .setDuration(V.FOCUS_MS).setInterpolator(V.EASE_OUT).start();
        });
        Runnable accept = () -> {
            goWhatsNew[0] = true;
            dlg.dismiss();
        };
        cont.setOnClickListener(v -> accept.run());
        cont.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN
                    && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                accept.run();
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(V.dp(132), V.dp(36));
        cp.topMargin = V.dp(24);
        content.addView(cont, cp);

        TextView hint = V.text(act, "Back to close", 10f, 500, 0x88F3EBDD);
        hint.setGravity(Gravity.CENTER);
        hint.setShadowLayer(V.dpf(8), 0, V.dpf(1), 0xCC000000);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        hp.topMargin = V.dp(10);
        content.addView(hint, hp);

        final FireworksView fw = new FireworksView(act);
        FrameLayout root = new FrameLayout(act);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        root.addView(fw, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        root.addView(content, new FrameLayout.LayoutParams(U.WRAP, U.WRAP, Gravity.CENTER));
        dlg.setContentView(root);
        dlg.setOnDismissListener(d -> {
            fw.stop();
            if (goWhatsNew[0] && onWhatsNew != null) onWhatsNew.run();
            else if (onDone != null) onDone.run();
        });
        dlg.show();
        cont.post(cont::requestFocus);
    }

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
     * Reusable Liquid Glass Bento "What's new" template:
     * <ul>
     *   <li>{@code mosaicWrap}: 3-column Bento overview (4/3/4 rows, 392dp aligned) with clickable feature tiles and
     *       bottom-right {@code Next} tile.</li>
     *   <li>{@code detailWrap}: 4 chapter Bento pages ({@link #DETAIL_PAGES} + {@link #detailSpecFor}) with
     *       non-focusable visual tiles and bottom-right {@code Back} / {@code Next} (or {@code Continue}) actions.</li>
     *   <li>{@link BackdropView}: translucent per-chapter atmospheric light blooms behind {@link Finish#panel} glass.</li>
     * </ul>
     * For future releases, update {@link #RELEASE}, {@link #DETAIL_PAGES}, {@link #detailSpecFor}, and {@code show()}.
     */
    static final class Card {
        private final Activity act;
        private final FrameLayout host;
        private final boolean inSettings;
        private final Runnable onClosed;
        private final boolean still;
        private FrameLayout scrim;
        private FrameLayout cardRoot;
        private LinearLayout card;
        private LinearLayout mosaicWrap;
        private LinearLayout detailWrap;
        private TextView continueBtn;
        private Item[] shown;
        private boolean open;
        private View lastMosaicFocus;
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
            final int accent = V.cinemaAccent();
            scrim = new FrameLayout(act) {
                @Override public boolean dispatchKeyEvent(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                        if (e.getAction() == KeyEvent.ACTION_DOWN) {
                            if (detailWrap != null && detailWrap.getVisibility() == View.VISIBLE) {
                                closeDetailPage();
                            } else {
                                dismiss();
                            }
                        }
                        return true;
                    }
                    return super.dispatchKeyEvent(e);
                }
            };
            scrim.setBackgroundColor(0xD805080F);
            scrim.setClickable(true);
            scrim.setFocusable(false);
            scrim.setAlpha(0f);

            cardRoot = new FrameLayout(act);
            cardRoot.setClipToOutline(true);
            cardRoot.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), V.dpf(24));
                }
            });
            GradientDrawable panelBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {0xE8EEF2F8, 0xDFDCE3EE, 0xE6E7ECF4});
            panelBg.setCornerRadius(V.dpf(24));
            panelBg.setStroke(Math.max(1, V.dp(1.5f)), 0xE0FFFFFF);
            cardRoot.setBackground(panelBg);
            cardRoot.setElevation(U.f(20));

            card = U.col(act);
            card.setPadding(V.dp(18), V.dp(18), V.dp(18), V.dp(18));
            card.setClipChildren(false);
            card.setClipToPadding(false);

            int g = V.dp(7);
            int l1 = V.dp(98), l2 = V.dp(118), l3 = V.dp(103), l4 = V.dp(52);
            int c1 = V.dp(126), c2 = V.dp(132), c3 = V.dp(120);
            int r1 = V.dp(96), r2 = V.dp(96), r3 = V.dp(96), r4 = V.dp(83);

            mosaicWrap = U.col(act);
            mosaicWrap.setClipChildren(false);
            mosaicWrap.setClipToPadding(false);

            LinearLayout mosaic = U.row(act);
            mosaic.setClipChildren(false);
            mosaic.setClipToPadding(false);

            // --- LEFT COLUMN (4 rows = 392dp) ---
            LinearLayout colL = U.col(act);
            colL.setClipChildren(false);
            colL.setClipToPadding(false);

            LinearLayout lTop = U.row(act);
            lTop.setClipChildren(false);
            lTop.addView(bentoIconTile(Icon.LUMIERE_STAR, 0xFFFF8A3D, "Liquid Glass",
                    "Real-time Liquid Glass refraction, diagonal specular rims, and lifted focus shadows across every surface."),
                    new LinearLayout.LayoutParams(0, l1, 1f));
            LinearLayout.LayoutParams lTop2 = new LinearLayout.LayoutParams(0, l1, 1f);
            lTop2.leftMargin = g;
            lTop.addView(bentoIconTile(Icon.BELL, 0xFFFF5E57, "TV Notifications",
                    "Standalone top-bar Bell pill with unread dot, Liquid Glass Notifications drawer, and Press \u2192 to remove or clear all."), lTop2);
            colL.addView(lTop, new LinearLayout.LayoutParams(U.MATCH, l1));

            LinearLayout.LayoutParams lMidP = new LinearLayout.LayoutParams(U.MATCH, l2);
            lMidP.topMargin = g;
            colL.addView(bentoStarryTile(), lMidP);

            LinearLayout lBot = U.row(act);
            lBot.setClipChildren(false);
            lBot.addView(bentoTogglesTile(), new LinearLayout.LayoutParams(0, l3, 1f));
            LinearLayout.LayoutParams lBot2 = new LinearLayout.LayoutParams(0, l3, 1f);
            lBot2.leftMargin = g;
            lBot.addView(bentoRamTile(), lBot2);
            LinearLayout.LayoutParams lBotP = new LinearLayout.LayoutParams(U.MATCH, l3);
            lBotP.topMargin = g;
            colL.addView(lBot, lBotP);

            LinearLayout.LayoutParams l4P = new LinearLayout.LayoutParams(U.MATCH, l4);
            l4P.topMargin = g;
            colL.addView(bentoTypoBarTile(0xFFFF8A3D, "Zero-ANR Speed",
                    "Live RAM & Low-End TV Speed",
                    "Real-time 1s RAM HUD, zero-ANR MemStats, RGB565 fast poster decoding, and full Liquid Glass on 1.5\u20132 GB RAM TVs."), l4P);

            mosaic.addView(colL, new LinearLayout.LayoutParams(0, U.WRAP, 1.0f));

            // --- CENTER COLUMN (3 rows = 392dp) ---
            LinearLayout colC = U.col(act);
            colC.setClipChildren(false);
            colC.setClipToPadding(false);

            LinearLayout cTop = U.row(act);
            cTop.setClipChildren(false);
            cTop.addView(bentoNavPillsTile(), new LinearLayout.LayoutParams(0, c1, 0.80f));
            LinearLayout.LayoutParams cTop2 = new LinearLayout.LayoutParams(0, c1, 1.40f);
            cTop2.leftMargin = g;
            cTop.addView(bentoBannerGridTile(), cTop2);
            colC.addView(cTop, new LinearLayout.LayoutParams(U.MATCH, c1));

            LinearLayout.LayoutParams cMidP = new LinearLayout.LayoutParams(U.MATCH, c2);
            cMidP.topMargin = g;
            colC.addView(bentoHeroTile(accent), cMidP);

            LinearLayout cBot = U.row(act);
            cBot.setClipChildren(false);
            cBot.addView(bentoSportsTile(), new LinearLayout.LayoutParams(0, c3, 1.30f));
            LinearLayout.LayoutParams cBot2 = new LinearLayout.LayoutParams(0, c3, 0.90f);
            cBot2.leftMargin = g;
            cBot.addView(bentoCollectionsTile(), cBot2);
            LinearLayout.LayoutParams cBotP = new LinearLayout.LayoutParams(U.MATCH, c3);
            cBotP.topMargin = g;
            colC.addView(cBot, cBotP);

            LinearLayout.LayoutParams colCP = new LinearLayout.LayoutParams(0, U.WRAP, 1.52f);
            colCP.leftMargin = g;
            mosaic.addView(colC, colCP);

            // --- RIGHT COLUMN (4 rows = 392dp) ---
            LinearLayout colR = U.col(act);
            colR.setClipChildren(false);
            colR.setClipToPadding(false);

            LinearLayout rTop = U.row(act);
            rTop.setClipChildren(false);
            rTop.addView(bentoThemesTile(), new LinearLayout.LayoutParams(0, r1, 1f));
            LinearLayout.LayoutParams rTop2 = new LinearLayout.LayoutParams(0, r1, 1f);
            rTop2.leftMargin = g;
            rTop.addView(bentoIconTile(Icon.PHONE, 0xFF34D399, "Phone QR Setup",
                    "Scan the QR code from your phone to paste TMDB keys, upload profile photos & app icons, or import Nuvio collections."), rTop2);
            colR.addView(rTop, new LinearLayout.LayoutParams(U.MATCH, r1));

            LinearLayout.LayoutParams rMidP = new LinearLayout.LayoutParams(U.MATCH, r2);
            rMidP.topMargin = g;
            colR.addView(bentoSliderTile(accent), rMidP);

            LinearLayout rMid2 = U.row(act);
            rMid2.setClipChildren(false);
            rMid2.addView(bentoIconTile(Icon.PLAY, 0xFF60A5FA, "Nuvio Connect",
                    "QR phone sign-in, per-profile Nuvio linking, two-way Watchlist sync (OneList), plus Simkl, MDBList & Stremio row."),
                    new LinearLayout.LayoutParams(0, r3, 1f));
            LinearLayout.LayoutParams rMid2b = new LinearLayout.LayoutParams(0, r3, 1f);
            rMid2b.leftMargin = g;
            rMid2.addView(bentoIconTile(Icon.GRID9, 0xFFA78BFA, "QR Backup",
                    "Full launcher backup & restore over local Wi-Fi from your phone."), rMid2b);
            LinearLayout.LayoutParams r3P = new LinearLayout.LayoutParams(U.MATCH, r3);
            r3P.topMargin = g;
            colR.addView(rMid2, r3P);

            View nextTile = bentoNextTile(accent, Tr.s(R.string.wn_next), () -> openDetailByIndex(0, null));
            LinearLayout.LayoutParams r4P = new LinearLayout.LayoutParams(U.MATCH, r4);
            r4P.topMargin = g;
            colR.addView(nextTile, r4P);

            LinearLayout.LayoutParams colRP = new LinearLayout.LayoutParams(0, U.WRAP, 1.0f);
            colRP.leftMargin = g;
            mosaic.addView(colR, colRP);

            mosaicWrap.addView(mosaic, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
            card.addView(mosaicWrap, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

            detailWrap = U.col(act);
            detailWrap.setVisibility(View.GONE);
            detailWrap.setClipChildren(false);
            detailWrap.setClipToPadding(false);
            card.addView(detailWrap, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

            cardRoot.addView(card, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
            int maxW = host.getWidth() > 0 ? host.getWidth() - V.dp(48) : V.dp(850);
            FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(Math.min(V.dp(850), maxW), U.WRAP, Gravity.CENTER);
            scrim.addView(cardRoot, cp);

            blockSiblings();
            float topZ = 0f;
            for (int i = 0; i < host.getChildCount(); i++) topZ = Math.max(topZ, host.getChildAt(i).getZ());
            scrim.setOutlineProvider(null);
            scrim.setTranslationZ(topZ + 2f);
            host.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            scrim.bringToFront();
            open = true;

            if (still) {
                scrim.setAlpha(1f);
                cardRoot.setScaleX(1f);
                cardRoot.setScaleY(1f);
            } else {
                cardRoot.setScaleX(0.955f);
                cardRoot.setScaleY(0.955f);
                cardRoot.setTranslationY(V.dpf(10));
                scrim.animate().alpha(1f).setDuration(190).setInterpolator(V.EASE_OUT).start();
                cardRoot.animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(240).setInterpolator(V.EASE_OUT).start();
            }
            nextTile.post(nextTile::requestFocus);
        }

        private static final class PageRef {
            final int icon, color;
            final String title, desc;
            PageRef(int icon, int color, String title, String desc) {
                this.icon = icon; this.color = color; this.title = title; this.desc = desc;
            }
        }

        private static final PageRef[] DETAIL_PAGES = {
                new PageRef(Icon.LUMIERE_STAR, 0xFFD8B66A, "Lumiere Identity & Glass",
                        "Midnight Black & Champagne Gold star icon & SemiBold 16:9 banner, timeless Ivory/Gold welcome intro, Liquid Glass, and 8 live themes."),
                new PageRef(Icon.SLIDERS, 0xFF34D399, "Control Center & Speed",
                        "Resizable Control Center tiles (1\u00d71, 2\u00d71, 2\u00d72), top-bar Bell notifications, 1s live RAM HUD, and Fire OS API 25 stability."),
                new PageRef(Icon.PLAY, 0xFF22C55E, "Sports & Nuvio",
                        "Live match ticker & 5-sport hub, full Nuvio collection profile import with animated folders, and one-click deep links."),
                new PageRef(Icon.PHONE, 0xFF60A5FA, "Settings & Phone Setup",
                        "2-column Settings with live Home backdrop, 16:9 banner grids with clear logos, and Phone QR setup & backup."),
                new PageRef(Icon.GRID9, 0xFF38BDF8, "Nuvio Connect & OneList",
                        "QR phone sign-in to Nuvio, per-profile linking, filtered Continue Watching, two-way 300-title Watchlist sync, and LastLists."),
                new PageRef(Icon.APPS, 0xFFA78BFA, "Trackers, Stremio & Players",
                        "Simkl & MDBList QR sync, Stremio TV Continue Watching, Jellyfin search, WuPlay & STRMR, and Ambient history.")
        };

        private int findPageIndex(String title) {
            if (title == null) return 0;
            if (title.contains("Nuvio Connect") || title.contains("OneList")) return 4;
            if (title.contains("Trackers") || title.contains("Simkl")
                    || title.contains("Stremio") || title.contains("Players")) return 5;
            if (title.contains("Control") || title.contains("Notifications")
                    || title.contains("RAM") || title.contains("Speed")) return 1;
            if (title.contains("Sports") || title.contains("Collections")
                    || title.contains("Nuvio")) return 2;
            if (title.contains("Settings") || title.contains("Banner")
                    || title.contains("QR") || title.contains("Backup")) return 3;
            return 0;
        }

        private void openDetailByIndex(int idx, View sourceTile) {
            openDetailByIndex(idx, sourceTile, true);
        }

        private void openDetailByIndex(int idx, View sourceTile, boolean focusNext) {
            int safe = Math.max(0, Math.min(idx, DETAIL_PAGES.length - 1));
            PageRef p = DETAIL_PAGES[safe];
            openDetailPageInternal(sourceTile, safe, p.icon, p.color, p.title, p.desc, focusNext);
        }

        private void openDetailPage(View sourceTile, int iconType, int color, String title, String desc) {
            int idx = findPageIndex(title);
            openDetailPageInternal(sourceTile, idx, iconType, color, title, desc, true);
        }

        private void openDetailPageInternal(View sourceTile, int pageIdx, int iconType, int color, String title, String desc, boolean focusNext) {
            if (sourceTile != null) lastMosaicFocus = sourceTile;
            detailWrap.removeAllViews();
            detailWrap.setPadding(0, 0, 0, 0);

            final int accent = V.cinemaAccent();
            int g = V.dp(7);
            int l1 = V.dp(98), l2 = V.dp(118), l3 = V.dp(103), l4 = V.dp(52);
            int c1 = V.dp(126), c2 = V.dp(132), c3 = V.dp(120);
            int r1 = V.dp(96), r2 = V.dp(96), r3 = V.dp(96), r4 = V.dp(83);
            DetailSpec spec = detailSpecFor(title, iconType, color, desc);

            LinearLayout mosaic = U.row(act);
            mosaic.setClipChildren(false);
            mosaic.setClipToPadding(false);

            // --- LEFT COLUMN (4 rows = 392dp) ---
            LinearLayout colL = U.col(act);
            colL.setClipChildren(false);
            colL.setClipToPadding(false);

            LinearLayout lTop = U.row(act);
            lTop.setClipChildren(false);
            lTop.addView(bentoSubIconTile(spec.s[0]), new LinearLayout.LayoutParams(0, l1, 1f));
            LinearLayout.LayoutParams lTop2 = new LinearLayout.LayoutParams(0, l1, 1f);
            lTop2.leftMargin = g;
            lTop.addView(bentoSubIconTile(spec.s[1]), lTop2);
            colL.addView(lTop, new LinearLayout.LayoutParams(U.MATCH, l1));

            LinearLayout.LayoutParams lMidP = new LinearLayout.LayoutParams(U.MATCH, l2);
            lMidP.topMargin = g;
            colL.addView(bentoSubWideTile(spec.color, "OVERVIEW", spec.title, spec.desc), lMidP);

            LinearLayout lBot = U.row(act);
            lBot.setClipChildren(false);
            lBot.addView(bentoSubTogglesTile(spec.color, spec.toggles), new LinearLayout.LayoutParams(0, l3, 1f));
            LinearLayout.LayoutParams lBot2 = new LinearLayout.LayoutParams(0, l3, 1f);
            lBot2.leftMargin = g;
            lBot.addView(bentoSubBarsTile(spec.color, spec.barsTitle, spec.barsCols), lBot2);
            LinearLayout.LayoutParams lBotP = new LinearLayout.LayoutParams(U.MATCH, l3);
            lBotP.topMargin = g;
            colL.addView(lBot, lBotP);

            LinearLayout.LayoutParams l4P = new LinearLayout.LayoutParams(U.MATCH, l4);
            l4P.topMargin = g;
            colL.addView(bentoSubTypoBar(spec.color, spec.typoHead + "  \u00b7  " + spec.typoSub), l4P);

            mosaic.addView(colL, new LinearLayout.LayoutParams(0, U.WRAP, 1.0f));

            // --- CENTER COLUMN (3 rows = 392dp) ---
            LinearLayout colC = U.col(act);
            colC.setClipChildren(false);
            colC.setClipToPadding(false);

            LinearLayout cTop = U.row(act);
            cTop.setClipChildren(false);
            cTop.addView(bentoSubPillsTile(spec.color, spec.pillsTitle, spec.pills),
                    new LinearLayout.LayoutParams(0, c1, 0.85f));
            LinearLayout.LayoutParams cTop2 = new LinearLayout.LayoutParams(0, c1, 1.35f);
            cTop2.leftMargin = g;
            cTop.addView(bentoSubWideTile(spec.color, "QUICK TIP", spec.tipTitle, spec.tipBody), cTop2);
            colC.addView(cTop, new LinearLayout.LayoutParams(U.MATCH, c1));

            LinearLayout.LayoutParams cMidP = new LinearLayout.LayoutParams(U.MATCH, c2);
            cMidP.topMargin = g;
            colC.addView(bentoDetailHeroTile(spec.title, spec.color, pageIdx), cMidP);

            LinearLayout cBot = U.row(act);
            cBot.setClipChildren(false);
            cBot.addView(bentoSubMetricTile(spec.color, spec.metricVal, spec.metricCap),
                    new LinearLayout.LayoutParams(0, c3, 1.25f));
            LinearLayout.LayoutParams cBot2 = new LinearLayout.LayoutParams(0, c3, 0.95f);
            cBot2.leftMargin = g;
            cBot.addView(bentoSubIconTile(spec.s[5]), cBot2);
            LinearLayout.LayoutParams cBotP = new LinearLayout.LayoutParams(U.MATCH, c3);
            cBotP.topMargin = g;
            colC.addView(cBot, cBotP);

            LinearLayout.LayoutParams colCP = new LinearLayout.LayoutParams(0, U.WRAP, 1.52f);
            colCP.leftMargin = g;
            mosaic.addView(colC, colCP);

            // --- RIGHT COLUMN (4 rows = 392dp) ---
            LinearLayout colR = U.col(act);
            colR.setClipChildren(false);
            colR.setClipToPadding(false);

            LinearLayout rTop = U.row(act);
            rTop.setClipChildren(false);
            rTop.addView(bentoSubIconTile(spec.s[6]), new LinearLayout.LayoutParams(0, r1, 1f));
            LinearLayout.LayoutParams rTop2 = new LinearLayout.LayoutParams(0, r1, 1f);
            rTop2.leftMargin = g;
            rTop.addView(bentoSubIconTile(spec.s[7]), rTop2);
            colR.addView(rTop, new LinearLayout.LayoutParams(U.MATCH, r1));

            LinearLayout.LayoutParams rMidP = new LinearLayout.LayoutParams(U.MATCH, r2);
            rMidP.topMargin = g;
            colR.addView(bentoSubIconTile(spec.s[4]), rMidP);

            LinearLayout rMid2 = U.row(act);
            rMid2.setClipChildren(false);
            rMid2.addView(bentoSubIconTile(spec.s[2]), new LinearLayout.LayoutParams(0, r3, 1f));
            LinearLayout.LayoutParams rMid2b = new LinearLayout.LayoutParams(0, r3, 1f);
            rMid2b.leftMargin = g;
            rMid2.addView(bentoSubIconTile(spec.s[3]), rMid2b);
            LinearLayout.LayoutParams r3P = new LinearLayout.LayoutParams(U.MATCH, r3);
            r3P.topMargin = g;
            colR.addView(rMid2, r3P);

            LinearLayout rBot = U.row(act);
            rBot.setClipChildren(false);
            View backTile = bentoActionTile("\u2190", Tr.s(R.string.ds_back).replace("\u2039", "").trim(),
                    0x26FFFFFF, 0x44FFFFFF, false, () -> {
                        if (pageIdx > 0) openDetailByIndex(pageIdx - 1, null, false);
                        else closeDetailPage();
                    });
            rBot.addView(backTile, new LinearLayout.LayoutParams(0, r4, 1f));
            LinearLayout.LayoutParams rBot2 = new LinearLayout.LayoutParams(0, r4, 1f);
            rBot2.leftMargin = g;
            boolean isLast = pageIdx >= DETAIL_PAGES.length - 1;
            View nextTile = bentoNextTile(accent,
                    isLast ? Tr.s(R.string.wn_continue) : Tr.s(R.string.wn_next),
                    () -> {
                        if (!isLast) openDetailByIndex(pageIdx + 1, null, true);
                        else dismiss();
                    });
            rBot.addView(nextTile, rBot2);
            LinearLayout.LayoutParams r4P = new LinearLayout.LayoutParams(U.MATCH, r4);
            r4P.topMargin = g;
            colR.addView(rBot, r4P);

            LinearLayout.LayoutParams colRP = new LinearLayout.LayoutParams(0, U.WRAP, 1.0f);
            colRP.leftMargin = g;
            mosaic.addView(colR, colRP);

            detailWrap.addView(mosaic, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
            mosaicWrap.setVisibility(View.GONE);
            detailWrap.setVisibility(View.VISIBLE);
            final View targetFocus = focusNext ? nextTile : backTile;
            targetFocus.post(targetFocus::requestFocus);
        }

        private View bentoDetailHeroTile(String title, int color, int pageIdx) {
            FrameLayout box = bentoStaticTile(0xFFDD5E18, 0x44FFFFFF);
            GradientDrawable heroBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {U.mix(color, 0xFFFF9F43, 0.38f), U.mix(color, 0xFF141824, 0.48f)});
            heroBg.setCornerRadius(V.dpf(15));
            box.setBackground(heroBg);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(16), V.dp(12), V.dp(16), V.dp(12));
            TextView sub = V.caps(act, "LUMIERE TV \u00b7 V" + RELEASE + " \u00b7 " + (pageIdx + 1) + " / " + DETAIL_PAGES.length,
                    9.5f, 0xE6FFFFFF);
            sub.setLetterSpacing(0.22f);
            sub.setGravity(Gravity.CENTER);
            col.addView(sub, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
            TextView main = V.text(act, title, title.length() > 18 ? 20f : 24f, 800, 0xFFFFFFFF);
            main.setLetterSpacing(-0.02f);
            main.setGravity(Gravity.CENTER);
            main.setMaxLines(2);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
            mp.topMargin = V.dp(4);
            col.addView(main, mp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            return box;
        }

        private View bentoActionTile(String symbol, String label, int fill, int stroke, boolean accentStyle, Runnable onClick) {
            final FrameLayout box = new FrameLayout(act);
            box.setFocusable(true);
            box.setFocusableInTouchMode(true);
            box.setClipToOutline(true);
            box.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), V.dpf(15));
                }
            });
            final GradientDrawable idle = V.shape(LIGHT_CARD, 15, 0xCCFFFFFF);
            final GradientDrawable foc = V.shape(0xFFFFFFFF, 15, V.cinemaAccent());
            foc.setStroke(Math.max(2, V.dp(1.8f)), V.cinemaAccent());
            box.setBackground(idle);

            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            TextView arrow = V.text(act, symbol, 18f, 800, LIGHT_TEXT);
            arrow.setGravity(Gravity.CENTER);
            col.addView(arrow, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
            TextView tv = V.text(act, label, 10.5f, 800, LIGHT_TEXT);
            tv.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
            lp.topMargin = V.dp(4);
            col.addView(tv, lp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

            box.setOnFocusChangeListener((v, has) -> {
                box.setBackground(has ? foc : idle);
                V.focusShadow(box, has);
                box.animate().scaleX(has ? 1.03f : 1f).scaleY(has ? 1.03f : 1f)
                        .setDuration(V.FOCUS_MS).setInterpolator(V.EASE_OUT).start();
            });
            box.setOnClickListener(v -> onClick.run());
            return box;
        }

        private View bentoSubIconTile(SubTile st) {
            FrameLayout box = bentoStaticTile(0x16FFFFFF, 0x22FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(8), V.dp(8), V.dp(8), V.dp(8));
            Icon ic = new Icon(act, st.icon);
            ic.setColor(U.mix(st.color, 0xFF181B22, 0.10f));
            col.addView(ic, new LinearLayout.LayoutParams(V.dp(34), V.dp(34)));
            TextView tv = V.text(act, st.title, 9.0f, 700, LIGHT_TEXT);
            tv.setGravity(Gravity.CENTER);
            tv.setMaxLines(2);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            tp.topMargin = V.dp(6);
            col.addView(tv, tp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            return box;
        }

        private View bentoSubWideTile(int color, String eyebrow, String title, String body) {
            FrameLayout box = bentoStaticTile(0x16FFFFFF, 0x22FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER_VERTICAL);
            col.setPadding(V.dp(14), V.dp(12), V.dp(14), V.dp(12));
            TextView ey = V.caps(act, eyebrow, 8.0f, U.mix(color, 0xFF181B22, 0.25f));
            ey.setLetterSpacing(0.18f);
            col.addView(ey);
            TextView h = V.text(act, title, 11.5f, 700, LIGHT_TEXT);
            h.setMaxLines(1);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            hp.topMargin = V.dp(3);
            col.addView(h, hp);
            TextView b = V.text(act, body, 9.0f, 400, LIGHT_SUB);
            b.setLineSpacing(V.dpf(2f), 1f);
            b.setMaxLines(4);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            bp.topMargin = V.dp(5);
            col.addView(b, bp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            return box;
        }

        private View bentoSubPillsTile(int color, String title, String[] pills) {
            FrameLayout box = bentoStaticTile(0x16FFFFFF, 0x22FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(10), V.dp(8), V.dp(10), V.dp(8));
            for (int i = 0; i < Math.min(3, pills.length); i++) {
                TextView p = V.text(act, pills[i], 7.6f, 700, 0xFFFFFFFF);
                p.setGravity(Gravity.CENTER);
                p.setMaxLines(1);
                p.setPadding(V.dp(6), V.dp(3), V.dp(6), V.dp(3));
                p.setBackground(V.shape(i == 0 ? U.mix(color, 0xFF9A3412, 0.25f) : 0xFF5D331B, 99, 0));
                LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
                if (i > 0) pp.topMargin = V.dp(4);
                col.addView(p, pp);
            }
            TextView cap = V.text(act, title, 8.6f, 700, LIGHT_TEXT);
            cap.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            cp.topMargin = V.dp(6);
            col.addView(cap, cp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            return box;
        }

        private View bentoSubMetricTile(int color, String bigVal, String caption) {
            FrameLayout box = bentoStaticTile(LIGHT_CARD_ALT, 0xCCFFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(12), V.dp(10), V.dp(12), V.dp(10));
            TextView val = V.text(act, bigVal, 18f, 800, U.mix(color, 0xFF181B22, 0.25f));
            val.setGravity(Gravity.CENTER);
            val.setMaxLines(1);
            col.addView(val);
            TextView cap = V.text(act, caption, 8.8f, 600, LIGHT_SUB);
            cap.setGravity(Gravity.CENTER);
            cap.setMaxLines(2);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            cp.topMargin = V.dp(4);
            col.addView(cap, cp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            return box;
        }

        private View bentoTypoBarTile(int color, String headline, String detailTitle, String detailDesc) {
            FrameLayout box = bentoTile(0x16FFFFFF, 0x22FFFFFF);
            TextView h = V.text(act, headline, 14.5f, 800, U.mix(color, 0xFF9A3412, 0.30f));
            h.setGravity(Gravity.CENTER);
            h.setMaxLines(1);
            box.addView(h, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            box.setOnClickListener(v -> openDetailPage(box, Icon.APPS, color, detailTitle, detailDesc));
            return box;
        }

        private View bentoSubTypoBar(int color, String headline) {
            FrameLayout box = bentoStaticTile(0x16FFFFFF, 0x22FFFFFF);
            TextView h = V.text(act, headline, 12.0f, 800, U.mix(color, 0xFF9A3412, 0.30f));
            h.setGravity(Gravity.CENTER);
            h.setMaxLines(1);
            box.addView(h, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            return box;
        }

        private View bentoSubTypoTile(int color, String headline, String sub) {
            FrameLayout box = bentoStaticTile(0x16FFFFFF, 0x22FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(10), V.dp(10), V.dp(10), V.dp(10));
            TextView h = V.text(act, headline, 13.5f, 800, U.mix(color, 0xFF9A3412, 0.30f));
            h.setGravity(Gravity.CENTER);
            h.setMaxLines(2);
            col.addView(h);
            TextView s = V.text(act, sub, 8.0f, 600, LIGHT_SUB);
            s.setGravity(Gravity.CENTER);
            s.setMaxLines(2);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            sp.topMargin = V.dp(4);
            col.addView(s, sp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            return box;
        }

        private View bentoSubBarsTile(int color, String title, int[] heights) {
            FrameLayout box = bentoStaticTile(0x16FFFFFF, 0x22FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(10), V.dp(10), V.dp(10), V.dp(8));
            LinearLayout bars = U.row(act);
            bars.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            int hi = U.mix(color, 0xFF181B22, 0.10f);
            int lo = 0xFFD0D5DE;
            for (int i = 0; i < heights.length; i++) {
                View b = new View(act);
                b.setBackground(V.shape(i == heights.length / 2 ? hi : lo, 3, 0));
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(V.dp(7), V.dp(heights[i]));
                if (i > 0) bp.leftMargin = V.dp(3.5f);
                bars.addView(b, bp);
            }
            col.addView(bars, new LinearLayout.LayoutParams(U.MATCH, V.dp(42)));
            TextView cap = V.text(act, title, 8.5f, 700, LIGHT_TEXT);
            cap.setGravity(Gravity.CENTER);
            cap.setMaxLines(1);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            cp.topMargin = V.dp(7);
            col.addView(cap, cp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            return box;
        }

        private View bentoSubTogglesTile(int color, String[] labels) {
            FrameLayout box = bentoStaticTile(0x16FFFFFF, 0x22FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(9), V.dp(10), V.dp(9), V.dp(10));
            for (int i = 0; i < Math.min(3, labels.length); i++) {
                LinearLayout r = U.row(act);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(V.dp(6), V.dp(3.5f), V.dp(6), V.dp(3.5f));
                r.setBackground(V.shape(0xFFE8EBF1, 7, 0));
                TextView t = V.text(act, labels[i], 7.4f, 600, LIGHT_TEXT);
                t.setMaxLines(1);
                r.addView(t, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
                View sw = new View(act);
                sw.setBackground(V.shape(i == 0 ? 0xFF10B981 : 0xFFC5CBD4, 99, 0));
                r.addView(sw, new LinearLayout.LayoutParams(V.dp(13), V.dp(7.5f)));
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
                if (i > 0) rp.topMargin = V.dp(4);
                col.addView(r, rp);
            }
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            return box;
        }

        private static final class SubTile {
            final int icon, color;
            final String title;
            SubTile(int icon, int color, String title) {
                this.icon = icon;
                this.color = color;
                this.title = title;
            }
        }

        private static final class DetailSpec {
            final int icon, color;
            final String title, desc;
            final SubTile[] s;
            final String pillsTitle;
            final String[] pills;
            final String metricVal, metricCap;
            final String tipTitle, tipBody;
            final String typoHead, typoSub;
            final String barsTitle;
            final int[] barsCols;
            final String[] toggles;
            DetailSpec(int icon, int color, String title, String desc, SubTile[] s,
                       String pillsTitle, String[] pills, String metricVal, String metricCap,
                       String tipTitle, String tipBody,
                       String typoHead, String typoSub, String barsTitle, int[] barsCols, String[] toggles) {
                this.icon = icon; this.color = color; this.title = title; this.desc = desc;
                this.s = s; this.pillsTitle = pillsTitle; this.pills = pills;
                this.metricVal = metricVal; this.metricCap = metricCap;
                this.tipTitle = tipTitle; this.tipBody = tipBody;
                this.typoHead = typoHead; this.typoSub = typoSub;
                this.barsTitle = barsTitle; this.barsCols = barsCols; this.toggles = toggles;
            }
        }

        private DetailSpec detailSpecFor(String title, int icon, int color, String desc) {
            if (title.contains("Nuvio Connect") || title.contains("OneList")) {
                return new DetailSpec(icon, color, title, desc, new SubTile[] {
                        new SubTile(Icon.PHONE, 0xFF38BDF8, "Phone QR Login"),
                        new SubTile(Icon.APPS, 0xFF60A5FA, "Profile Linking"),
                        new SubTile(Icon.GRID9, 0xFFA78BFA, "OneList Sync"),
                        new SubTile(Icon.PLAY, 0xFF34D399, "Continue Sync"),
                        new SubTile(Icon.LUMIERE_STAR, 0xFFFF8A3D, "300 Watchlist"),
                        new SubTile(Icon.SLIDERS, 0xFFF472B6, "LastLists Cache"),
                        new SubTile(Icon.BELL, 0xFFFF5E57, "Fresh Switch"),
                        new SubTile(Icon.GEAR, 0xFFFFC078, "Settings Search")
                }, "Nuvio Connect", new String[] {"QR Phone Auth", "Per-Profile Link", "2-Way Watchlist"},
                        "2-Way", "OneList & Nuvio sync",
                        "Seamless Profiles", "Sign in once on your phone, link each TV profile, and keep Watchlist & Continue Watching in sync.",
                        "LastLists 12", "Per-profile CW memory", "Sync Scope", new int[] {24, 34, 38, 30, 26},
                        new String[] {"QR Login", "OneList", "LastLists"});
            }
            if (title.contains("Trackers") || title.contains("Stremio") || title.contains("Players")) {
                return new DetailSpec(icon, color, title, desc, new SubTile[] {
                        new SubTile(Icon.LUMIERE_STAR, 0xFFD8B66A, "PublicMetaDB"),
                        new SubTile(Icon.GRID9, 0xFF60A5FA, "MDBList Up Next"),
                        new SubTile(Icon.PLAY, 0xFF34D399, "Stremio TV Row"),
                        new SubTile(Icon.APPS, 0xFFFF8A3D, "Simkl Sync"),
                        new SubTile(Icon.SUN, 0xFF38BDF8, "WuPlay & STRMR"),
                        new SubTile(Icon.WALL, 0xFFF472B6, "Picks in Spotlight"),
                        new SubTile(Icon.SLIDERS, 0xFFFFC078, "History Sync"),
                        new SubTile(Icon.GEAR, 0xFFFF5E57, "Phone QR Key")
                }, "Discovery", new String[] {"PublicMetaDB Picks", "MDBList & Simkl", "Stremio Row"},
                        "Personalized", "PublicMetaDB & MDBList",
                        "Smart Picks", "Paste your PublicMetaDB API key via Phone QR to feed Picks into Spotlight & For you and sync watch history.",
                        "Bearer Auth", "Instant Phone QR key", "Integrations", new int[] {26, 36, 32, 38, 28},
                        new String[] {"PublicMetaDB", "MDBList", "Simkl"});
            }
            if (title.contains("Control") || title.contains("Speed")) {
                return new DetailSpec(icon, color, title, desc, new SubTile[] {
                        new SubTile(Icon.SLIDERS, 0xFF34D399, "Edit & Resize"),
                        new SubTile(Icon.BELL, 0xFFFF5E57, "TV Notifications"),
                        new SubTile(Icon.APPS, 0xFF60A5FA, "1s Live RAM"),
                        new SubTile(Icon.GRID9, 0xFFA78BFA, "RGB565 Posters"),
                        new SubTile(Icon.MOON, 0xFF38BDF8, "Sleep Timer"),
                        new SubTile(Icon.SUN, 0xFFFFC078, "Evening Mode"),
                        new SubTile(Icon.GEAR, 0xFF34D399, "Zero-ANR Polling"),
                        new SubTile(Icon.LUMIERE_STAR, 0xFFFF8A3D, "1.5 GB Tuned")
                }, "Tile Sizes", new String[] {"1\u00d71 Mini", "2\u00d71 Wide", "2\u00d72 Hero"},
                        "Hold OK", "Resize, move, or hide",
                        "Quick Control", "Press Edit in Control Center to move tiles, or press \u2192 on any notification to dismiss.",
                        "Zero-ANR", "1.5 GB RAM smooth", "Live RAM", new int[] {18, 28, 36, 24, 32},
                        new String[] {"Wi-Fi", "Evening", "Sleep"});
            }
            if (title.contains("Sports") || title.contains("Nuvio")) {
                return new DetailSpec(icon, color, title, desc, new SubTile[] {
                        new SubTile(Icon.PLAY, 0xFF22C55E, "Live Ticker"),
                        new SubTile(Icon.LUMIERE_STAR, 0xFFFFA45C, "5-Sport Hub"),
                        new SubTile(Icon.GRID9, 0xFFA78BFA, "JSON Profiles"),
                        new SubTile(Icon.WALL, 0xFFF472B6, "Animated Folders"),
                        new SubTile(Icon.SLIDERS, 0xFF60A5FA, "Hold OK Reorder"),
                        new SubTile(Icon.APPS, 0xFF34D399, "Toggle Shelves"),
                        new SubTile(Icon.BELL, 0xFFFF5E57, "nuviosports.xyz QR"),
                        new SubTile(Icon.SUN, 0xFF38BDF8, "Deep Link Play")
                }, "5 Sports", new String[] {"Football · Cricket", "F1 · MotoGP", "Basketball"},
                        "1-Click", "Nuvio sync & playback",
                        "Live Sports Add-on", "Scan nuviosports.xyz inside Lumiere Sports or Settings to configure & install live match streams in Nuvio.",
                        "Hold OK", "Reorder shelves & folders", "Collections", new int[] {24, 36, 30, 38, 26},
                        new String[] {"Live Ticker", "Animated GIF", "Jiggle Reorder"});
            }
            if (title.contains("Settings") || title.contains("Phone")) {
                return new DetailSpec(icon, color, title, desc, new SubTile[] {
                        new SubTile(Icon.GEAR, 0xFFFFA45C, "2-Column UI"),
                        new SubTile(Icon.WALL, 0xFF60A5FA, "Live Backdrop"),
                        new SubTile(Icon.GRID9, 0xFF38BDF8, "16:9 Banner Grid"),
                        new SubTile(Icon.LUMIERE_STAR, 0xFFFF8A3D, "Clear Logos"),
                        new SubTile(Icon.PHONE, 0xFF34D399, "6-Step Setup"),
                        new SubTile(Icon.APPS, 0xFFA78BFA, "Tidied Groups"),
                        new SubTile(Icon.SLIDERS, 0xFFF472B6, "Search Settings"),
                        new SubTile(Icon.SUN, 0xFFFFC078, "Full Backup")
                }, "Settings", new String[] {"Setup Wizard", "Tidied Groups", "Backup & QR"},
                        "Zero Typing", "Initial Setup & Phone QR",
                        "Initial Setup Wizard", "Auto-opens on install or update with Phone QR for TMDB, Collections & M3U, connected apps, and live Theme preview.",
                        "All-in-One", "Setup without Settings", "Setup", new int[] {22, 30, 38, 28, 34},
                        new String[] {"6-Step Wizard", "Collections QR", "Tidied Settings"});
            }
            // Page 0: "Lumiere Identity & Glass"
            return new DetailSpec(icon, color, title, desc, new SubTile[] {
                    new SubTile(Icon.LUMIERE_STAR, 0xFFD8B66A, "Minimal Icon"),
                    new SubTile(Icon.WALL, 0xFFF3EBDD, "16:9 TV Banner"),
                    new SubTile(Icon.SUN, 0xFFD9FF6B, "Ember · Veil"),
                    new SubTile(Icon.MOON, 0xFF5EF0C2, "Aurora · Haze"),
                    new SubTile(Icon.SLIDERS, 0xFFD8B66A, "Champagne Intro"),
                    new SubTile(Icon.APPS, 0xFFFF8FB1, "Glacier · Bloom"),
                    new SubTile(Icon.GEAR, 0xFFF2C94C, "Lumiere Pill Toasts"),
                    new SubTile(Icon.BELL, 0xFFD8B66A, "New Year 2027")
            }, "Glass Layers", new String[] {"Refraction", "Specular Rim", "Clear \u2194 Tinted"},
                    "8 Themes", "Ember to Gilded",
                    "New Identity", "Restart your TV to see the Midnight Black & Champagne Gold welcome intro, or try the Liquid Glass Picture Chooser.",
                    "60 FPS", "Minimal Lumiere mark", "Glass Depth", new int[] {16, 26, 38, 28, 20},
                    new String[] {"Liquid Glass", "Auto Accent", "Special Days"});
        }

        private void closeDetailPage() {
            detailWrap.setVisibility(View.GONE);
            mosaicWrap.setVisibility(View.VISIBLE);
            if (lastMosaicFocus != null) lastMosaicFocus.post(lastMosaicFocus::requestFocus);
        }

        private static final int LIGHT_CARD = 0xAAFFFFFF;
        private static final int LIGHT_CARD_ALT = 0x8CF4F7FC;
        private static final int LIGHT_TEXT = 0xFF181B22;
        private static final int LIGHT_SUB = 0xFF5A6170;

        private android.graphics.drawable.Drawable lightGlassTile(View host, int bg, int stroke) {
            boolean isLight = (bg == LIGHT_CARD || bg == LIGHT_CARD_ALT || (bg >>> 24) >= 0x88 && (bg & 0x00FFFFFF) == 0x00FFFFFF);
            if (!isLight && bg != LIGHT_CARD && bg != LIGHT_CARD_ALT) {
                return V.shape(bg, 15, stroke);
            }
            // Translucent Light Liquid Glass: top-left bright specular sheen -> softer frosted lower edge + crisp white rim
            GradientDrawable glass = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {0xCCFFFFFF, 0x8CFFFFFF, 0xB3F4F7FC});
            glass.setCornerRadius(V.dpf(15));
            glass.setStroke(Math.max(1, V.dp(1.25f)), 0xEBFFFFFF);
            return glass;
        }

        private FrameLayout bentoStaticTile(int fill, int stroke) {
            final FrameLayout box = new FrameLayout(act);
            box.setFocusable(false);
            box.setFocusableInTouchMode(false);
            box.setClipToOutline(true);
            box.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), V.dpf(15));
                }
            });
            boolean isLight = (fill >>> 24) < 0x80;
            int bg = isLight ? LIGHT_CARD : fill;
            int st = isLight ? 0xCCFFFFFF : stroke;
            box.setBackground(lightGlassTile(box, bg, st));
            return box;
        }

        private FrameLayout bentoTile(int fill, int stroke) {
            final FrameLayout box = new FrameLayout(act);
            box.setFocusable(true);
            box.setFocusableInTouchMode(true);
            box.setClipToOutline(true);
            box.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), V.dpf(15));
                }
            });
            boolean isLight = (fill >>> 24) < 0x80;
            int bg = isLight ? LIGHT_CARD : fill;
            int st = isLight ? 0xCCFFFFFF : stroke;
            final android.graphics.drawable.Drawable idle = lightGlassTile(box, bg, st);
            final GradientDrawable foc = V.shape(isLight ? 0xFFFFFFFF : U.mix(bg, 0xFFFFFFFF, 0.14f), 15,
                    isLight ? V.cinemaAccent() : V.FOCUS);
            foc.setStroke(Math.max(2, V.dp(1.8f)), isLight ? V.cinemaAccent() : V.FOCUS);
            box.setBackground(idle);
            box.setOnFocusChangeListener((v, has) -> {
                box.setBackground(has ? foc : idle);
                V.focusShadow(box, has);
                box.animate().scaleX(has ? 1.03f : 1f).scaleY(has ? 1.03f : 1f)
                        .setDuration(V.FOCUS_MS).setInterpolator(V.EASE_OUT).start();
            });
            return box;
        }

        private View bentoNextTile(int accent, String labelText, Runnable onClick) {
            final FrameLayout box = new FrameLayout(act);
            box.setFocusable(true);
            box.setFocusableInTouchMode(true);
            box.setClipToOutline(true);
            box.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), V.dpf(15));
                }
            });
            final GradientDrawable idle = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {U.mix(accent, 0xFFFF9F43, 0.35f), U.mix(accent, 0xFFD9480F, 0.60f)});
            idle.setCornerRadius(V.dpf(15));
            final GradientDrawable foc = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {U.mix(accent, 0xFFFFFFFF, 0.15f), U.mix(accent, 0xFFD9480F, 0.45f)});
            foc.setCornerRadius(V.dpf(15));
            foc.setStroke(Math.max(2, V.dp(2.0f)), 0xFFFFFFFF);
            box.setBackground(idle);

            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            TextView arrow = V.text(act, "\u2192", 18f, 800, 0xFFFFFFFF);
            arrow.setGravity(Gravity.CENTER);
            col.addView(arrow, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
            TextView label = V.text(act, labelText.replace("\u203a", "").trim(), 11f, 800, 0xFFFFFFFF);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
            lp.topMargin = V.dp(4);
            col.addView(label, lp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

            box.setOnFocusChangeListener((v, has) -> {
                box.setBackground(has ? foc : idle);
                V.focusShadow(box, has);
                box.animate().scaleX(has ? 1.03f : 1f).scaleY(has ? 1.03f : 1f)
                        .setDuration(V.FOCUS_MS).setInterpolator(V.EASE_OUT).start();
            });
            box.setOnClickListener(v -> onClick.run());
            return box;
        }

        private View bentoIconTile(int iconType, int color, String label, String desc) {
            FrameLayout box = bentoTile(0x16FFFFFF, 0x22FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(8), V.dp(8), V.dp(8), V.dp(8));
            Icon ic = new Icon(act, iconType);
            ic.setColor(U.mix(color, 0xFF181B22, 0.10f));
            col.addView(ic, new LinearLayout.LayoutParams(V.dp(36), V.dp(36)));
            TextView tv = V.text(act, label, 9.3f, 700, LIGHT_TEXT);
            tv.setGravity(Gravity.CENTER);
            tv.setMaxLines(2);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            tp.topMargin = V.dp(7);
            col.addView(tv, tp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            box.setOnClickListener(v -> openDetailPage(box, iconType, color, label, desc));
            return box;
        }

        private View bentoHeroTile(int accent) {
            FrameLayout box = bentoTile(0xFFDD5E18, 0x44FFFFFF);
            GradientDrawable heroBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {U.mix(accent, 0xFFFF9F43, 0.55f), U.mix(accent, 0xFFD9480F, 0.72f)});
            heroBg.setCornerRadius(V.dpf(15));
            box.setBackground(heroBg);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            TextView sub = V.caps(act, "LUMIERE TV \u00b7 V" + RELEASE, 9.5f, 0xE6FFFFFF);
            sub.setLetterSpacing(0.22f);
            sub.setGravity(Gravity.CENTER);
            col.addView(sub, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
            TextView main = V.text(act, Tr.s(R.string.set_backup_whats_new), 28f, 800, 0xFFFFFFFF);
            main.setLetterSpacing(-0.03f);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
            mp.topMargin = V.dp(3);
            col.addView(main, mp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            box.setOnClickListener(v -> openDetailPage(box, Icon.LUMIERE_STAR, accent,
                    "Lumiere TV v" + RELEASE,
                    "Select any tile in the Bento overview to explore its full details, or press Continue to return Home."));
            return box;
        }

        private View bentoStarryTile() {
            FrameLayout box = bentoTile(0xFF0B0D12, 0x28FFFFFF);
            View sweep = new View(act) {
                private final Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas c) {
                    int w = getWidth(), h = getHeight();
                    sp.setShader(new android.graphics.RadialGradient(w * 0.5f, h * 0.44f, h * 0.65f,
                            new int[] {0x44242A36, 0x000B0D12}, null, android.graphics.Shader.TileMode.CLAMP));
                    c.drawRect(0, 0, w, h, sp);
                    sp.setShader(new android.graphics.RadialGradient(w * 0.5f, h * 0.44f, h * 0.45f,
                            new int[] {0x4CD8B66A, 0x00000000}, null, android.graphics.Shader.TileMode.CLAMP));
                    c.drawRect(0, 0, w, h, sp);
                    sp.setShader(null);
                }
            };
            box.addView(sweep, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            Icon star = new Icon(act, Icon.LUMIERE_STAR);
            star.setColor(0xFFF3EBDD);
            box.addView(star, U.flp(V.dp(32), V.dp(32), Gravity.CENTER, 0, 0, 0, 10));
            TextView tv = V.text(act, "New Icon & Boot Intro", 9.5f, 700, 0xFFF3EBDD);
            tv.setGravity(Gravity.CENTER);
            box.addView(tv, U.flp(U.MATCH, U.WRAP, Gravity.BOTTOM, 6, 0, 6, 9));
            box.setOnClickListener(v -> openDetailPage(box, Icon.LUMIERE_STAR, 0xFFD8B66A,
                    "Lumiere Identity & Glass",
                    "Midnight Black & Champagne Gold star icon & SemiBold 16:9 banner, timeless Ivory/Gold welcome intro, Liquid Glass, and 8 live themes."));
            return box;
        }

        private View bentoTogglesTile() {
            FrameLayout box = bentoTile(0x16FFFFFF, 0x22FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(9), V.dp(10), V.dp(9), V.dp(8));
            String[] labs = {"Wi-Fi", "Evening", "Sleep"};
            for (int i = 0; i < 3; i++) {
                LinearLayout r = U.row(act);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(V.dp(6), V.dp(3), V.dp(6), V.dp(3));
                r.setBackground(V.shape(0xFFE8EBF1, 7, 0));
                TextView t = V.text(act, labs[i], 7.5f, 600, LIGHT_TEXT);
                r.addView(t, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
                View sw = new View(act);
                sw.setBackground(V.shape(i == 0 ? 0xFF10B981 : 0xFFC5CBD4, 99, 0));
                r.addView(sw, new LinearLayout.LayoutParams(V.dp(14), V.dp(8)));
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
                if (i > 0) rp.topMargin = V.dp(3.5f);
                col.addView(r, rp);
            }
            TextView cap = V.text(act, "Control Center", 9f, 700, LIGHT_TEXT);
            cap.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            cp.topMargin = V.dp(6);
            col.addView(cap, cp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            box.setOnClickListener(v -> openDetailPage(box, Icon.SLIDERS, 0xFF34D399,
                    "Control Center & Edit Mode",
                    "Tap Edit to move tiles with D-pad, hold OK to resize (1\u00d71, 2\u00d71, 2\u00d72) or hide, and quick-access Display & Accessibility."));
            return box;
        }

        private View bentoRamTile() {
            FrameLayout box = bentoTile(0x16FFFFFF, 0x22FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(10), V.dp(10), V.dp(10), V.dp(8));
            LinearLayout bars = U.row(act);
            bars.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            int[] hs = {18, 28, 36, 24, 32};
            for (int i = 0; i < 5; i++) {
                View b = new View(act);
                b.setBackground(V.shape(i == 2 ? 0xFF10B981 : 0xFFD0D5DE, 3, 0));
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(V.dp(8), V.dp(hs[i]));
                if (i > 0) bp.leftMargin = V.dp(4);
                bars.addView(b, bp);
            }
            col.addView(bars, new LinearLayout.LayoutParams(U.MATCH, V.dp(42)));
            TextView cap = V.text(act, "Live RAM & Speed", 9f, 700, LIGHT_TEXT);
            cap.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            cp.topMargin = V.dp(8);
            col.addView(cap, cp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            box.setOnClickListener(v -> openDetailPage(box, Icon.APPS, 0xFF34D399,
                    "Live RAM & Low-End TV Speed",
                    "Real-time 1s RAM HUD, zero-ANR MemStats, RGB565 fast poster decoding, and full Liquid Glass on 1.5\u20132 GB RAM TVs."));
            return box;
        }

        private View bentoNavPillsTile() {
            FrameLayout box = bentoTile(0x16FFFFFF, 0x22FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(10), V.dp(8), V.dp(10), V.dp(8));
            String[] items = {"Look & feel", "Home", "Feeds", "Backup"};
            for (int i = 0; i < 4; i++) {
                TextView p = V.text(act, items[i], 7.4f, 700, 0xFFFFFFFF);
                p.setGravity(Gravity.CENTER);
                p.setPadding(0, V.dp(2.5f), 0, V.dp(2.5f));
                p.setBackground(V.shape(i == 0 ? 0xFF9A3412 : 0xFF5D331B, 99, 0));
                LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
                if (i > 0) pp.topMargin = V.dp(3);
                col.addView(p, pp);
            }
            TextView cap = V.text(act, "Redesigned Settings", 8.8f, 700, LIGHT_TEXT);
            cap.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            cp.topMargin = V.dp(8);
            col.addView(cap, cp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            box.setOnClickListener(v -> openDetailPage(box, Icon.GEAR, 0xFFFFA45C,
                    "Redesigned 2-Column Settings",
                    "Clean Appearance and Content & System categories with live Home backdrop behind Settings, Search settings, and in-app Changelog."));
            return box;
        }

        private View bentoBannerGridTile() {
            FrameLayout box = bentoTile(0xFF141B29, 0x26FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(10), V.dp(10), V.dp(10), V.dp(8));
            LinearLayout row = U.row(act);
            int[][] cols = {{0xFF38608C, 0xFF1A2942}, {0xFF7A355C, 0xFF2C1628}};
            String[] names = {"DUNE", "ROCKY"};
            for (int i = 0; i < 2; i++) {
                FrameLayout c = new FrameLayout(act);
                GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, cols[i]);
                gd.setCornerRadius(V.dpf(8));
                gd.setStroke(V.dp(1), i == 0 ? 0xDDFFFFFF : 0x44FFFFFF);
                c.setBackground(gd);
                TextView t = V.text(act, names[i], 8.5f, 800, 0xFFFFFFFF);
                c.addView(t, U.flp(U.WRAP, U.WRAP, Gravity.BOTTOM | Gravity.START, 7, 0, 0, 5));
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, V.dp(48), 1f);
                if (i > 0) cp.leftMargin = V.dp(6);
                row.addView(c, cp);
            }
            col.addView(row, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
            TextView cap = V.text(act, "16:9 Banner Grid & Logos", 9.5f, 700, V.TEXT);
            cap.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            cp.topMargin = V.dp(8);
            col.addView(cap, cp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            box.setOnClickListener(v -> openDetailPage(box, Icon.GRID9, 0xFF60A5FA,
                    "16:9 Banner Grid & Official Logos",
                    "Landscape 16:9 See-all catalog grids with official TMDB PNG logos, stylized wordmark fallbacks, and trapped D-pad navigation."));
            return box;
        }

        private View bentoSportsTile() {
            FrameLayout box = bentoTile(0xFF0B2E1B, 0x334ADE80);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(10), V.dp(10), V.dp(10), V.dp(8));
            TextView live = V.caps(act, "\u25cf LIVE MATCH", 7.8f, 0xFF4ADE80);
            col.addView(live);
            TextView match = V.text(act, "Real Madrid 2 - 1 FCB", 11.5f, 800, 0xFFFFFFFF);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
            mp.topMargin = V.dp(4);
            col.addView(match, mp);
            TextView cap = V.text(act, "Lumiere Sports Hub", 9f, 700, 0xCCFFFFFF);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
            cp.topMargin = V.dp(8);
            col.addView(cap, cp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            box.setOnClickListener(v -> openDetailPage(box, Icon.PLAY, 0xFF4ADE80,
                    "Lumiere Sports Hub & Live Ticker",
                    "Live match ticker on Home, dedicated Football, Cricket, F1, Basketball & MotoGP hub, and direct Nuvio Sports playback."));
            return box;
        }

        private View bentoCollectionsTile() {
            FrameLayout box = bentoTile(0x16FFFFFF, 0x22FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(10), V.dp(10), V.dp(10), V.dp(8));
            Icon ic = new Icon(act, Icon.APPS);
            ic.setColor(0xFF7C3AED);
            col.addView(ic, new LinearLayout.LayoutParams(V.dp(36), V.dp(36)));
            TextView cap = V.text(act, "Nuvio Collections", 9.2f, 700, LIGHT_TEXT);
            cap.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            cp.topMargin = V.dp(7);
            col.addView(cap, cp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            box.setOnClickListener(v -> openDetailPage(box, Icon.APPS, 0xFFA78BFA,
                    "Nuvio Collections",
                    "Import full Nuvio collection profiles, enable or reorder shelves with Hold OK + \u2191\u2193, and browse animated folders."));
            return box;
        }

        private View bentoThemesTile() {
            FrameLayout box = bentoTile(0x16FFFFFF, 0x22FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(8), V.dp(8), V.dp(8), V.dp(8));
            View orb = new View(act) {
                private final Paint op = new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas c) {
                    float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - V.dpf(1);
                    op.setShader(new android.graphics.SweepGradient(cx, cy,
                            new int[] {0xFFFFA45C, 0xFFD9FF6B, 0xFF5EF0C2, 0xFFC9B8FF, 0xFF8FD3FF, 0xFFFF8FB1, 0xFFF2C94C, 0xFFFFA45C}, null));
                    c.drawCircle(cx, cy, r, op);
                    op.setShader(new android.graphics.RadialGradient(cx, cy, r,
                            new int[] {0xCCFFFFFF, 0x22FFFFFF, 0x00000000}, null, android.graphics.Shader.TileMode.CLAMP));
                    c.drawCircle(cx, cy, r, op);
                }
            };
            col.addView(orb, new LinearLayout.LayoutParams(V.dp(40), V.dp(40)));
            TextView cap = V.text(act, "8 Live Themes", 9.2f, 700, LIGHT_TEXT);
            cap.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            cp.topMargin = V.dp(7);
            col.addView(cap, cp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            box.setOnClickListener(v -> openDetailPage(box, Icon.WALL, 0xFF5EF0C2,
                    "8 Live Themes & Finishes",
                    "Switch between Ember, Veil, Aurora, Haze, Glacier, Bloom, Mono, and Gilded with Frost, Basalt, or Liquid Glass finishes."));
            return box;
        }

        private View bentoSliderTile(int accent) {
            FrameLayout box = bentoTile(0x1EFFFFFF, 0x28FFFFFF);
            LinearLayout col = U.col(act);
            col.setGravity(Gravity.CENTER);
            col.setPadding(V.dp(14), V.dp(14), V.dp(14), V.dp(12));
            TextView top = V.text(act, "Clear  \u2194  Tinted", 11f, 800, LIGHT_TEXT);
            col.addView(top);
            FrameLayout track = new FrameLayout(act);
            track.setBackground(V.shape(0xFFD2D7E0, 99, 0));
            View fill = new View(act);
            fill.setBackground(V.shape(accent, 99, 0));
            track.addView(fill, new FrameLayout.LayoutParams(V.dp(74), U.MATCH));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.MATCH, V.dp(8));
            tp.topMargin = V.dp(12);
            col.addView(track, tp);
            TextView cap = V.text(act, "Live Glass Slider", 9.5f, 700, LIGHT_SUB);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
            cp.topMargin = V.dp(12);
            col.addView(cap, cp);
            box.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            box.setOnClickListener(v -> openDetailPage(box, Icon.SLIDERS, accent,
                    "Live Liquid Glass Tint Slider",
                    "Slide smoothly between Clear and Tinted glass in Look & feel with instant live preview without rebuilding Home."));
            return box;
        }

        private TextView pillBtn(String label, final boolean primary, final Runnable click) {
            final TextView b = V.text(act, label, 12.5f, 700, V.TEXT);
            b.setGravity(Gravity.CENTER);
            b.setFocusable(true);
            b.setFocusableInTouchMode(true);
            b.setClickable(true);
            final android.graphics.drawable.Drawable off = Finish.onPicture(b, V.dpf(20), false,
                    V.shape(primary ? 0x26FFFFFF : 0x12FFFFFF, 20, 0x44FFFFFF));
            final android.graphics.drawable.Drawable on = Finish.onPicture(b, V.dpf(20), true,
                    V.cinemaSurface(true, 20));
            b.setBackground(off);
            b.setOnFocusChangeListener((v, has) -> {
                b.setBackground(has ? on : off);
                b.setTextColor(has ? V.TEXT : U.alpha(V.TEXT, primary ? 0.88f : 0.72f));
                V.focusShadow(b, has);
                b.animate().scaleX(has ? 1.03f : 1f).scaleY(has ? 1.03f : 1f)
                        .setDuration(V.FOCUS_MS).setInterpolator(V.EASE_OUT).start();
            });
            b.setOnClickListener(v -> click.run());
            return b;
        }

        void dismiss() {
            if (!open) return;
            open = false;
            restoreSiblings();
            if (onClosed != null) onClosed.run();
            final FrameLayout gone = scrim;
            scrim = null;
            continueBtn = null;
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
            restoreSiblings();
            removeCard();
        }

        private void removeCard() {
            if (scrim != null) {
                ViewGroup parent = (ViewGroup) scrim.getParent();
                if (parent != null) parent.removeView(scrim);
            }
            scrim = null;
            continueBtn = null;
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

    /** Compact top-right update prompt shown after an update before opening the full What's New walkthrough. */
    static final class Prompt {
        private final Activity act;
        private final FrameLayout host;
        private final Runnable onSeeWhatsNew;
        private final Runnable onDismiss;
        private final boolean still;
        private LinearLayout card;
        private TextView seeBtn;
        private boolean open;

        Prompt(Activity act, FrameLayout host, Runnable onSeeWhatsNew, Runnable onDismiss) {
            this.act = act;
            this.host = host;
            this.onSeeWhatsNew = onSeeWhatsNew;
            this.onDismiss = onDismiss;
            this.still = V.reducedMotion(act);
        }

        boolean isOpen() { return open; }

        boolean handleBack() {
            if (!open) return false;
            dismiss(true);
            return true;
        }

        void show() {
            if (open) return;
            Item[] items = items(SettingsActivity.isFireTv(android.os.Build.MANUFACTURER,
                    act.getPackageManager().hasSystemFeature("amazon.hardware.fire_tv")));
            if (items.length == 0) return;
            open = true;
            int accent = V.cinemaAccent();

            final int maxCardH = Math.max(V.dp(320), (host.getHeight() > 0 ? host.getHeight() : V.dp(540)) - V.dp(44));
            card = new LinearLayout(act) {
                @Override protected void onMeasure(int wSpec, int hSpec) {
                    int hMode = MeasureSpec.getMode(hSpec);
                    int hSize = MeasureSpec.getSize(hSpec);
                    int cap = hMode == MeasureSpec.UNSPECIFIED ? maxCardH : Math.min(hSize, maxCardH);
                    super.onMeasure(wSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
                }
            };
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(V.dp(20), V.dp(17), V.dp(20), V.dp(18));
            card.setBackground(Finish.panel(card, V.dpf(22),
                    new Glass.Panel(card, 22f, U.alpha(U.mix(0xFF0A0E17, accent, 0.08f), 0.86f), 232)));
            card.setElevation(V.dpf(18));
            card.setClipChildren(false);
            card.setClipToPadding(false);

            LinearLayout topRow = U.row(act);
            topRow.setGravity(Gravity.CENTER_VERTICAL);
            Icon star = new Icon(act, Icon.LUMIERE_STAR);
            star.setColor(accent);
            star.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(V.dp(12), V.dp(12));
            sp.rightMargin = V.dp(6);
            topRow.addView(star, sp);
            TextView eyebrow = V.caps(act, "Lumiere \u00b7 v" + RELEASE, 9.2f, 0xCCFFFFFF);
            eyebrow.setLetterSpacing(0.20f);
            topRow.addView(eyebrow);
            card.addView(topRow);

            TextView headline = V.text(act, "New in this update", 18f, 800, V.TEXT);
            headline.setLetterSpacing(-0.02f);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            hp.topMargin = V.dp(8);
            card.addView(headline, hp);

            TextView sub = V.text(act, items.length + " highlights ready to preview.", 11.5f, 400, U.alpha(V.TEXT, 0.72f));
            LinearLayout.LayoutParams subP = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            subP.topMargin = V.dp(4);
            card.addView(sub, subP);

            LinearLayout btns = U.row(act);
            btns.setClipChildren(false);
            btns.setClipToPadding(false);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            bp.topMargin = V.dp(15);

            seeBtn = promptBtn("Take a tour", true, () -> {
                dismiss(false);
                if (onSeeWhatsNew != null) onSeeWhatsNew.run();
            });
            TextView laterBtn = promptBtn("Dismiss", false, () -> dismiss(true));

            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, V.dp(35), 1.1f);
            lp1.rightMargin = V.dp(8);
            btns.addView(seeBtn, lp1);
            btns.addView(laterBtn, new LinearLayout.LayoutParams(0, V.dp(35), 0.9f));
            card.addView(btns, bp);

            FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(V.dp(326), U.WRAP, Gravity.TOP | Gravity.END);
            fp.topMargin = V.dp(68);
            fp.rightMargin = V.px(V.edge(act));
            host.addView(card, fp);

            if (!still) {
                card.setAlpha(0f);
                card.setTranslationY(-V.dpf(10));
                card.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(V.EASE_OUT).start();
            }
            card.postDelayed(() -> { if (seeBtn != null) seeBtn.requestFocus(); }, 150);
        }

        private TextView promptBtn(String label, boolean primary, Runnable onClick) {
            final TextView b = V.text(act, label, 11.5f, 700, V.TEXT);
            b.setGravity(Gravity.CENTER);
            b.setSingleLine(true);
            b.setFocusable(true);
            b.setFocusableInTouchMode(true);
            final android.graphics.drawable.Drawable idleBg = Finish.onPicture(b, V.dpf(18), false,
                    V.shape(primary ? 0x26FFFFFF : 0x16FFFFFF, 18, 0x2EFFFFFF));
            final android.graphics.drawable.Drawable focBg = Finish.onPicture(b, V.dpf(18), true,
                    V.cinemaSurface(true, 18));
            b.setBackground(idleBg);
            b.setOnFocusChangeListener((v, has) -> {
                b.setBackground(has ? focBg : idleBg);
                b.setTextColor(has ? 0xFFFFFFFF : U.alpha(V.TEXT, 0.85f));
                V.focusShadow(b, has);
                b.animate().scaleX(has ? 1.03f : 1f).scaleY(has ? 1.03f : 1f)
                        .setDuration(still ? 0 : V.FOCUS_MS).setInterpolator(V.EASE_OUT).start();
            });
            b.setOnClickListener(v -> onClick.run());
            return b;
        }

        void dismiss(boolean notify) {
            if (!open) return;
            open = false;
            final LinearLayout gone = card;
            card = null;
            seeBtn = null;
            if (notify && onDismiss != null) onDismiss.run();
            if (gone == null) return;
            if (still) {
                host.removeView(gone);
            } else {
                gone.animate().alpha(0f).translationY(-V.dpf(8)).setDuration(150).setInterpolator(V.EASE_OUT)
                        .withEndAction(() -> host.removeView(gone)).start();
            }
        }

        void discard() {
            if (!open) return;
            open = false;
            if (card != null) host.removeView(card);
            card = null;
            seeBtn = null;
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
        private final java.util.Map<Integer, Icon> icons = new java.util.HashMap<>();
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

            if (step == 0) drawLiquidGlassPreview(c, w, h, dp, t, wave);
            else if (step == 1) drawControlCenterPreview(c, w, h, dp, t, wave);
            else if (step == 2) drawSportsHubPreview(c, w, h, dp, t, wave);
            else if (step == 3) drawNuvioCollectionsPreview(c, w, h, dp, t, wave);
            else if (step == 4) drawNotificationsPreview(c, w, h, dp, t, wave);
            else if (step == 5) drawGridAndSettingsPreview(c, w, h, dp, t, wave);
            else if (step == 6) drawPhoneSetupPreview(c, w, h, dp, t, wave);
            else drawWelcomeFestivalsPreview(c, w, h, dp, t, wave);
        }

        private void drawIcon(Canvas c, int type, float cx, float cy, float size, int color) {
            Icon ic = icons.get(type);
            if (ic == null) {
                ic = new Icon(getContext(), type);
                icons.put(type, ic);
            }
            int s = Math.max(1, Math.round(size));
            ic.layout(0, 0, s, s);
            ic.setColor(color);
            c.save();
            c.translate(cx - s / 2f, cy - s / 2f);
            ic.draw(c);
            c.restore();
        }

        private void txt(Canvas c, String s, float x, float y, float szDp, int color, boolean bold, float dp) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            paint.setTextSize(szDp * dp);
            paint.setTypeface(V.font(getContext(), bold ? 700 : 500));
            c.drawText(s, x, y, paint);
        }

        private void drawCinemaBackdrop(Canvas c, int w, int h, float dp, float wave) {
            android.graphics.Bitmap bg = Glass.soft();
            if (bg == null || bg.isRecycled()) bg = Glass.latestBlurred();
            if (bg != null && !bg.isRecycled()) {
                paint.setStyle(Paint.Style.FILL);
                paint.setShader(null);
                paint.setColor(0xFFFFFFFF);
                rf.set(0, 0, w, h);
                c.drawBitmap(bg, null, rf, paint);
                paint.setColor(0x36080B12);
                c.drawRect(0, 0, w, h, paint);
                return;
            }
            // Fallback warm cinema wallpaper behind Lumiere's Liquid Glass panels
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new android.graphics.LinearGradient(
                    0, 0, w, h,
                    new int[] {0xFF3A2516, 0xFF1E171D, 0xFF141822},
                    new float[] {0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(new android.graphics.RadialGradient(
                    w * (0.30f + 0.12f * wave), h * 0.25f, h * 0.70f,
                    new int[] {0x66D97724, 0x22B45309, 0x00000000},
                    new float[] {0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        }

        private void drawGlassPanel(Canvas c, float x, float y, float w, float h, float r, float dp, int fill, int stroke) {
            rf.set(x, y, x + w, y + h);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fill);
            c.drawRoundRect(rf, r, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.05f * dp);
            paint.setColor(stroke);
            c.drawRoundRect(rf, r, r, paint);
        }

        private void drawFocusShadow(Canvas c, float x, float y, float w, float h, float r, float dp) {
            paint.setStyle(Paint.Style.FILL);
            for (int i = 3; i >= 1; i--) {
                float exp = i * 3.2f * dp;
                rf.set(x - exp * 0.5f, y + i * 1.4f * dp, x + w + exp * 0.5f, y + h + exp);
                paint.setColor(U.alpha(0xFF000000, 0.16f * (4 - i) / 3f));
                c.drawRoundRect(rf, r + exp * 0.35f, r + exp * 0.35f, paint);
            }
        }

        private void drawLiquidPanel(Canvas c, float x, float y, float w, float h, float r, float dp, int fill, boolean focused) {
            if (focused) drawFocusShadow(c, x, y, w, h, r, dp);
            rf.set(x, y, x + w, y + h);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fill);
            c.drawRoundRect(rf, r, r, paint);
            if (focused) {
                paint.setShader(new android.graphics.LinearGradient(x, y, x, y + h,
                        new int[] {0x1AFFFFFF, 0x04FFFFFF}, null, android.graphics.Shader.TileMode.CLAMP));
                paint.setColor(0xFFFFFFFF);
                c.drawRoundRect(rf, r, r, paint);
                paint.setShader(null);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth((focused ? 1.15f : 0.85f) * dp);
            paint.setShader(new android.graphics.LinearGradient(x, y, x + w, y + h,
                    focused ? new int[] {0xE8FFFFFF, 0x68FFFFFF, 0x48FFFFFF, 0xB0FFFFFF}
                            : new int[] {0x48FFFFFF, 0x14FFFFFF, 0x10FFFFFF, 0x38FFFFFF},
                    new float[] {0f, 0.35f, 0.65f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            paint.setColor(0xFFFFFFFF);
            c.drawRoundRect(rf, r, r, paint);
            paint.setShader(null);
        }

        private void drawHomeTopBar(Canvas c, int w, float dp, boolean bellFocused) {
            float topY = 12 * dp, pillH = 21 * dp;
            // Left: [12:36 AM | ☾ 8°]  ✦ Lumiere Sports
            drawLiquidPanel(c, 16 * dp, topY, 76 * dp, pillH, 10.5f * dp, dp, 0x88141820, false);
            txt(c, "12:36 AM", 23 * dp, topY + 13.5f * dp, 7.2f, 0xF0FFFFFF, true, dp);
            drawIcon(c, Icon.MOON, 64 * dp, topY + 10.5f * dp, 8.5f * dp, 0xE6FFFFFF);
            txt(c, "8\u00b0", 72 * dp, topY + 13.5f * dp, 7.2f, 0xE6FFFFFF, true, dp);

            drawIcon(c, Icon.LUMIERE_STAR, 104 * dp, topY + 10.5f * dp, 9.5f * dp, 0xFF34D399);
            txt(c, "Lumiere Sports", 113 * dp, topY + 13.5f * dp, 7.5f, 0xE6FFFFFF, true, dp);

            // Right: [🔔]  [🔍  🎛  M]
            float rightEnd = w - 16 * dp;
            float capW = 60 * dp, capX = rightEnd - capW;
            float bellX = capX - 6 * dp - pillH;
            drawLiquidPanel(c, bellX, topY, pillH, pillH, pillH / 2f, dp, 0x88141820, bellFocused);
            drawIcon(c, Icon.BELL, bellX + pillH / 2f, topY + pillH / 2f, 10f * dp, 0xF0FFFFFF);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFEF4444);
            c.drawCircle(bellX + pillH - 4.5f * dp, topY + 4.5f * dp, 2.1f * dp, paint);

            drawLiquidPanel(c, capX, topY, capW, pillH, pillH / 2f, dp, 0x88141820, false);
            drawIcon(c, Icon.SEARCH, capX + 12 * dp, topY + pillH / 2f, 9.5f * dp, 0xE6FFFFFF);
            drawIcon(c, Icon.SLIDERS, capX + 30 * dp, topY + pillH / 2f, 9.5f * dp, 0xE6FFFFFF);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFD96B43);
            c.drawCircle(capX + 49 * dp, topY + pillH / 2f, 7.2f * dp, paint);
            txt(c, "M", capX + 45.8f * dp, topY + 13.5f * dp, 7f, 0xFFFFFFFF, true, dp);
        }

        private void drawLiquidGlassPreview(Canvas c, int w, int h, float dp, float t, float wave) {
            drawCinemaBackdrop(c, w, h, dp, wave);
            drawHomeTopBar(c, w, dp, false);

            // Mini hero + Cinema Dock at bottom (exact Lumiere Home layout)
            txt(c, "TRENDING THIS WEEK", 20 * dp, 64 * dp, 6.2f, 0xB8FFFFFF, true, dp);
            txt(c, "I PLAY ROCKY", 20 * dp, 84 * dp, 15.5f, 0xFFFFFFFF, true, dp);
            txt(c, "Film \u00b7 2026 \u00b7 \u2605 8.2 \u00b7 Drama", 20 * dp, 97 * dp, 6.8f, 0xCCFFFFFF, false, dp);
            drawLiquidPanel(c, 20 * dp, 106 * dp, 56 * dp, 17 * dp, 8.5f * dp, dp, 0x77141820, false);
            drawIcon(c, Icon.INFO, 30 * dp, 114.5f * dp, 8f * dp, 0xE6FFFFFF);
            txt(c, "More info", 38 * dp, 117 * dp, 6.5f, 0xE6FFFFFF, true, dp);

            // Cinema Dock at bottom (matches real Lumiere Home dock)
            float dockW = 248 * dp, dockH = 34 * dp, dockX = (w - dockW) / 2f, dockY = h - 46 * dp;
            drawLiquidPanel(c, dockX, dockY, dockW, dockH, 17 * dp, dp, 0x66141820, false);
            int[] appCols = {0xFF261E47, 0xFF1B202C, 0xFFF3F4F6, 0xFF3E4552, 0xFFF9FAFB};
            for (int i = 0; i < 5; i++) {
                float ax = dockX + 10 * dp + i * 33 * dp;
                drawLiquidPanel(c, ax, dockY + 5 * dp, 28 * dp, 24 * dp, 12 * dp, dp, appCols[i], i == 1);
                if (i == 0) txt(c, "nuvio", ax + 5.5f * dp, dockY + 19 * dp, 6.2f, 0xFFE0E7FF, true, dp);
                if (i == 1) {
                    drawIcon(c, Icon.LUMIERE_STAR, ax + 7.5f * dp, dockY + 17 * dp, 7f * dp, accent);
                    txt(c, "lumiere", ax + 11.5f * dp, dockY + 19 * dp, 5.2f, 0xFFFFFFFF, true, dp);
                }
                if (i == 2) drawIcon(c, Icon.PLAY, ax + 14 * dp, dockY + 17 * dp, 9f * dp, 0xFF16A34A);
                if (i == 3) drawIcon(c, Icon.GEAR, ax + 14 * dp, dockY + 17 * dp, 11f * dp, 0xE6FFFFFF);
                if (i == 4) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xFFEF4444);
                    rf.set(ax + 8.5f * dp, dockY + 12.5f * dp, ax + 19.5f * dp, dockY + 21.5f * dp);
                    c.drawRoundRect(rf, 2.5f * dp, 2.5f * dp, paint);
                }
            }
            // Live TV circle + All Apps circle
            drawLiquidPanel(c, dockX + 178 * dp, dockY + 5 * dp, 24 * dp, 24 * dp, 12 * dp, dp, 0xCC7F1D1D, false);
            txt(c, "TV", dockX + 185 * dp, dockY + 20 * dp, 7f, 0xFFFFFFFF, true, dp);
            drawLiquidPanel(c, dockX + 208 * dp, dockY + 5 * dp, 24 * dp, 24 * dp, 12 * dp, dp, 0x33FFFFFF, false);
            drawIcon(c, Icon.GRID9, dockX + 220 * dp, dockY + 17 * dp, 10f * dp, 0xFFFFFFFF);

            // Floating Update Prompt + Look & feel Liquid Glass preview on right
            float px = 198 * dp, py = 44 * dp, pw = w - px - 16 * dp, ph = 64 * dp;
            drawLiquidPanel(c, px, py, pw, ph, 14 * dp, dp, 0x55181C24, false);
            drawIcon(c, Icon.LUMIERE_STAR, px + 14 * dp, py + 14 * dp, 7.5f * dp, accent);
            txt(c, "LUMIERE \u00b7 V1.6.0", px + 22 * dp, py + 16.2f * dp, 5.6f, 0xCCFFFFFF, true, dp);
            txt(c, "New in this update", px + 11 * dp, py + 31 * dp, 9.5f, 0xFFFFFFFF, true, dp);
            drawLiquidPanel(c, px + 11 * dp, py + 40 * dp, (pw - 28 * dp) * 0.55f, 16 * dp, 8 * dp, dp, 0x30FFFFFF, true);
            txt(c, "Take a tour", px + 22 * dp, py + 50.5f * dp, 6.2f, 0xFFFFFFFF, true, dp);
            drawLiquidPanel(c, px + 16 * dp + (pw - 28 * dp) * 0.55f, py + 40 * dp, (pw - 28 * dp) * 0.45f, 16 * dp, 8 * dp, dp, 0x18FFFFFF, false);
            txt(c, "Dismiss", px + 28 * dp + (pw - 28 * dp) * 0.55f, py + 50.5f * dp, 6.2f, 0xCCFFFFFF, true, dp);

            // Live Clear <-> Tinted slider below it
            float cx = 198 * dp, cy = 114 * dp, cw = w - cx - 16 * dp, ch = 50 * dp;
            float lift = 1f + 0.02f * wave;
            c.save();
            c.scale(lift, lift, cx + cw / 2f, cy + ch / 2f);
            drawLiquidPanel(c, cx, cy, cw, ch, 14 * dp, dp, U.alpha(0xFF181C24, 0.30f + 0.32f * wave), true);
            txt(c, "Finish \u00b7 Liquid Glass", cx + 11 * dp, cy + 16 * dp, 7.4f, 0xFFFFFFFF, true, dp);
            txt(c, "Clear", cx + 11 * dp, cy + 29 * dp, 6.2f, 0xAAFFFFFF, false, dp);
            txt(c, "Tinted", cx + cw - 30 * dp, cy + 29 * dp, 6.2f, 0xAAFFFFFF, false, dp);
            float trX = cx + 11 * dp, trW = cw - 22 * dp, trY = cy + 37 * dp;
            rf.set(trX, trY, trX + trW, trY + 3.8f * dp);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x33FFFFFF);
            c.drawRoundRect(rf, 2 * dp, 2 * dp, paint);
            float knobX = trX + trW * (0.20f + 0.62f * wave);
            rf.set(trX, trY, knobX, trY + 3.8f * dp);
            paint.setColor(accent);
            c.drawRoundRect(rf, 2 * dp, 2 * dp, paint);
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(knobX, trY + 1.9f * dp, 4.5f * dp, paint);
            c.restore();
        }

        private void drawControlCenterPreview(Canvas c, int w, int h, float dp, float t, float wave) {
            drawCinemaBackdrop(c, w, h, dp, wave);
            // Dimmed Home top-right icons & dock behind Control Center (exact match to real Control Center)
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x44000000);
            c.drawRect(0, 0, w, h, paint);

            // Faint dock at bottom-left behind Control Center
            float dockY = h - 42 * dp;
            drawLiquidPanel(c, 48 * dp, dockY, 174 * dp, 28 * dp, 14 * dp, dp, 0x33141820, false);
            drawLiquidPanel(c, 130 * dp, dockY + 4 * dp, 20 * dp, 20 * dp, 10 * dp, dp, 0x447F1D1D, false);
            txt(c, "TV", 136 * dp, dockY + 16.5f * dp, 5.8f, 0x88FFFFFF, true, dp);
            drawLiquidPanel(c, 155 * dp, dockY + 4 * dp, 20 * dp, 20 * dp, 10 * dp, dp, 0x22FFFFFF, false);
            drawIcon(c, Icon.GRID9, 165 * dp, dockY + 14 * dp, 8f * dp, 0x66FFFFFF);

            // Right-aligned Bento Control Center (exact proportions of media_1798628649216_99abc659.jpg)
            float sx = w - 216 * dp, sy = 16 * dp;
            float gap = 7 * dp;
            float colW = 94 * dp;
            float tileH = 34 * dp;
            float bigH = tileH * 2 + gap; // 75dp
            boolean focTurnOff = wave < 0.65f;

            // Top-left 2x2: Turn off (chunky rounded square with warm frosted glass)
            drawLiquidPanel(c, sx, sy, colW, bigH, 19 * dp, dp, 0x723A2416, focTurnOff);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.4f * dp);
            paint.setColor(0xF2FFFFFF);
            float pCx = sx + colW / 2f, pCy = sy + 27 * dp;
            rf.set(pCx - 10 * dp, pCy - 10 * dp, pCx + 10 * dp, pCy + 10 * dp);
            c.drawArc(rf, -58, 296, false, paint);
            c.drawLine(pCx, pCy - 13 * dp, pCx, pCy - 2 * dp, paint);
            txt(c, "Turn off", pCx - 17 * dp, sy + 56 * dp, 8.8f, 0xFFFFFFFF, true, dp);

            // Below Turn off: Recent · RAM (chunky pill)
            float ramY = sy + bigH + gap;
            drawLiquidPanel(c, sx, ramY, colW, tileH, 17 * dp, dp, 0x682B1C12, false);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x3660A5FA);
            c.drawCircle(sx + 16 * dp, ramY + tileH / 2f, 9 * dp, paint);
            drawIcon(c, Icon.APPS, sx + 16 * dp, ramY + tileH / 2f, 9.5f * dp, 0xFF60A5FA);
            txt(c, "Recent \u00b7 RAM", sx + 29 * dp, ramY + 13.5f * dp, 7.2f, 0xFFFFFFFF, true, dp);
            txt(c, "40% \u00b7 1.2G", sx + 29 * dp, ramY + 22.5f * dp, 6.2f, 0xBBFFFFFF, false, dp);
            rf.set(sx + 29 * dp, ramY + 26 * dp, sx + colW - 10 * dp, ramY + 28.2f * dp);
            paint.setColor(0x28FFFFFF);
            c.drawRoundRect(rf, 1.2f * dp, 1.2f * dp, paint);
            rf.set(sx + 29 * dp, ramY + 26 * dp, sx + 29 * dp + (colW - 39 * dp) * 0.42f, ramY + 28.2f * dp);
            paint.setColor(0xFF34D399);
            c.drawRoundRect(rf, 1.2f * dp, 1.2f * dp, paint);

            // Right stack: Wi-Fi, Evening mode, Sleep timer (chunky pills)
            float rX = sx + colW + gap;
            String[] rTitles = {"Wi-Fi", "Evening mode", "Sleep timer"};
            String[] rSubs = {"Ethernet", "On", "Off"};
            int[] rCols = {0xFF38BDF8, 0xFF34D399, 0xFF2DD4BF};
            for (int i = 0; i < 3; i++) {
                float ry = sy + i * (tileH + gap);
                boolean foc = !focTurnOff && i == 1;
                drawLiquidPanel(c, rX, ry, colW, tileH, 17 * dp, dp, 0x682B1C12, foc);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(U.alpha(rCols[i], 0.26f));
                c.drawCircle(rX + 16 * dp, ry + tileH / 2f, 9 * dp, paint);
                if (i == 0) {
                    // Real Wi-Fi arcs
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.4f * dp);
                    paint.setColor(rCols[0]);
                    float wx = rX + 16 * dp, wy = ry + tileH / 2f + 2.5f * dp;
                    rf.set(wx - 5.5f * dp, wy - 6 * dp, wx + 5.5f * dp, wy + 5 * dp);
                    c.drawArc(rf, 225, 90, false, paint);
                    rf.set(wx - 3.2f * dp, wy - 3.6f * dp, wx + 3.2f * dp, wy + 2.8f * dp);
                    c.drawArc(rf, 225, 90, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                    c.drawCircle(wx, wy + 0.5f * dp, 1.1f * dp, paint);
                } else {
                    drawIcon(c, i == 1 ? Icon.SUN : Icon.MOON, rX + 16 * dp, ry + tileH / 2f, 9.5f * dp, rCols[i]);
                }
                txt(c, rTitles[i], rX + 29 * dp, ry + 14.5f * dp, 7.4f, 0xFFFFFFFF, true, dp);
                txt(c, rSubs[i], rX + 29 * dp, ry + 24.5f * dp, 6.4f, 0xAAFFFFFF, false, dp);
            }

            // Bottom row: 4 large circular mini tiles (⚡, 🖼, ᛒ, ⚙)
            float r4Y = ramY + tileH + gap + 2 * dp;
            float sw = colW * 2 + gap;
            float mr = 18 * dp;
            float mGap = (sw - 4 * (mr * 2)) / 3f;
            for (int i = 0; i < 4; i++) {
                float cx = sx + mr + i * (mr * 2 + mGap);
                float cy = r4Y + mr;
                drawLiquidPanel(c, cx - mr, cy - mr, mr * 2, mr * 2, mr, dp, 0x682B1C12, false);
                if (i == 0) {
                    // Lightning bolt
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xFFFFFFFF);
                    android.graphics.Path bolt = new android.graphics.Path();
                    bolt.moveTo(cx + 1.5f * dp, cy - 6.5f * dp);
                    bolt.lineTo(cx - 4.5f * dp, cy + 0.8f * dp);
                    bolt.lineTo(cx - 0.2f * dp, cy + 0.8f * dp);
                    bolt.lineTo(cx - 1.5f * dp, cy + 6.5f * dp);
                    bolt.lineTo(cx + 4.5f * dp, cy - 0.8f * dp);
                    bolt.lineTo(cx + 0.2f * dp, cy - 0.8f * dp);
                    bolt.close();
                    c.drawPath(bolt, paint);
                } else if (i == 1) {
                    drawIcon(c, Icon.WALL, cx, cy, 12f * dp, 0xFFFFFFFF);
                } else if (i == 2) {
                    // Bluetooth rune
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.4f * dp);
                    paint.setColor(0xFFFFFFFF);
                    android.graphics.Path bt = new android.graphics.Path();
                    bt.moveTo(cx - 3.2f * dp, cy - 3 * dp);
                    bt.lineTo(cx + 3.2f * dp, cy + 2.8f * dp);
                    bt.lineTo(cx, cy + 6 * dp);
                    bt.lineTo(cx, cy - 6 * dp);
                    bt.lineTo(cx + 3.2f * dp, cy - 2.8f * dp);
                    bt.lineTo(cx - 3.2f * dp, cy + 3 * dp);
                    c.drawPath(bt, paint);
                } else {
                    drawIcon(c, Icon.GEAR, cx, cy, 12.5f * dp, 0xFFFFFFFF);
                }
            }
            // Footer: "Turn off" on left + Edit pencil on right
            txt(c, "Turn off", sx + 4 * dp, r4Y + mr * 2 + 16 * dp, 7.6f, 0xE6FFFFFF, true, dp);
            drawLiquidPanel(c, sx + sw - 18 * dp, r4Y + mr * 2 + 5 * dp, 18 * dp, 18 * dp, 9 * dp, dp, 0x55202630, false);
            drawIcon(c, Icon.EDIT, sx + sw - 9 * dp, r4Y + mr * 2 + 14 * dp, 9f * dp, 0xE6FFFFFF);
        }

        private void drawSportsHubPreview(Canvas c, int w, int h, float dp, float t, float wave) {
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new android.graphics.LinearGradient(
                    0, 0, w, h,
                    new int[] {0xFF0A2E1A, 0xFF091B14, 0xFF0A1018},
                    new float[] {0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(new android.graphics.RadialGradient(
                    w * 0.74f, h * 0.35f, h * 0.75f,
                    new int[] {0x4422C55E, 0x1016A34A, 0x00000000},
                    new float[] {0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            // Exact SportsHub top bar: [← Back]  ✦ Lumiere Sports   [Football ▾] [LaLiga ▾]
            float topY = 14 * dp, pillH = 21 * dp;
            drawLiquidPanel(c, 16 * dp, topY, 50 * dp, pillH, 10.5f * dp, dp, 0x4416281E, true);
            txt(c, "\u2190 Back", 23 * dp, topY + 13.5f * dp, 7.6f, 0xFFFFFFFF, true, dp);

            drawIcon(c, Icon.LUMIERE_STAR, 78 * dp, topY + 10.5f * dp, 10f * dp, 0xFF4ADE80);
            txt(c, "Lumiere Sports", 87 * dp, topY + 13.8f * dp, 8.6f, 0xFFFFFFFF, true, dp);

            drawLiquidPanel(c, w - 132 * dp, topY, 56 * dp, pillH, 10.5f * dp, dp, 0x66121A16, false);
            txt(c, "Football \u25be", w - 123 * dp, topY + 13.5f * dp, 7.2f, 0xE6FFFFFF, true, dp);
            drawLiquidPanel(c, w - 70 * dp, topY, 54 * dp, pillH, 10.5f * dp, dp, 0x66121A16, false);
            txt(c, "LaLiga \u25be", w - 60 * dp, topY + 13.5f * dp, 7.2f, 0xE6FFFFFF, true, dp);

            // Match hero block matching SportsHubActivity
            txt(c, "NEXT MATCH", 22 * dp, 62 * dp, 7.2f, 0xFF4ADE80, true, dp);
            drawLiquidPanel(c, 22 * dp, 70 * dp, 20 * dp, 20 * dp, 10 * dp, dp, 0xEEFFFFFF, false);
            txt(c, "RM", 26.2f * dp, 82.8f * dp, 7f, 0xFF11141C, true, dp);
            txt(c, "vs", 48 * dp, 83 * dp, 7.8f, 0xB3FFFFFF, true, dp);
            drawLiquidPanel(c, 62 * dp, 70 * dp, 20 * dp, 20 * dp, 10 * dp, dp, 0xEE1D4ED8, false);
            txt(c, "GET", 65.5f * dp, 82.8f * dp, 6.2f, 0xFFFFFFFF, true, dp);
            drawLiquidPanel(c, 88 * dp, 72 * dp, 38 * dp, 15 * dp, 7.5f * dp, dp, 0x33FFFFFF, false);
            txt(c, "LaLiga", 96 * dp, 82 * dp, 6.5f, 0xE6FFFFFF, true, dp);

            txt(c, "Real Madrid vs Getafe", 22 * dp, 112 * dp, 14.5f, 0xFFFFFFFF, true, dp);
            txt(c, "LaLiga \u00b7 Sun, 3 Jan \u00b7 8:45 PM \u00b7 Santiago Bernab\u00e9u", 22 * dp, 129 * dp, 7.8f, 0xB8FFFFFF, false, dp);

            float pulse = 0.65f + 0.35f * wave;
            drawFocusShadow(c, 22 * dp, 144 * dp, 116 * dp, 24 * dp, 12 * dp, dp);
            drawLiquidPanel(c, 22 * dp, 144 * dp, 116 * dp, 24 * dp, 12 * dp, dp, 0x26FFFFFF, true);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(U.alpha(0xFF4ADE80, pulse));
            c.drawCircle(35 * dp, 156 * dp, 2.8f * dp, paint);
            txt(c, "Open Match in Nuvio", 43 * dp, 159 * dp, 7.6f, 0xFFFFFFFF, true, dp);
        }

        private void drawNuvioCollectionsPreview(Canvas c, int w, int h, float dp, float t, float wave) {
            drawCinemaBackdrop(c, w, h, dp, wave);

            // Exact Nuvio collections modal matching media_1798495028305_5307bee0.jpg
            float sx = 54 * dp, sy = 10 * dp, sw = w - 108 * dp, sh = h - 20 * dp;
            drawLiquidPanel(c, sx, sy, sw, sh, 18 * dp, dp, 0xD21A1612, false);
            txt(c, "Nuvio collections", sx + 16 * dp, sy + 24 * dp, 10.5f, 0xFFFFFFFF, true, dp);

            String[] names = {"Streaming Services", "Spotlight", "Genres"};
            String[] counts = {"22 folders \u00b7 On", "8 folders \u00b7 Off", "25 folders \u00b7 On"};
            boolean reorder = wave > 0.5f;
            for (int i = 0; i < 3; i++) {
                float ry = sy + 35 * dp + i * 33 * dp;
                boolean foc = i == 0;
                drawLiquidPanel(c, sx + 14 * dp, ry, sw - 28 * dp, 27 * dp, 13.5f * dp, dp,
                        foc ? 0x2CFFFFFF : 0x12FFFFFF, foc);
                txt(c, names[i], sx + 25 * dp, ry + 16.5f * dp, 8f, foc || i == 2 ? 0xFFFFFFFF : 0x88FFFFFF, foc, dp);
                if (foc && reorder) {
                    txt(c, "\u25bc", sx + sw - 32 * dp, ry + 16.5f * dp, 8f, 0xFF8FD3FF, true, dp);
                } else {
                    txt(c, counts[i], sx + sw - 84 * dp, ry + 16.5f * dp, 7.4f,
                            i == 1 ? 0x888FD3FF : 0xEE8FD3FF, true, dp);
                }
            }

            float fy = sy + sh - 26 * dp;
            txt(c, "OK to toggle \u00b7 Hold OK + \u2191\u2193", sx + 16 * dp, fy + 12 * dp, 6.8f, 0x99FFFFFF, false, dp);
            drawLiquidPanel(c, sx + sw - 96 * dp, fy - 1 * dp, 19 * dp, 19 * dp, 9.5f * dp, dp, 0x26EF4444, false);
            drawIcon(c, Icon.TRASH, sx + sw - 86.5f * dp, fy + 8.5f * dp, 9f * dp, 0xFFFCA5A5);
            drawLiquidPanel(c, sx + sw - 72 * dp, fy - 1 * dp, 30 * dp, 19 * dp, 9.5f * dp, dp, 0x18FFFFFF, false);
            txt(c, "Reset", sx + sw - 66 * dp, fy + 11.5f * dp, 7f, 0xFFFFFFFF, true, dp);
            drawLiquidPanel(c, sx + sw - 38 * dp, fy - 1 * dp, 26 * dp, 19 * dp, 9.5f * dp, dp, 0x22FFFFFF, false);
            txt(c, "Done", sx + sw - 34 * dp, fy + 11.5f * dp, 7f, 0xFFFFFFFF, true, dp);
        }

        private void drawNotificationsPreview(Canvas c, int w, int h, float dp, float t, float wave) {
            drawCinemaBackdrop(c, w, h, dp, wave);
            drawHomeTopBar(c, w, dp, true);

            // Right-aligned Notifications drawer matching NotificationsSheet
            float sw = 186 * dp, sx = w - sw - 16 * dp, sy = 40 * dp, sh = h - 50 * dp;
            drawLiquidPanel(c, sx, sy, sw, sh, 16 * dp, dp, 0xC81C212A, false);
            drawIcon(c, Icon.BELL, sx + 15 * dp, sy + 17 * dp, 9.5f * dp, 0xFF60A5FA);
            txt(c, "Notifications", sx + 26 * dp, sy + 20 * dp, 9.2f, 0xFFFFFFFF, true, dp);
            drawLiquidPanel(c, sx + sw - 54 * dp, sy + 8 * dp, 44 * dp, 17 * dp, 8.5f * dp, dp, 0x24FFFFFF, false);
            txt(c, "Clear all", sx + sw - 46 * dp, sy + 18.8f * dp, 6.6f, 0xE6FFFFFF, true, dp);

            String[] apps = {"Android TV Core Services", "Android TV Home", "Google Cast"};
            String[] titles = {"I Play Rocky", "Personalized ads update", "Cast Receiver"};
            String[] subs = {"Nuvio \u00b7 Unknown", "Press select to learn more", "Ready to Cast."};
            float slidePhase = (t * 1.8f) % 1f;
            float slideOffset = slidePhase > 0.60f ? ((slidePhase - 0.60f) / 0.40f) * 26 * dp : 0f;

            for (int i = 0; i < 3; i++) {
                float cy = sy + 30 * dp + i * 44 * dp;
                float ox = (i == 0) ? slideOffset : 0f;
                float a = (i == 0) ? Math.max(0.25f, 1f - slideOffset / (32 * dp)) : 1f;
                drawLiquidPanel(c, sx + 9 * dp + ox, cy, sw - 18 * dp, 38 * dp, 11 * dp, dp,
                        U.alpha(0xFFFFFFFF, (i == 0 ? 0.16f : 0.08f) * a), i == 0);
                txt(c, apps[i], sx + 17 * dp + ox, cy + 12 * dp, 6.4f, U.alpha(0xFF60A5FA, a), true, dp);
                txt(c, titles[i], sx + 17 * dp + ox, cy + 23 * dp, 7.6f, U.alpha(0xFFFFFFFF, a), true, dp);
                txt(c, subs[i], sx + 17 * dp + ox, cy + 33 * dp, 6.2f, U.alpha(0xAAFFFFFF, a), false, dp);
            }
        }

        private void drawGridAndSettingsPreview(Canvas c, int w, int h, float dp, float t, float wave) {
            drawCinemaBackdrop(c, w, h, dp, wave);

            // Exact Lumiere 2-column Settings sheet matching media_1798494280214_3fef6a5c.png
            float sx = 18 * dp, sy = 12 * dp, sw = w - 36 * dp, sh = h - 24 * dp;
            drawLiquidPanel(c, sx, sy, sw, sh, 18 * dp, dp, 0xB818120E, false);

            float railW = 96 * dp;
            drawIcon(c, Icon.LUMIERE_STAR, sx + 14 * dp, sy + 18 * dp, 8f * dp, accent);
            txt(c, "LUMIERE SETTINGS", sx + 22 * dp, sy + 20.5f * dp, 6.2f, 0xB8FFFFFF, true, dp);

            // Profile card in rail
            drawLiquidPanel(c, sx + 10 * dp, sy + 28 * dp, railW - 14 * dp, 24 * dp, 12 * dp, dp, 0x16FFFFFF, false);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFD96B43);
            c.drawCircle(sx + 21 * dp, sy + 40 * dp, 6.5f * dp, paint);
            txt(c, "Me", sx + 32 * dp, sy + 42.5f * dp, 7.2f, 0xFFFFFFFF, true, dp);

            String[] cats = {"Look & feel", "Home & ambient", "Spotlight & feeds"};
            int[] catIcons = {Icon.WALL, Icon.SLIDERS, Icon.LUMIERE_STAR};
            for (int i = 0; i < 3; i++) {
                float ry = sy + 60 * dp + i * 26 * dp;
                drawLiquidPanel(c, sx + 10 * dp, ry, railW - 14 * dp, 21 * dp, 10.5f * dp, dp,
                        i == 0 ? 0x22FFFFFF : 0x0AFFFFFF, i == 0);
                drawIcon(c, catIcons[i], sx + 20 * dp, ry + 10.5f * dp, 8.5f * dp, 0xFFFFFFFF);
                txt(c, cats[i], sx + 29 * dp, ry + 13.2f * dp, 6.8f, 0xFFFFFFFF, i == 0, dp);
            }

            // Right pane: Look & feel (Finish pills + Clear/Tinted slider + Theme tiles)
            float rx = sx + railW + 10 * dp, rw = sw - railW - 22 * dp;
            txt(c, "Look & feel", rx, sy + 24 * dp, 10.5f, 0xFFFFFFFF, true, dp);
            txt(c, "FINISH", rx, sy + 39 * dp, 6.2f, accent, true, dp);

            String[] fin = {"Frost", "Basalt", "Liquid Glass"};
            float fw = (rw - 10 * dp) / 3f;
            for (int i = 0; i < 3; i++) {
                float fx = rx + i * (fw + 5 * dp);
                boolean sel = i == 2;
                drawLiquidPanel(c, fx, sy + 45 * dp, fw, 20 * dp, 10 * dp, dp,
                        sel ? U.mix(accent, 0xFFFFFFFF, 0.25f) : 0x14FFFFFF, false);
                txt(c, fin[i], fx + (i == 2 ? 10 : 18) * dp, sy + 57.5f * dp, 6.8f,
                        sel ? 0xFF11141C : 0xE6FFFFFF, true, dp);
            }

            // Slider pill
            drawLiquidPanel(c, rx, sy + 71 * dp, rw, 18 * dp, 9 * dp, dp, 0x14FFFFFF, false);
            txt(c, "Clear", rx + 8 * dp, sy + 82.5f * dp, 6.5f, 0xAAFFFFFF, false, dp);
            txt(c, "Tinted", rx + rw - 28 * dp, sy + 82.5f * dp, 6.5f, 0xAAFFFFFF, false, dp);
            float trX = rx + 30 * dp, trW = rw - 64 * dp, trY = sy + 79 * dp;
            rf.set(trX, trY, trX + trW, trY + 3.5f * dp);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x33FFFFFF);
            c.drawRoundRect(rf, 2 * dp, 2 * dp, paint);
            float knobX = trX + trW * (0.25f + 0.55f * wave);
            rf.set(trX, trY, knobX, trY + 3.5f * dp);
            paint.setColor(accent);
            c.drawRoundRect(rf, 2 * dp, 2 * dp, paint);
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(knobX, trY + 1.8f * dp, 4.2f * dp, paint);

            // Theme 2x2 preview
            txt(c, "THEME", rx, sy + 104 * dp, 6.2f, accent, true, dp);
            String[] themes = {"Ember", "Veil", "Aurora", "Haze"};
            int[] thCols = {0xFFFFA45C, 0xFFD9FF6B, 0xFF5EF0C2, 0xFFC9B8FF};
            float tw = (rw - 6 * dp) / 2f;
            for (int i = 0; i < 4; i++) {
                int col = i % 2, row = i / 2;
                float tx = rx + col * (tw + 6 * dp), ty = sy + 110 * dp + row * 24 * dp;
                drawLiquidPanel(c, tx, ty, tw, 19 * dp, 9.5f * dp, dp, 0x14FFFFFF, i == 0);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(thCols[i]);
                c.drawCircle(tx + 11 * dp, ty + 9.5f * dp, 4.2f * dp, paint);
                txt(c, themes[i], tx + 20 * dp, ty + 12 * dp, 6.8f, 0xFFFFFFFF, i == 0, dp);
            }
        }

        private void drawPhoneSetupPreview(Canvas c, int w, int h, float dp, float t, float wave) {
            drawCinemaBackdrop(c, w, h, dp, wave);
            float mw = 210 * dp, mh = h - 24 * dp, mx = (w - mw) / 2f, my = 12 * dp;
            drawLiquidPanel(c, mx, my, mw, mh, 18 * dp, dp, 0xD01B1612, false);
            txt(c, "Phone setup & backup", mx + 52 * dp, my + 24 * dp, 9.8f, 0xFFFFFFFF, true, dp);
            txt(c, "Scan with your phone camera (same Wi-Fi)", mx + 34 * dp, my + 37 * dp, 6.2f, 0xAAFFFFFF, false, dp);

            // Crisp white QR box
            float qs = 82 * dp, qx = (w - qs) / 2f, qy = my + 46 * dp;
            drawLiquidPanel(c, qx, qy, qs, qs, 11 * dp, dp, 0xFFFFFFFF, false);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF11141C);
            float cell = 5.5f * dp;
            for (int r = 0; r < 11; r++) for (int col = 0; col < 11; col++) {
                boolean corner = (r < 3 && col < 3) || (r < 3 && col > 7) || (r > 7 && col < 3);
                if (corner || ((r * 7 + col * 13) % 3 == 0)) {
                    c.drawRect(qx + 10.5f * dp + col * cell, qy + 10.5f * dp + r * cell,
                            qx + 10.5f * dp + (col + 0.85f) * cell, qy + 10.5f * dp + (r + 0.85f) * cell, paint);
                }
            }

            txt(c, "http://192.168.1.42:8765/a8f2c1", mx + 56 * dp, qy + qs + 13 * dp, 6.2f, 0xCCFFFFFF, true, dp);
            drawLiquidPanel(c, mx + 26 * dp, my + mh - 30 * dp, 52 * dp, 20 * dp, 10 * dp, dp, 0x26FFFFFF, true);
            txt(c, "Done", mx + 43 * dp, my + mh - 17.5f * dp, 7.2f, 0xFFFFFFFF, true, dp);
            drawLiquidPanel(c, mx + 84 * dp, my + mh - 30 * dp, 100 * dp, 20 * dp, 10 * dp, dp, 0x16FFFFFF, false);
            txt(c, "Type TMDB key on TV", mx + 96 * dp, my + mh - 17.5f * dp, 6.8f, 0xCCFFFFFF, true, dp);
        }

        private void drawWelcomeFestivalsPreview(Canvas c, int w, int h, float dp, float t, float wave) {
            // Starry midnight sky matching IntroSky
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new android.graphics.LinearGradient(
                    0, 0, 0, h,
                    new int[] {0xFF060812, 0xFF0E1426, 0xFF1D1824},
                    new float[] {0f, 0.65f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(new android.graphics.RadialGradient(
                    w * 0.5f, h * 0.45f, h * 0.55f,
                    new int[] {U.alpha(accent, 0.30f), 0x00000000},
                    null, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            // Twinkling stars
            paint.setColor(0xFFFFFFFF);
            for (int i = 0; i < 24; i++) {
                float sx = ((i * 73 + 19) % 380 + 10) * dp;
                float sy = ((i * 47 + 13) % 190 + 10) * dp;
                float alpha = 0.25f + 0.70f * (0.5f + 0.5f * (float) Math.sin(wave * Math.PI * 2 + i));
                paint.setAlpha(Math.round(255 * alpha));
                c.drawCircle(sx, sy, (i % 3 == 0 ? 1.5f : 0.9f) * dp, paint);
            }
            paint.setAlpha(255);

            // Center Lumiere star + wordmark
            drawIcon(c, Icon.LUMIERE_STAR, w / 2f, h * 0.38f, 34 * dp, U.mix(accent, 0xFFFFFFFF, 0.25f));
            txt(c, "L U M I E R E", w / 2f - 48 * dp, h * 0.56f, 12f, 0xFFFFFFFF, true, dp);

            // Festival pill at bottom
            drawLiquidPanel(c, w / 2f - 96 * dp, h * 0.68f, 192 * dp, 24 * dp, 12 * dp, dp, 0x38E09F3E, true);
            txt(c, "Special days \u00b7 Diwali \u00b7 Holi \u00b7 Republic Day (IN)", w / 2f - 84 * dp, h * 0.68f + 15 * dp, 6.8f, 0xFFFFE4B5, true, dp);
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
            card.setPadding(V.dp(42), V.dp(26), V.dp(42), V.dp(22));
            card.setBackground(Finish.panel(card, 0f,
                    new Glass.Panel(card, 0f, U.alpha(U.mix(0xFF0B0F18, accent, 0.08f), 0.90f), 235)));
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

            TextView backHint = V.text(act, "Back to close", 10.5f, 500, U.alpha(V.TEXT, 0.55f));
            top.addView(backHint);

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
            scrim.addView(card, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            host.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            scrim.animate().alpha(1f).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();

            if (firstItem != null) firstItem.post(firstItem::requestFocus);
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
                    if (h.startsWith("v1.8.") || h.startsWith("v1.7.") || h.startsWith("v1.6.")
                            && !h.startsWith("v1.6.0")
                            || h.startsWith("v1.2.") || h.startsWith("v1.1.") || h.startsWith("v1.0.")) {
                        if (h.startsWith("v1.8.") || h.startsWith("v1.2.") || h.startsWith("v1.1.") || h.startsWith("v1.0.")) break;
                        currentHeading = null;
                        continue;
                    }
                    // Only show major Lumiere versions (e.g. v1.6.0, v1.5.0, v1.4.0, v1.3.0, Lumiere TV v1.0.0)
                    if (h.startsWith("v1.") && !h.contains(".0 ")) {
                        currentHeading = null;
                        continue;
                    }
                    currentHeading = h;
                    currentCard = makeReleaseCard(box, h, accent);
                    bulletsInCard = 0;
                    if (firstCard == null) firstCard = currentCard;
                } else if (currentHeading != null && line.startsWith("- ")) {
                    String rawBullet = line.substring(2).trim();
                    final TextView tv = V.text(act, "", 11.4f, 400, U.alpha(V.TEXT, 0.84f));
                    tv.setText(formatBullet(rawBullet, accent));
                    tv.setLineSpacing(V.dpf(3f), 1f);
                    tv.setPadding(V.dp(10), V.dp(6), V.dp(10), V.dp(6));
                    final GradientDrawable bFoc = V.shape(0x1AFFFFFF, 10, 0x44FFFFFF);
                    tv.setFocusable(true);
                    tv.setFocusableInTouchMode(true);
                    tv.setOnFocusChangeListener((v, has) -> {
                        v.setBackground(has ? bFoc : null);
                        tv.setTextColor(has ? 0xFFFFFFFF : U.alpha(V.TEXT, 0.84f));
                    });
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
                    p.bottomMargin = V.dp(2);
                    currentCard.addView(tv, p);
                    if (firstCard == null || firstCard == currentCard) firstCard = tv;
                }
            }
            return firstCard;
        }

        private CharSequence formatBullet(String md, int accent) {
            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
            String emoji = pickEmoji(md);
            if (!emoji.isEmpty()) sb.append(emoji).append("  ");
            int hlColor = U.mix(accent, 0xFFFFFFFF, 0.45f);
            int hlBg = U.alpha(accent, 0.20f);
            int i = 0, n = md.length();
            while (i < n) {
                if (i + 1 < n && md.charAt(i) == '*' && md.charAt(i + 1) == '*') {
                    int end = md.indexOf("**", i + 2);
                    if (end > i + 2) {
                        int s = sb.length();
                        sb.append(md.substring(i + 2, end));
                        sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), s, sb.length(), 33);
                        sb.setSpan(new android.text.style.ForegroundColorSpan(0xFFFFFFFF), s, sb.length(), 33);
                        i = end + 2;
                        continue;
                    }
                }
                if (md.charAt(i) == '`') {
                    int end = md.indexOf('`', i + 1);
                    if (end > i + 1) {
                        int s = sb.length();
                        sb.append(" ").append(md.substring(i + 1, end)).append(" ");
                        sb.setSpan(new android.text.style.ForegroundColorSpan(hlColor), s, sb.length(), 33);
                        sb.setSpan(new android.text.style.BackgroundColorSpan(hlBg), s, sb.length(), 33);
                        sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), s, sb.length(), 33);
                        i = end + 1;
                        continue;
                    }
                }
                if (md.charAt(i) == '*') {
                    int end = md.indexOf('*', i + 1);
                    if (end > i + 1) {
                        int s = sb.length();
                        sb.append(md.substring(i + 1, end));
                        sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.ITALIC), s, sb.length(), 33);
                        sb.setSpan(new android.text.style.ForegroundColorSpan(U.alpha(hlColor, 0.92f)), s, sb.length(), 33);
                        i = end + 1;
                        continue;
                    }
                }
                sb.append(md.charAt(i));
                i++;
            }
            return sb;
        }

        private static String pickEmoji(String s) {
            String l = s.toLowerCase(java.util.Locale.ROOT);
            if (l.contains("identity") || l.contains("brand") || l.contains("welcome")) return "\u2726";
            if (l.contains("publicmetadb") || l.contains("picks")) return "\ud83c\udfaf";
            if (l.contains("sports") || l.contains("nuviosports")) return "\u26bd";
            if (l.contains("nuvio connect") || l.contains("simkl") || l.contains("mdblist")) return "\ud83d\udd17";
            if (l.contains("collection") || l.contains("folder")) return "\ud83d\udcc1";
            if (l.contains("search") || l.contains("stremio")) return "\ud83d\udd0d";
            if (l.contains("notification") || l.contains("control center")) return "\ud83d\udd14";
            if (l.contains("new year") || l.contains("showcase")) return "\ud83c\udf86";
            if (l.contains("liquid glass") || l.contains("theme") || l.contains("festival")) return "\u2728";
            if (l.contains("performance") || l.contains("ram") || l.contains("memstats")) return "\u26a1";
            if (l.contains("live tv") || l.contains("epg") || l.contains("guide")) return "\ud83d\udcfa";
            return "\u2022";
        }

        private LinearLayout makeReleaseCard(LinearLayout box, String heading, int accent) {
            LinearLayout c = U.col(act);
            c.setPadding(V.dp(18), V.dp(14), V.dp(18), V.dp(14));
            final GradientDrawable idle = V.shape(0x12FFFFFF, 14, 0x22FFFFFF);
            final GradientDrawable foc = V.shape(0x22FFFFFF, 14, 0);
            foc.setStroke(Math.max(1, V.dp(1.6f)), V.FOCUS);
            c.setBackground(idle);
            c.setFocusable(false);

            TextView hv = V.text(act, "\u2726  " + heading, 14.5f, 800, U.mix(accent, 0xFFFFFFFF, 0.42f));
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            hp.bottomMargin = V.dp(9);
            c.addView(hv, hp);

            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            cp.bottomMargin = V.dp(12);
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
