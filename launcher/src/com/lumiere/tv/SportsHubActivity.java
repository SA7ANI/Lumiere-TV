package com.lumiere.tv;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dedicated Sports Hub activity containing the full 2-page Sports experience:
 *  - Page 1 (Hero): Back pill + Sports Hub logo + Sport/League/My Team glass dropdowns + full-bleed
 *    team hero with tinted gradient blur, NEXT MATCH info, crests, and Open Match CTA.
 *  - Page 2 (Standings & Live): 100% Gaussian-blurred Page 1 background + bold Standings heading +
 *    3 frosted glass-pill columns (Match Calendar, Primary Table, Secondary Table) + Sports Hub row +
 *    The Buzz (latest YouTube news & highlights for the selected team).
 */
public class SportsHubActivity extends Activity implements Glass.Source {
    private float EDGE = 48;
    private SharedPreferences prefs;
    private GlassMenu glassMenu;

    // 2-page fade deck
    private FrameLayout pageDeck, heroWrap, page2Wrap;
    private ViewGroup[] pages;
    private int activePage = 0, pageAnimToken;

    // Page 1 views
    private ImageView heroBg, heroShade, teamCrest, oppCrest;
    private TextView kickerTv, titleTv, metaTv, compChip, btnText, vsTv;
    private LinearLayout backBtn, spSportBtn, spLeagueBtn, spTeamBtn, heroBtn, addonBtn;
    private TextView spSportTxt, spLeagueTxt, spTeamTxt;

    // Page 2 views
    private ImageView page2Bg;
    private LinearLayout page2Body, colCalendar, colPrimary, colSecondary;
    private FrameLayout colCalendarCard, colPrimaryCard, colSecondaryCard;
    private LinearLayout sportsRow, buzzRow;
    private TextView sportsSub, buzzSub;

    // Backgrounds & data
    private Bitmap currentSportsBm;
    private Integer currentSportsGlow;
    private int bgToken, page2BgToken;
    private String bgLoadedKey;
    private RealMadrid.Selection spSel;
    private RealMadrid.Data rmData;
    private SportsHub.Result sportsData;
    private List<TeamBuzz.Video> buzzData = new ArrayList<>();
    private long rmAt, sportsAt, buzzAt;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.init(this);
        V.init(this);
        prefs = U.prefs(this);
        EDGE = V.edge(this);
        spSel = RealMadrid.saved(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(V.BG);
        getWindow().setBackgroundDrawable(null);

        pageDeck = new FrameLayout(this);
        pageDeck.setClipChildren(false);
        root.addView(pageDeck, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        buildHeroPage();
        buildStandingsPage();

        pages = new ViewGroup[] {heroWrap, page2Wrap};
        activePage = 0;
        for (int i = 0; i < pages.length; i++) {
            boolean show = (i == activePage);
            pages[i].setVisibility(show ? View.VISIBLE : View.INVISIBLE);
            pages[i].setAlpha(show ? 1f : 0f);
            pages[i].setDescendantFocusability(show ? ViewGroup.FOCUS_AFTER_DESCENDANTS : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        }

        setContentView(root);
        V.unclipAll(root);
        glassMenu = new GlassMenu(this, root);

        fillRealMadrid();
        fillSports();
        fillBuzz();
        wireFocus();

        if (heroBtn != null) heroBtn.post(heroBtn::requestFocus);
    }

    @Override protected void onStart() {
        super.onStart();
        loadRealMadrid(false);
        loadSports(false);
        loadBuzz(false);
    }

    @Override protected void onResume() {
        super.onResume();
        Glass.setSource(this);
        Glass.start();
        setGlassBackdrop(currentSportsBm);
        updateAddonVisibility();
        if (System.currentTimeMillis() - rmAt > 900000) loadRealMadrid(false);
        if (System.currentTimeMillis() - sportsAt > 180000) loadSports(false);
        if (System.currentTimeMillis() - buzzAt > 900000) loadBuzz(false);
    }

    @Override protected void onPause() {
        Glass.stop(this);
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (glassMenu != null && glassMenu.isOpen()) {
            glassMenu.dismiss(true);
            return;
        }
        if (activePage == 1) {
            showPage(0, true, heroBtn);
            return;
        }
        finish();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (glassMenu != null && glassMenu.isOpen()) return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_DOWN && handlePageDpad(e.getKeyCode())) return true;
        return super.dispatchKeyEvent(e);
    }

    /** Deterministic 1-press Up/Down navigation across the 2 fade-in/fade-out Sports pages. */
    private boolean handlePageDpad(int keyCode) {
        if (keyCode != KeyEvent.KEYCODE_DPAD_DOWN && keyCode != KeyEvent.KEYCODE_DPAD_UP) return false;
        View f = getCurrentFocus();
        if (f == null) return false;

        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (activePage == 0) {
                if (f == backBtn || f == spSportBtn || f == spLeagueBtn || f == spTeamBtn) {
                    if (heroBtn != null) { heroBtn.requestFocus(); return true; }
                } else if (f == heroBtn || f == addonBtn) {
                    showPage(1, true, colCalendarCard);
                    return true;
                }
            } else { // activePage == 1
                if (f == colCalendarCard || f == colPrimaryCard || f == colSecondaryCard) {
                    View t = firstChild(sportsRow);
                    if (t != null) { t.requestFocus(); return true; }
                    View b = firstChild(buzzRow);
                    if (b != null) { b.requestFocus(); return true; }
                } else if (isDescendant(sportsRow, f)) {
                    View b = firstChild(buzzRow);
                    if (b != null) { b.requestFocus(); return true; }
                    return true;
                } else if (isDescendant(buzzRow, f)) {
                    return true;
                }
            }
        } else { // KEYCODE_DPAD_UP
            if (activePage == 0) {
                if (f == heroBtn || f == addonBtn) {
                    if (spSportBtn != null) { spSportBtn.requestFocus(); return true; }
                } else if (f == backBtn || f == spSportBtn || f == spLeagueBtn || f == spTeamBtn) {
                    return true; // stay on top bar
                }
            } else { // activePage == 1
                if (f == colCalendarCard || f == colPrimaryCard || f == colSecondaryCard) {
                    showPage(0, true, heroBtn);
                    return true;
                } else if (isDescendant(sportsRow, f)) {
                    if (colCalendarCard != null) { colCalendarCard.requestFocus(); return true; }
                } else if (isDescendant(buzzRow, f)) {
                    View t = firstChild(sportsRow);
                    if (t != null) { t.requestFocus(); return true; }
                    if (colCalendarCard != null) { colCalendarCard.requestFocus(); return true; }
                }
            }
        }
        return false;
    }

    private void showPage(int targetIdx, boolean animate, final View focusTarget) {
        if (pages == null || pages.length == 0) return;
        targetIdx = Math.max(0, Math.min(pages.length - 1, targetIdx));
        final int prev = activePage;
        final boolean changed = (targetIdx != prev);
        activePage = targetIdx;
        final int tok = ++pageAnimToken;

        if (changed) {
            final ViewGroup out = pages[prev];
            final ViewGroup in = pages[targetIdx];
            out.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            in.setVisibility(View.VISIBLE);
            in.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            in.bringToFront();

            if (animate) {
                boolean low = U.lowRam(this);
                out.animate().cancel();
                out.animate().alpha(0f).setDuration(low ? 140 : 200)
                        .setInterpolator(new DecelerateInterpolator())
                        .withLayer().withEndAction(() -> { if (tok == pageAnimToken && activePage != prev) out.setVisibility(View.INVISIBLE); })
                        .start();
                in.animate().cancel();
                in.setAlpha(0f);
                in.animate().alpha(1f).setDuration(low ? 160 : 260)
                        .setInterpolator(new DecelerateInterpolator()).withLayer()
                        .start();
            } else {
                out.animate().cancel();
                out.setAlpha(0f);
                out.setVisibility(View.INVISIBLE);
                in.animate().cancel();
                in.setAlpha(1f);
            }
        } else {
            pages[targetIdx].setVisibility(View.VISIBLE);
            pages[targetIdx].setAlpha(1f);
            pages[targetIdx].setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        }
        if (focusTarget != null) focusTarget.post(focusTarget::requestFocus);
    }

    private boolean heroBlackTint() {
        return prefs != null && prefs.getBoolean("hero_black_tint", false);
    }

    // ================================================================== Page 1: Hero

    private void buildHeroPage() {
        heroWrap = new FrameLayout(this);
        heroWrap.setClipChildren(true);
        heroWrap.setBackgroundColor(V.BG);

        heroBg = V.image(this, ImageView.ScaleType.CENTER_CROP);
        heroWrap.addView(heroBg, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        heroShade = new ImageView(this);
        heroShade.setScaleType(ImageView.ScaleType.FIT_XY);
        heroWrap.addView(heroShade, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        View topFade = Ui.gradient(this, GradientDrawable.Orientation.TOP_BOTTOM, U.alpha(V.BG, 0.36f), 0x00000000);
        heroWrap.addView(topFade, U.flp(U.MATCH, V.dp(52), Gravity.TOP));

        // Top Header Bar (matches Home top bar V.pill glass guidelines)
        LinearLayout spBar = U.row(this);
        spBar.setGravity(Gravity.CENTER_VERTICAL);
        spBar.setPadding(V.dp(EDGE), V.dp(26 + (EDGE - 48) / 2), V.dp(EDGE), 0);
        spBar.setClipChildren(false);
        spBar.setClipToPadding(false);

        // Back pill to return directly to Home
        backBtn = V.pill(this, 34, 12, 14);
        backBtn.setId(View.generateViewId());
        TextView bi = V.text(this, "\u2190", 13, 700, V.TEXT);
        backBtn.addView(bi, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
        TextView bt = V.text(this, "Back", 12, 700, V.TEXT);
        bt.setSingleLine(true);
        int btw = (int) Math.ceil(bt.getPaint().measureText("Back")) + V.dp(6);
        backBtn.addView(bt, lp(btw, U.WRAP, 6, 0, 0, 0));
        V.tint(backBtn, V.TEXT);
        styleGlassPill(backBtn, false, 17);
        backBtn.setContentDescription("Back to Home");
        backBtn.setOnFocusChangeListener((v, has) -> styleGlassPill(backBtn, has, 17));
        backBtn.setOnClickListener(v -> finish());
        spBar.addView(backBtn, lp(U.WRAP, V.dp(34), 0, 0, 14, 0));

        // Lumiere Sports Hub brand lockup
        LinearLayout spBrand = U.row(this);
        spBrand.setGravity(Gravity.CENTER_VERTICAL);
        Icon spStar = new Icon(this, Icon.LUMIERE_STAR);
        spStar.setColor(V.cinemaAccent());
        spStar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        spBrand.addView(spStar, lp(V.dp(18), V.dp(18), 0, 0, 8, 0));
        TextView spTitle = V.text(this, SportsHub.TITLE, 16, 800, V.TEXT);
        spTitle.setLetterSpacing(-0.02f);
        spTitle.setSingleLine(true);
        spBrand.addView(spTitle);
        spBar.addView(spBrand, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));

        View spSpacer = new View(this);
        spBar.addView(spSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        // Right-side Sport / League / My Team dropdown pills
        LinearLayout spDrops = U.row(this);
        spDrops.setClipChildren(false);
        spDrops.setClipToPadding(false);

        spSportTxt = V.text(this, "Football", 11.5f, 700, V.TEXT);
        spSportBtn = makeDropdown(spSportTxt, this::openSportPicker);
        spDrops.addView(spSportBtn, lp(U.WRAP, V.dp(34), 0, 0, 10, 0));

        spLeagueTxt = V.text(this, "LaLiga", 11.5f, 700, V.TEXT);
        spLeagueBtn = makeDropdown(spLeagueTxt, this::openLeaguePicker);
        spDrops.addView(spLeagueBtn, lp(U.WRAP, V.dp(34), 0, 0, 10, 0));

        spTeamTxt = V.text(this, "My Team: Real Madrid", 11.5f, 700, V.TEXT);
        spTeamBtn = makeDropdown(spTeamTxt, this::openTeamPicker);
        spDrops.addView(spTeamBtn, new LinearLayout.LayoutParams(U.WRAP, V.dp(34)));

        spBar.addView(spDrops, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
        heroWrap.addView(spBar, U.flp(U.MATCH, U.WRAP, Gravity.TOP));

        updateDropdownLabels();
        applyHeroBackground(RealMadrid.sportAssetBg(spSel), V.cinemaAccent());

        // Foreground: NEXT MATCH eyebrow, crests, <My Team> vs <Opponent>, meta, CTA pill
        LinearLayout fg = U.col(this);
        fg.setPadding(V.dp(EDGE), 0, V.dp(EDGE), V.dp(56));
        fg.setClipChildren(false);

        kickerTv = V.caps(this, "NEXT MATCH", 12, V.cinemaAccent());
        fg.addView(kickerTv);

        LinearLayout crestRow = U.row(this);
        teamCrest = V.image(this, ImageView.ScaleType.FIT_CENTER);
        crestRow.addView(teamCrest, new LinearLayout.LayoutParams(V.dp(42), V.dp(42)));
        vsTv = V.dim(V.text(this, "vs", 13, 700, V.TEXT), 0.75f);
        crestRow.addView(vsTv, lp(U.WRAP, U.WRAP, 12, 0, 12, 0));
        oppCrest = V.image(this, ImageView.ScaleType.FIT_CENTER);
        crestRow.addView(oppCrest, new LinearLayout.LayoutParams(V.dp(42), V.dp(42)));
        compChip = V.caps(this, "REAL MADRID", 9, V.TEXT);
        compChip.setSingleLine(true);
        compChip.setPadding(V.dp(11), V.dp(4), V.dp(11), V.dp(4));
        compChip.setBackground(Finish.onPicture(compChip, V.dpf(10), false, Glass.frosted(compChip, V.dpf(10), false, V.shape(0x28FFFFFF, 10, 0x38FFFFFF))));
        crestRow.addView(compChip, lp(U.WRAP, U.WRAP, 16, 0, 0, 0));
        fg.addView(crestRow, lp(U.WRAP, U.WRAP, 0, 14, 0, 0));

        titleTv = V.text(this, spSel != null ? spSel.teamName : "Real Madrid", 46, 800, V.TEXT);
        titleTv.setLetterSpacing(-0.025f);
        titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setLineSpacing(0, 0.94f);
        titleTv.setMaxWidth(V.dp(720));
        fg.addView(titleTv, lp(U.WRAP, U.WRAP, 0, 12, 0, 0));

        metaTv = V.dim(V.text(this, "Loading schedule\u2026", 14.5f, 500, V.TEXT), 0.85f);
        V.ellipsize(metaTv);
        metaTv.setMaxWidth(V.dp(680));
        fg.addView(metaTv, lp(U.WRAP, U.WRAP, 0, 10, 0, 0));

        LinearLayout ctaRow = U.row(this);
        ctaRow.setGravity(Gravity.CENTER_VERTICAL);
        ctaRow.setClipChildren(false);
        ctaRow.setClipToPadding(false);

        heroBtn = V.pill(this, 38, 18, 20);
        heroBtn.setId(View.generateViewId());
        Icon pi = new Icon(this, Icon.PLAY);
        heroBtn.addView(pi, new LinearLayout.LayoutParams(V.dp(12), V.dp(12)));
        btnText = V.text(this, "Open Match in Nuvio", 12.5f, 700, V.TEXT);
        btnText.setSingleLine(true);
        int bw = (int) Math.ceil(btnText.getPaint().measureText("Open Match in Nuvio")) + V.dp(6);
        heroBtn.addView(btnText, lp(bw, U.WRAP, 8, 0, 0, 0));
        V.tint(heroBtn, V.TEXT);
        styleGlassPill(heroBtn, false, 19);
        heroBtn.setOnFocusChangeListener((v, has) -> styleGlassPill(heroBtn, has, 19));
        heroBtn.setOnClickListener(v -> openTeamMatch());
        ctaRow.addView(heroBtn, new LinearLayout.LayoutParams(U.WRAP, V.dp(38)));

        addonBtn = V.pill(this, 38, 16, 18);
        addonBtn.setId(View.generateViewId());
        TextView at = V.text(this, "Install Add-on", 12f, 600, V.TEXT);
        at.setSingleLine(true);
        addonBtn.addView(at);
        V.tint(addonBtn, V.TEXT);
        styleGlassPill(addonBtn, false, 19);
        addonBtn.setOnFocusChangeListener((v, has) -> styleGlassPill(addonBtn, has, 19));
        addonBtn.setOnClickListener(v -> SportsHub.showAddonDialog(this, this::updateAddonVisibility));
        ctaRow.addView(addonBtn, lp(U.WRAP, V.dp(38), 10, 0, 0, 0));
        updateAddonVisibility();

        fg.addView(ctaRow, lp(U.WRAP, U.WRAP, 0, 18, 0, 0));

        heroWrap.addView(fg, U.flp(U.MATCH, U.WRAP, Gravity.BOTTOM | Gravity.START));

        TextView sportsCue = V.text(this, "\u2193  Standings \u00b7 Match Calendar \u00b7 Live & Upcoming \u00b7 The Buzz", 9.5f, 500, U.alpha(V.TEXT, 0.78f));
        sportsCue.setGravity(Gravity.CENTER);
        sportsCue.setSingleLine(true);
        if (!U.lowRam(this)) sportsCue.setShadowLayer(V.dpf(8), 0, V.dpf(1.5f), 0xB3000000);
        heroWrap.addView(sportsCue, U.flp(U.WRAP, U.WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 18));

        pageDeck.addView(heroWrap, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
    }

    // ================================================================== Page 2: Standings, Sports Hub & The Buzz

    private void buildStandingsPage() {
        page2Wrap = new FrameLayout(this);
        page2Wrap.setClipChildren(true);
        page2Wrap.setBackgroundColor(V.BG);

        page2Bg = V.image(this, ImageView.ScaleType.CENTER_CROP);
        page2Wrap.addView(page2Bg, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        page2Body = new LinearLayout(this);
        page2Body.setOrientation(LinearLayout.VERTICAL);
        page2Body.setGravity(Gravity.CENTER_VERTICAL);
        page2Body.setClipChildren(false);
        page2Body.setClipToPadding(false);
        page2Body.setPadding(0, V.dp(10), 0, V.dp(10));

        // Bold "Standings" page heading on top
        TextView standHeading = V.text(this, "Standings", 18, 800, V.TEXT);
        standHeading.setLetterSpacing(-0.02f);
        standHeading.setPadding(V.dp(EDGE), 0, V.dp(EDGE), 0);
        page2Body.addView(standHeading, lp(U.WRAP, U.WRAP, 0, 0, 0, 6));

        LinearLayout cols = U.row(this);
        cols.setGravity(Gravity.TOP);
        cols.setClipChildren(false);
        cols.setClipToPadding(false);
        cols.setPadding(V.dp(EDGE), 0, V.dp(EDGE), 0);

        colCalendar = U.col(this);
        colCalendarCard = makeColumnCard(colCalendar, this::showFullCalendar);
        colPrimary = U.col(this);
        colPrimaryCard = makeColumnCard(colPrimary, () -> {
            RealMadrid.Data d = rmData != null ? rmData : RealMadrid.cached(spSel);
            if (d != null) showFullTable(d.primaryTableTitle, d.primaryTable, d);
        });
        colSecondary = U.col(this);
        colSecondaryCard = makeColumnCard(colSecondary, () -> {
            RealMadrid.Data d = rmData != null ? rmData : RealMadrid.cached(spSel);
            if (d != null) showFullTable(d.secondaryTableTitle, d.secondaryTable, d);
        });

        cols.addView(colCalendarCard, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
        p2.leftMargin = V.dp(14);
        cols.addView(colPrimaryCard, p2);
        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
        p3.leftMargin = V.dp(14);
        cols.addView(colSecondaryCard, p3);
        page2Body.addView(cols, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        page2Body.addView(space(6));
        LinearLayout sportsBlock = U.col(this);
        sportsSub = header(sportsBlock, "Live & Upcoming");
        sportsSub.setText(s("Loading live & upcoming matches\u2026"));
        sportsRow = makeRow(sportsBlock, 12);
        page2Body.addView(sportsBlock, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        page2Body.addView(space(4));
        LinearLayout buzzBlock = U.col(this);
        buzzSub = header(buzzBlock, "The Buzz");
        buzzSub.setText(s("Latest on YouTube\u2026"));
        buzzRow = makeRow(buzzBlock, 12);
        page2Body.addView(buzzBlock, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        page2Wrap.addView(page2Body, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        pageDeck.addView(page2Wrap, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
    }

    private LinearLayout makeDropdown(final TextView labelTv, final Runnable onClick) {
        final LinearLayout pill = V.pill(this, 34, 13, 12);
        pill.setId(View.generateViewId());
        labelTv.setSingleLine(true);
        labelTv.setEllipsize(TextUtils.TruncateAt.END);
        pill.addView(labelTv, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
        TextView chev = V.text(this, "\u25be", 12, 700, V.TEXT);
        pill.addView(chev, lp(U.WRAP, U.WRAP, 5, 0, 0, 0));
        V.tint(pill, V.TEXT);
        styleGlassPill(pill, false, 17);
        pill.setOnFocusChangeListener((v, has) -> styleGlassPill(pill, has, 17));
        pill.setOnClickListener(v -> onClick.run());
        return pill;
    }

    private void styleGlassPill(LinearLayout p, boolean focused, float radiusDp) {
        float rPx = V.dpf(radiusDp);
        if (focused) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x28FFFFFF, 0x760C1018});
            g.setCornerRadius(rPx);
            g.setStroke(Math.max(1, V.dp(1.5f)), V.FOCUS);
            p.setBackground(Finish.onPicture(p, rPx, true, Glass.frosted(p, rPx, true, g)));
        } else {
            Glass.Panel idleGlass = new Glass.Panel(p, radiusDp / U.k, Finish.kind == Finish.FROST ? 0x460C1018 : 0x0A0C121A,
                    Finish.kind == Finish.FROST ? 200 : 34);
            p.setBackground(Finish.onPicture(p, rPx, false, idleGlass));
        }
        V.tint(p, V.TEXT);
        p.animate().scaleX(focused ? 1.04f : 1f).scaleY(focused ? 1.04f : 1f)
                .setDuration(U.lowRam(this) ? 65 : V.FOCUS_MS).setInterpolator(V.EASE_OUT).start();
    }

    private FrameLayout makeColumnCard(final LinearLayout content, final Runnable onClick) {
        final GlowCard card = new GlowCard(this, 20);
        card.setId(View.generateViewId());
        card.setCardBackground(Finish.panel(card.body, V.dpf(20), Glass.frosted(card.body, V.dpf(20), false, V.shape(0x1EFFFFFF, 20, 0x26FFFFFF))));

        content.setPadding(V.dp(14), V.dp(10), V.dp(14), V.dp(9));
        card.body.addView(content, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));

        card.setOnFocusChangeListener((v, has) -> {
            card.animate().scaleX(has ? 1.025f : 1f).scaleY(has ? 1.025f : 1f)
                    .setDuration(U.lowRam(this) ? 65 : 160).setInterpolator(new DecelerateInterpolator()).withLayer().start();
            card.setGlowFocused(has);
        });
        card.setOnClickListener(v -> onClick.run());
        return card;
    }

    private void wireFocus() {
        if (heroBtn == null || colCalendarCard == null || colPrimaryCard == null || colSecondaryCard == null) return;
        int bId = backBtn.getId(), sId = spSportBtn.getId(), lId = spLeagueBtn.getId(), tId = spTeamBtn.getId();
        int hId = heroBtn.getId(), cId = colCalendarCard.getId();

        backBtn.setNextFocusLeftId(bId);
        backBtn.setNextFocusRightId(sId);
        spSportBtn.setNextFocusLeftId(bId);
        spSportBtn.setNextFocusRightId(lId);
        spLeagueBtn.setNextFocusLeftId(sId);
        spLeagueBtn.setNextFocusRightId(tId);
        spTeamBtn.setNextFocusLeftId(lId);
        spTeamBtn.setNextFocusRightId(tId);
        for (LinearLayout d : new LinearLayout[] {backBtn, spSportBtn, spLeagueBtn, spTeamBtn}) {
            d.setNextFocusDownId(hId);
        }
        heroBtn.setNextFocusUpId(sId);
        heroBtn.setNextFocusDownId(cId);
        if (addonBtn != null) {
            int aId = addonBtn.getId();
            heroBtn.setNextFocusRightId(aId);
            addonBtn.setNextFocusLeftId(hId);
            addonBtn.setNextFocusRightId(aId);
            addonBtn.setNextFocusUpId(sId);
            addonBtn.setNextFocusDownId(cId);
        }

        int firstSport = (sportsRow != null && sportsRow.getChildCount() > 0) ? sportsRow.getChildAt(0).getId() : View.NO_ID;
        for (FrameLayout c : new FrameLayout[] {colCalendarCard, colPrimaryCard, colSecondaryCard}) {
            c.setNextFocusUpId(hId);
            if (firstSport != View.NO_ID) c.setNextFocusDownId(firstSport);
        }
        if (sportsRow != null) {
            for (int i = 0; i < sportsRow.getChildCount(); i++) sportsRow.getChildAt(i).setNextFocusUpId(cId);
        }
    }

    private void updateAddonVisibility() {
        if (addonBtn == null) return;
        boolean hide = SportsHub.hasAddon(this);
        if (hide && addonBtn.hasFocus() && heroBtn != null) heroBtn.requestFocus();
        addonBtn.setVisibility(hide ? View.GONE : View.VISIBLE);
    }

    // ================================================================== Dropdown Pickers

    private void updateDropdownLabels() {
        if (spSel == null) spSel = RealMadrid.saved(this);
        if (spSportTxt != null) setMeasuredLabel(spSportTxt, RealMadrid.sportLabel(spSel.sport), V.dp(110));
        if (spLeagueTxt != null) {
            RealMadrid.League lg = RealMadrid.findLeague(spSel.sport, spSel.leagueSlug);
            setMeasuredLabel(spLeagueTxt, lg.name, V.dp(165));
        }
        if (spTeamTxt != null) {
            String tn = TextUtils.isEmpty(spSel.teamName) ? "Select Team" : spSel.teamName;
            setMeasuredLabel(spTeamTxt, "My Team: " + tn, V.dp(230));
        }
    }

    private void setMeasuredLabel(TextView tv, String text, int maxPx) {
        tv.setText(text);
        int w = Math.min(maxPx, (int) Math.ceil(tv.getPaint().measureText(text)) + V.dp(6));
        ViewGroup.LayoutParams p = tv.getLayoutParams();
        if (p != null) { p.width = w; tv.setLayoutParams(p); }
    }

    private void openSportPicker() {
        String[] labels = new String[RealMadrid.SPORTS.length];
        for (int i = 0; i < RealMadrid.SPORTS.length; i++) {
            boolean cur = RealMadrid.SPORTS[i][0].equals(spSel.sport);
            labels[i] = (cur ? "\u2713  " : "    ") + RealMadrid.SPORTS[i][1];
        }
        glassMenu.show("Select Sport", labels, which -> {
            String newSport = RealMadrid.SPORTS[which][0];
            if (newSport.equals(spSel.sport)) return;
            RealMadrid.League defLg = RealMadrid.leaguesFor(newSport)[0];
            spSel.sport = newSport;
            spSel.leagueSlug = defLg.slug;
            spSel.teamId = defLg.defaultTeamId;
            spSel.teamName = defLg.defaultTeamName;
            spSel.teamLogo = spSel.isDefaultRealMadrid() ? RealMadrid.RM_LOGO : null;
            RealMadrid.save(this, spSel);
            onSelectionChanged();
        });
    }

    private void openLeaguePicker() {
        final RealMadrid.League[] leagues = RealMadrid.leaguesFor(spSel.sport);
        String[] labels = new String[leagues.length];
        for (int i = 0; i < leagues.length; i++) {
            boolean cur = leagues[i].slug.equals(spSel.leagueSlug);
            labels[i] = (cur ? "\u2713  " : "    ") + leagues[i].displayLabel();
        }
        glassMenu.show(RealMadrid.sportLabel(spSel.sport) + (leagues.length >= 5 ? " \u00b7 Top 5 Leagues" : " \u00b7 Championships"),
                labels, which -> {
                    RealMadrid.League pick = leagues[which];
                    if (pick.slug.equals(spSel.leagueSlug)) return;
                    spSel.leagueSlug = pick.slug;
                    spSel.teamId = pick.defaultTeamId;
                    spSel.teamName = pick.defaultTeamName;
                    spSel.teamLogo = spSel.isDefaultRealMadrid() ? RealMadrid.RM_LOGO : null;
                    RealMadrid.save(this, spSel);
                    onSelectionChanged();
                });
    }

    private void openTeamPicker() {
        RealMadrid.Data cur = rmData != null ? rmData : RealMadrid.cached(spSel);
        final List<RealMadrid.Team> teams = new ArrayList<>();
        if (cur != null && cur.teams != null) teams.addAll(cur.teams);
        if (teams.isEmpty()) {
            Say.show(this, "Loading teams for this league\u2026", Toast.LENGTH_SHORT);
            loadRealMadrid(true);
            return;
        }
        String[] labels = new String[teams.size()];
        for (int i = 0; i < teams.size(); i++) {
            RealMadrid.Team t = teams.get(i);
            boolean sel = RealMadrid.matchesTeam(spSel, t.id, t.name);
            labels[i] = (sel ? "\u2605  " : "    ") + t.name;
        }
        RealMadrid.League lg = RealMadrid.findLeague(spSel.sport, spSel.leagueSlug);
        glassMenu.show("My Team \u00b7 " + lg.name, labels, which -> {
            RealMadrid.Team t = teams.get(which);
            spSel.teamId = t.id;
            spSel.teamName = t.name;
            spSel.teamLogo = t.logo;
            RealMadrid.save(this, spSel);
            onSelectionChanged();
        });
    }

    private void onSelectionChanged() {
        updateDropdownLabels();
        rmData = RealMadrid.cached(spSel);
        fillRealMadrid();
        fillSports();
        fillBuzz();
        loadRealMadrid(true);
        loadBuzz(true);
    }

    // ================================================================== Backgrounds (Tinted Blur + 100% Blur)

    private void applyHeroBackground(final String url, final int fallbackGlow) {
        final String key = url != null ? url : ("fallback:" + (spSel != null ? spSel.cacheKey() : ""));
        if (key.equals(bgLoadedKey)) return;
        bgLoadedKey = key;
        final int token = ++bgToken;
        final int heroH = U.H;

        if (url != null && url.startsWith("asset://")) {
            final String assetName = url.substring("asset://".length());
            U.IO.execute(() -> {
                Bitmap bm = null;
                try (InputStream is = getAssets().open(assetName)) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                    bm = BitmapFactory.decodeStream(is, null, o);
                } catch (Throwable ignored) {}
                final Bitmap fbm = bm;
                final boolean bt = heroBlackTint();
                Integer ext = fbm != null ? ArtColor.extract(fbm) : null;
                final int glow = ext != null ? ArtColor.asGlow(ext) : V.cinemaAccent();
                final int bw = U.lowRam(this) ? 240 : 320, bh = U.lowRam(this) ? 135 : 180;
                final Bitmap sh = fbm != null
                        ? bakeTintedBlur(fbm, bw, bh, V.BG, glow, bt)
                        : bakeGradient(Math.max(320, U.W / 2), Math.max(180, heroH / 2), V.BG, glow);
                U.MAIN.post(() -> {
                    if (token != bgToken) return;
                    currentSportsBm = fbm;
                    currentSportsGlow = glow;
                    if (fbm != null) setGlassBackdrop(fbm);
                    if (heroBg != null && fbm != null) heroBg.setImageBitmap(fbm);
                    if (heroShade != null && sh != null) heroShade.setImageBitmap(sh);
                    refreshPage2Bg();
                });
            });
            return;
        }

        if (!TextUtils.isEmpty(url)) {
            Img.load(this, url, HomeActivity.WALL_W, bm -> {
                if (token != bgToken) return;
                if (bm != null) {
                    if (heroBg != null) heroBg.setImageBitmap(bm);
                    final boolean bt = heroBlackTint();
                    U.IO.execute(() -> {
                        Integer ext = ArtColor.extract(bm);
                        final int glow = ext != null ? ArtColor.asGlow(ext) : fallbackGlow;
                        final int bw = U.lowRam(this) ? 240 : 320, bh = U.lowRam(this) ? 135 : 180;
                        final Bitmap sh = bakeTintedBlur(bm, bw, bh, V.BG, glow, bt);
                        U.MAIN.post(() -> {
                            if (token != bgToken) return;
                            currentSportsBm = bm;
                            currentSportsGlow = glow;
                            setGlassBackdrop(bm);
                            if (heroShade != null && sh != null) heroShade.setImageBitmap(sh);
                            refreshPage2Bg();
                        });
                    });
                } else {
                    bakeGradientFallback(token, heroH, fallbackGlow);
                }
            });
        } else {
            bakeGradientFallback(token, heroH, fallbackGlow);
        }
    }

    private void bakeGradientFallback(final int token, final int heroH, final int glowColor) {
        currentSportsBm = null;
        currentSportsGlow = glowColor;
        if (heroBg != null) heroBg.setImageDrawable(null);
        U.IO.execute(() -> {
            final Bitmap sh = bakeGradient(Math.max(320, U.W / 2), Math.max(180, heroH / 2), V.BG, glowColor);
            U.MAIN.post(() -> {
                if (token != bgToken) return;
                if (heroShade != null && sh != null) heroShade.setImageBitmap(sh);
                if (page2Bg != null && sh != null) page2Bg.setImageBitmap(sh);
            });
        });
    }

    private void refreshPage2Bg() {
        if (page2Bg == null || currentSportsBm == null || currentSportsBm.isRecycled()) return;
        final Bitmap src = currentSportsBm;
        final Integer glow = currentSportsGlow;
        final boolean bt = heroBlackTint();
        final int tok = ++page2BgToken;
        U.IO.execute(() -> {
            final int bw = U.lowRam(this) ? 240 : 320, bh = U.lowRam(this) ? 135 : 180;
            final Bitmap blurred = bakeFullBlur(src, bw, bh, V.BG, glow, bt);
            U.MAIN.post(() -> {
                if (tok == page2BgToken && page2Bg != null && blurred != null) page2Bg.setImageBitmap(blurred);
            });
        });
    }

    // ================================================================== Data Load & Render

    private int rmLoadSeq = 0;

    private void loadRealMadrid(boolean force) {
        if (spSel == null) spSel = RealMadrid.saved(this);
        rmAt = System.currentTimeMillis();
        final int seq = ++rmLoadSeq;
        RealMadrid.load(this, spSel, force, d -> {
            if (seq != rmLoadSeq || spSel == null) return;
            rmData = d;
            updateDropdownLabels();
            fillRealMadrid();
            loadBuzz(false);
        });
    }

    private void loadSports(boolean force) {
        sportsAt = System.currentTimeMillis();
        SportsHub.load(this, force, r -> {
            sportsData = r;
            fillSports();
        });
    }

    private void loadBuzz(boolean force) {
        if (spSel == null) spSel = RealMadrid.saved(this);
        buzzAt = System.currentTimeMillis();
        final String reqKey = TeamBuzz.queryKey(spSel);
        TeamBuzz.load(spSel, force, list -> {
            if (spSel == null || !reqKey.equals(TeamBuzz.queryKey(spSel))) return;
            buzzData = list != null ? list : new ArrayList<>();
            fillBuzz();
        });
    }

    private void fillRealMadrid() {
        if (titleTv == null) return;
        if (spSel == null) spSel = RealMadrid.saved(this);
        updateDropdownLabels();
        RealMadrid.Data d = rmData != null ? rmData : RealMadrid.cached(spSel);
        String teamName = !TextUtils.isEmpty(spSel.teamName) ? spSel.teamName : RealMadrid.DEFAULT_TEAM_NAME;
        RealMadrid.Fixture nx0 = d != null ? d.nextMatch() : null;
        String teamLogo = (nx0 != null && !TextUtils.isEmpty(nx0.teamLogo)) ? nx0.teamLogo
                : (d != null && !TextUtils.isEmpty(d.teamLogo)) ? d.teamLogo : spSel.teamLogo;

        if (!TextUtils.isEmpty(teamLogo)) {
            Img.load(this, teamLogo, V.dp(48), bm -> { if (bm != null && teamCrest != null) teamCrest.setImageBitmap(bm); });
        } else if (teamCrest != null) {
            teamCrest.setImageDrawable(null);
        }

        String bgUrl = (d != null && !TextUtils.isEmpty(d.heroBgUrl)) ? d.heroBgUrl : RealMadrid.sportAssetBg(spSel);
        applyHeroBackground(bgUrl, V.cinemaAccent());

        boolean isMotor = spSel.isMotorsport();
        if (vsTv != null) vsTv.setVisibility(isMotor ? View.GONE : View.VISIBLE);
        if (oppCrest != null) oppCrest.setVisibility(isMotor ? View.GONE : View.VISIBLE);
        if (teamCrest != null) teamCrest.setVisibility(isMotor && TextUtils.isEmpty(teamLogo) ? View.GONE : View.VISIBLE);
        if (btnText != null) setMeasuredLabel(btnText, isMotor ? "Open Race in Nuvio" : "Open Match in Nuvio", V.dp(220));

        if (d != null && d.nextMatch() != null) {
            RealMadrid.Fixture nx = d.nextMatch();
            kickerTv.setText(nx.live ? (nx.isRace ? "\u25cf LIVE RACE" : "\u25cf LIVE NOW")
                    : (nx.isRace ? "NEXT RACE" : "NEXT MATCH"));
            kickerTv.setTextColor(nx.live ? 0xFFFF5252 : V.cinemaAccent());
            if (!U.lowRam(this)) kickerTv.setShadowLayer(V.dpf(6), 0, V.dpf(1), 0xB3000000);
            titleTv.setText(nx.heroTitle());
            metaTv.setText(nx.heroMeta());
            compChip.setText(!TextUtils.isEmpty(nx.league) ? nx.league : teamName);
            if (!nx.isRace && !TextUtils.isEmpty(nx.opponentLogo)) {
                Img.load(this, nx.opponentLogo, V.dp(48), bm -> { if (bm != null && oppCrest != null) oppCrest.setImageBitmap(bm); });
            } else if (oppCrest != null) {
                oppCrest.setImageDrawable(null);
            }
        } else {
            kickerTv.setText(isMotor ? "NEXT RACE" : "NEXT MATCH");
            kickerTv.setTextColor(V.cinemaAccent());
            titleTv.setText(teamName);
            RealMadrid.League lg = RealMadrid.findLeague(spSel.sport, spSel.leagueSlug);
            compChip.setText(lg.name);
            metaTv.setText(d == null ? "Loading " + teamName + " schedule\u2026" : "No upcoming event scheduled right now");
            if (oppCrest != null) oppCrest.setImageDrawable(null);
        }

        boolean hasTeamCal = false;
        if (d != null && d.calendar != null) {
            for (RealMadrid.Fixture cf : d.calendar) {
                if (cf != null && cf.forSelectedTeam) { hasTeamCal = true; break; }
            }
        }
        String calChipName = (d != null && d.calendar != null && !d.calendar.isEmpty() && !hasTeamCal)
                ? RealMadrid.findLeague(spSel.sport, spSel.leagueSlug).name : teamName;
        fillCalendarCol(d != null ? d.calendar : null, calChipName, d != null ? d.calendarTitle : (isMotor ? "Race Calendar" : "Match Calendar"));
        String t1 = d != null ? d.primaryTableTitle : RealMadrid.findLeague(spSel.sport, spSel.leagueSlug).name + " Table";
        String t2 = d != null ? d.secondaryTableTitle : "Standings";
        fillStandingCol(colPrimary, t1, d != null ? d.primaryTable : null, d != null ? d.rankIn(d.primaryTable) : 0, d, false);
        fillStandingCol(colSecondary, t2, d != null ? d.secondaryTable : null, d != null ? d.rankIn(d.secondaryTable) : 0, d, true);
    }

    private void fillCalendarCol(List<RealMadrid.Fixture> list, String teamName, String calTitle) {
        if (colCalendar == null) return;
        colCalendar.removeAllViews();
        LinearLayout head = U.row(this);
        head.addView(V.text(this, calTitle, 12.5f, 800, V.TEXT), new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        TextView chip = V.caps(this, teamName, 7.5f, V.TEXT);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMaxWidth(V.dp(115));
        chip.setPadding(V.dp(9), V.dp(3), V.dp(9), V.dp(3));
        chip.setBackground(V.shape(V.GLASS_STRONG, 10, V.LINE));
        head.addView(chip);
        colCalendar.addView(head, lp(U.MATCH, U.WRAP, 0, 0, 0, 7));

        if (list == null || list.isEmpty()) {
            colCalendar.addView(V.dim(V.text(this, rmData == null ? "Loading schedule\u2026" : "No upcoming events right now", 10, 500, V.TEXT), 0.65f));
            return;
        }
        int shown = 0;
        for (RealMadrid.Fixture f : list) {
            if (shown >= 5) break;
            LinearLayout row = U.row(this);
            row.setPadding(V.dp(7), V.dp(3.5f), V.dp(7), V.dp(3.5f));
            if (shown == 0) row.setBackground(V.shape(U.alpha(V.cinemaAccent(), 0.22f), 10, U.alpha(V.cinemaAccent(), 0.50f)));
            if (!f.isRace) {
                final ImageView crest = V.image(this, ImageView.ScaleType.FIT_CENTER);
                row.addView(crest, new LinearLayout.LayoutParams(V.dp(15), V.dp(15)));
                if (!TextUtils.isEmpty(f.opponentLogo)) {
                    Img.load(this, f.opponentLogo, V.dp(30), bm -> { if (bm != null) crest.setImageBitmap(bm); });
                }
            }
            String rowLabel = f.isRace ? f.opponent : (!f.forSelectedTeam ? f.heroTitle() : ((f.home ? "vs " : "@ ") + f.opponent));
            TextView opp = V.text(this, rowLabel, 10, shown == 0 ? 700 : 600, V.TEXT);
            V.ellipsize(opp);
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
            olp.leftMargin = f.isRace ? 0 : V.dp(6);
            olp.rightMargin = V.dp(6);
            row.addView(opp, olp);

            TextView lg = V.caps(this, f.leagueShort, 6.8f, "UCL".equals(f.leagueShort) ? 0xFF8FD3FF : U.alpha(V.TEXT, 0.72f));
            lg.setSingleLine(true);
            row.addView(lg, lp(U.WRAP, U.WRAP, 0, 0, 6, 0));

            String dt = f.live ? "LIVE" : (f.dateLabel != null ? f.dateLabel : "");
            TextView dtTv = V.dim(V.text(this, dt, 9, 600, f.live ? 0xFFFF5252 : V.TEXT), f.live ? 1f : 0.75f);
            dtTv.setSingleLine(true);
            row.addView(dtTv);
            colCalendar.addView(row, lp(U.MATCH, U.WRAP, 0, 1, 0, 1));
            shown++;
        }
        String unit = (spSel != null && spSel.isMotorsport()) ? "races" : "matches";
        TextView foot = V.dim(V.text(this, "Press OK for full calendar (" + list.size() + " " + unit + ")", 8, 500, V.TEXT), 0.55f);
        colCalendar.addView(foot, lp(U.WRAP, U.WRAP, 4, 5, 0, 0));
    }

    private void fillStandingCol(LinearLayout box, String title, List<RealMadrid.Standing> table, int teamRank, RealMadrid.Data meta, boolean secondary) {
        if (box == null) return;
        box.removeAllViews();
        LinearLayout head = U.row(this);
        TextView tTv = V.text(this, title, 12.5f, 800, V.TEXT);
        V.ellipsize(tTv);
        head.addView(tTv, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        if (teamRank > 0 && spSel != null) {
            TextView chip = V.caps(this, spSel.shortTeamTag() + " #" + teamRank, 7.5f, V.INK);
            chip.setSingleLine(true);
            chip.setPadding(V.dp(9), V.dp(3), V.dp(9), V.dp(3));
            chip.setBackground(V.shape(V.TEXT, 10, 0));
            head.addView(chip);
        }
        box.addView(head, lp(U.MATCH, U.WRAP, 0, 0, 0, 6));

        if (table == null || table.isEmpty()) {
            box.addView(V.dim(V.text(this, meta == null ? "Loading table\u2026" : "Standings unavailable off-season", 10, 500, V.TEXT), 0.65f));
            return;
        }
        String entH = (secondary && meta != null && !TextUtils.isEmpty(meta.secondaryEntityHead))
                ? meta.secondaryEntityHead : (meta != null ? meta.entityHead : "Club");
        String h1 = meta != null ? meta.col1Head : "P";
        String h2 = meta != null ? meta.col2Head : "GD";
        String h3 = meta != null ? meta.col3Head : "PTS";

        LinearLayout ch = U.row(this);
        ch.setPadding(V.dp(7), 0, V.dp(7), V.dp(3));
        ch.addView(tableCell("#", 20, Gravity.START, 8, 600, U.alpha(V.TEXT, 0.55f)));
        TextView clubH = V.dim(V.caps(this, entH, 7.5f, V.TEXT), 0.55f);
        ch.addView(clubH, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        ch.addView(tableCell(h1, 22, Gravity.END, 8, 600, U.alpha(V.TEXT, 0.55f)));
        ch.addView(tableCell(h2, 28, Gravity.END, 8, 600, U.alpha(V.TEXT, 0.55f)));
        ch.addView(tableCell(h3, 32, Gravity.END, 8, 700, U.alpha(V.TEXT, 0.7f)));
        box.addView(ch);

        List<RealMadrid.Standing> pick = new ArrayList<>();
        boolean hasMine = false;
        for (int i = 0; i < Math.min(5, table.size()); i++) {
            RealMadrid.Standing s = table.get(i);
            pick.add(s);
            if (s.isSelected) hasMine = true;
        }
        if (!hasMine) {
            for (RealMadrid.Standing s : table) if (s.isSelected) { pick.set(pick.size() - 1, s); break; }
        }
        for (RealMadrid.Standing s : pick) {
            LinearLayout r = U.row(this);
            r.setPadding(V.dp(7), V.dp(3.5f), V.dp(7), V.dp(3.5f));
            if (s.isSelected) r.setBackground(V.shape(U.alpha(V.cinemaAccent(), 0.22f), 10, U.alpha(V.cinemaAccent(), 0.50f)));
            r.addView(tableCell(String.valueOf(s.rank), 20, Gravity.START, 9.5f, s.isSelected ? 800 : 600,
                    s.isSelected ? V.TEXT : U.alpha(V.TEXT, 0.72f)));
            if (!TextUtils.isEmpty(s.logo)) {
                final ImageView crest = V.image(this, ImageView.ScaleType.FIT_CENTER);
                r.addView(crest, lp(V.dp(14), V.dp(14), 0, 0, 5, 0));
                Img.load(this, s.logo, V.dp(28), bm -> { if (bm != null) crest.setImageBitmap(bm); });
            }
            TextView name = V.text(this, s.name, 9.8f, s.isSelected ? 800 : 500, s.isSelected ? V.TEXT : U.alpha(V.TEXT, 0.9f));
            V.ellipsize(name);
            r.addView(name, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
            r.addView(tableCell(s.col1, 22, Gravity.END, 9, 500, U.alpha(V.TEXT, 0.75f)));
            r.addView(tableCell(s.col2, 28, Gravity.END, 9, 500, U.alpha(V.TEXT, 0.75f)));
            r.addView(tableCell(s.col3, 32, Gravity.END, 9.8f, 800, V.TEXT));
            box.addView(r, lp(U.MATCH, U.WRAP, 0, 1, 0, 1));
        }
        TextView foot = V.dim(V.text(this, "Press OK for full " + table.size() + "-entry table", 8, 500, V.TEXT), 0.55f);
        box.addView(foot, lp(U.WRAP, U.WRAP, 4, 5, 0, 0));
    }

    private void fillSports() {
        if (sportsRow == null) return;
        sportsRow.removeAllViews();
        SportsHub.Result raw = sportsData != null ? sportsData : SportsHub.cached();
        SportsHub.Result r = (raw != null && spSel != null)
                ? SportsHub.prioritize(raw, spSel.sport, spSel.teamName) : raw;
        int cw = V.dp(188), ch = V.dp(78);
        if (r == null || r.matches.isEmpty()) {
            sportsSub.setText(sportsAt == 0 ? "Loading live & upcoming matches\u2026" : "No matches right now \u00b7 check back soon");
        } else {
            StringBuilder sb = new StringBuilder();
            if (r.liveCount > 0) sb.append(r.liveCount).append(" live");
            if (r.upcomingCount > 0) {
                if (sb.length() > 0) sb.append(" \u00b7 ");
                sb.append(r.upcomingCount).append(" upcoming");
            }
            sb.append(" \u00b7 opens in Nuvio");
            sportsSub.setText(sb.toString());

            for (final SportsHub.Match m : r.matches) {
                final GlowCard card = new GlowCard(this, 16);
                card.setLayoutParams(new LinearLayout.LayoutParams(cw, ch));
                card.setCardBackground(m.live ? Finish.card(card.body, V.dpf(16), false, V.shape(0x40FF5252, 16, 0x44FF7A7A)) : Finish.card(card.body, V.dpf(16), false, Glass.frosted(card.body, V.dpf(16), false, V.shape(0x1CFFFFFF, 16, 0x24FFFFFF))));

                LinearLayout body = U.col(this);
                body.setPadding(V.dp(10), V.dp(6), V.dp(10), V.dp(6));

                LinearLayout top = U.row(this);
                TextView badge = V.caps(this, m.badgeText(), 7.5f, m.live ? 0xFFFFFFFF : U.alpha(V.TEXT, 0.9f));
                badge.setSingleLine(true);
                badge.setPadding(V.dp(6), V.dp(2), V.dp(6), V.dp(2));
                badge.setBackground(V.shape(m.live ? 0xFFE53935 : 0x26FFFFFF, 6, 0));
                top.addView(badge, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
                String lg = !TextUtils.isEmpty(m.league) ? m.league : (m.category != null ? m.category.toUpperCase(Locale.ROOT) : "");
                TextView lgTv = V.dim(V.text(this, lg, 8.5f, 600, V.TEXT), 0.72f);
                V.ellipsize(lgTv);
                lgTv.setGravity(Gravity.END);
                LinearLayout.LayoutParams lgLp = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
                lgLp.leftMargin = V.dp(6);
                top.addView(lgTv, lgLp);
                body.addView(top, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

                LinearLayout logos = U.row(this);
                logos.setGravity(Gravity.CENTER);
                if (!TextUtils.isEmpty(m.team1) && !TextUtils.isEmpty(m.team2)) {
                    logos.addView(teamBadge(m.logo1, m.team1, 26));
                    TextView vs = V.dim(V.text(this, "vs", 9, 700, V.TEXT), 0.55f);
                    logos.addView(vs, lp(U.WRAP, U.WRAP, 9, 0, 9, 0));
                    logos.addView(teamBadge(m.logo2, m.team2, 26));
                } else {
                    String singleLogo = !TextUtils.isEmpty(m.leagueBadge) ? m.leagueBadge : m.logo1;
                    logos.addView(teamBadge(singleLogo, m.title, 28));
                }
                LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(U.MATCH, 0, 1f);
                midLp.topMargin = V.dp(3);
                body.addView(logos, midLp);

                TextView tTv = V.text(this, m.title, 10.5f, 700, V.TEXT);
                V.ellipsize(tTv);
                tTv.setGravity(Gravity.CENTER);
                body.addView(tTv, lp(U.MATCH, U.WRAP, 0, 2, 0, 0));
                card.body.addView(body, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

                card.setContentDescription(m.title);
                card.setOnFocusChangeListener((v, has) -> {
                    card.animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f)
                            .setDuration(U.lowRam(this) ? 65 : 160).setInterpolator(new DecelerateInterpolator()).withLayer().start();
                    card.setGlowFocused(has);
                });
                card.setOnClickListener(v -> SportsHub.open(this, m));
                addToRow(sportsRow, card);
            }
        }

        if (!SportsHub.hasAddon(this)) {
            final GlowCard setup = new GlowCard(this, 16);
            setup.setLayoutParams(new LinearLayout.LayoutParams(V.dp(152), ch));
            setup.setCardBackground(Finish.card(setup.body, V.dpf(16), false, Glass.frosted(setup.body, V.dpf(16), false, V.shape(0x1CFFFFFF, 16, 0x24FFFFFF))));
            LinearLayout sc = U.col(this);
            sc.setGravity(Gravity.CENTER);
            sc.setPadding(V.dp(12), V.dp(8), V.dp(12), V.dp(8));
            sc.addView(V.caps(this, "Nuvio Add-on", 8, V.cinemaAccent()));
            TextView st = V.text(this, "Install Live Sports", 11, 700, V.TEXT);
            st.setGravity(Gravity.CENTER);
            sc.addView(st, lp(U.WRAP, U.WRAP, 0, 4, 0, 0));
            TextView ss = V.dim(V.text(this, "nuviosports.xyz \u00b7 One-click in Nuvio", 9, 500, V.TEXT), 0.65f);
            ss.setGravity(Gravity.CENTER);
            sc.addView(ss, lp(U.WRAP, U.WRAP, 0, 3, 0, 0));
            setup.body.addView(sc, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            setup.setOnFocusChangeListener((v, has) -> {
                setup.animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f)
                        .setDuration(U.lowRam(this) ? 65 : 160).setInterpolator(new DecelerateInterpolator()).withLayer().start();
                setup.setGlowFocused(has);
            });
            setup.setOnClickListener(v -> {
                SportsHub.installAddon(this);
                fillSports();
            });
            addToRow(sportsRow, setup);
        }
        wireFocus();
    }

    private void fillBuzz() {
        if (buzzRow == null) return;
        buzzRow.removeAllViews();
        if (spSel == null) spSel = RealMadrid.saved(this);
        String team = TextUtils.isEmpty(spSel.teamName) ? RealMadrid.DEFAULT_TEAM_NAME : spSel.teamName;
        String key = TeamBuzz.queryKey(spSel);
        List<TeamBuzz.Video> list = !buzzData.isEmpty() ? buzzData : TeamBuzz.cached(key);
        if (list == null || list.isEmpty()) {
            if (buzzSub != null) buzzSub.setText(buzzAt == 0 ? "Loading " + team + " on YouTube\u2026" : "Latest on YouTube \u00b7 " + team);
            return;
        }
        if (buzzSub != null) buzzSub.setText("Latest on YouTube \u00b7 " + team);

        int cw = V.dp(186), ch = V.dp(104);
        for (final TeamBuzz.Video vid : list) {
            final GlowCard card = new GlowCard(this, 16);
            card.setLayoutParams(new LinearLayout.LayoutParams(cw, ch));
            card.setCardBackground(Finish.card(card.body, V.dpf(16), false, Glass.frosted(card.body, V.dpf(16), false, V.shape(0x1CFFFFFF, 16, 0x24FFFFFF))));

            final ImageView thumb = V.image(this, ImageView.ScaleType.CENTER_CROP);
            card.body.addView(thumb, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            if (!TextUtils.isEmpty(vid.thumb)) {
                Img.load(this, vid.thumb, cw, bm -> { if (bm != null) thumb.setImageBitmap(bm); });
            }

            View scrimV = Ui.gradient(this, GradientDrawable.Orientation.TOP_BOTTOM, 0x00000000, 0xEB07090F);
            card.body.addView(scrimV, U.flp(U.MATCH, V.dp(66), Gravity.BOTTOM));

            if (!TextUtils.isEmpty(vid.duration)) {
                TextView dur = V.text(this, vid.duration, 8, 700, V.TEXT);
                dur.setSingleLine(true);
                dur.setPadding(V.dp(6), V.dp(2), V.dp(6), V.dp(2));
                dur.setBackground(V.shape(0xB30A0C12, 8, 0));
                FrameLayout.LayoutParams dlp = U.flp(U.WRAP, U.WRAP, Gravity.TOP | Gravity.END);
                dlp.setMargins(0, V.dp(7), V.dp(7), 0);
                card.body.addView(dur, dlp);
            }

            LinearLayout tx = U.col(this);
            tx.setPadding(V.dp(9), 0, V.dp(9), V.dp(7));
            TextView tTv = V.text(this, vid.title, 9.5f, 700, V.TEXT);
            tTv.setMaxLines(2);
            tTv.setEllipsize(TextUtils.TruncateAt.END);
            tTv.setLineSpacing(V.dpf(1), 1f);
            tx.addView(tTv);
            String m = vid.meta();
            if (!TextUtils.isEmpty(m)) {
                TextView mTv = V.dim(V.text(this, m, 8, 500, V.TEXT), 0.78f);
                V.ellipsize(mTv);
                tx.addView(mTv, lp(U.MATCH, U.WRAP, 0, 2, 0, 0));
            }
            card.body.addView(tx, U.flp(U.MATCH, U.WRAP, Gravity.BOTTOM));

            card.setContentDescription(vid.title);
            card.setOnFocusChangeListener((v, has) -> {
                card.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f)
                        .setDuration(U.lowRam(this) ? 65 : 160).setInterpolator(new DecelerateInterpolator()).withLayer().start();
                card.setGlowFocused(has);
            });
            card.setOnClickListener(v -> TeamBuzz.open(this, vid));
            addToRow(buzzRow, card);
        }
    }

    // ================================================================== Modals & Actions

    private void showFullCalendar() {
        RealMadrid.Data d = rmData != null ? rmData : RealMadrid.cached(spSel);
        if (d == null || d.calendar.isEmpty()) return;
        String[] lines = new String[d.calendar.size()];
        for (int i = 0; i < d.calendar.size(); i++) {
            RealMadrid.Fixture f = d.calendar.get(i);
            String prefix = f.isRace ? "" : (f.home ? "vs " : "@ ");
            lines[i] = prefix + f.opponent + "  \u00b7  " + f.leagueShort
                    + (f.fullDateLabel != null ? "  \u00b7  " + f.fullDateLabel : "");
        }
        String team = spSel != null && !TextUtils.isEmpty(spSel.teamName) ? spSel.teamName : "Team";
        glassMenu.show(team + " \u00b7 " + d.calendarTitle, lines, which -> openTeamMatch());
    }

    private void showFullTable(String title, List<RealMadrid.Standing> table, RealMadrid.Data meta) {
        if (table == null || table.isEmpty()) return;
        String h1 = meta != null ? meta.col1Head : "P";
        String h2 = meta != null ? meta.col2Head : "GD";
        String h3 = meta != null ? meta.col3Head : "PTS";
        String[] lines = new String[table.size()];
        for (int i = 0; i < table.size(); i++) {
            RealMadrid.Standing s = table.get(i);
            lines[i] = String.format(Locale.US, "%2d.  %s%s  \u2014  %s:%s  %s:%s  %s:%s",
                    s.rank, s.isSelected ? "\u2605 " : "", s.name, h1, s.col1, h2, s.col2, h3, s.col3);
        }
        glassMenu.show(title, lines, which -> {});
    }

    private void openTeamMatch() {
        SportsHub.Result sr = sportsData != null ? sportsData : SportsHub.cached();
        if (sr == null) {
            SportsHub.load(this, false, r -> {
                sportsData = r;
                if (!openMatchingStream(r)) Apps.launchPackage(this, U.nuvioPkg(this));
            });
            return;
        }
        if (!openMatchingStream(sr)) {
            Apps.launchPackage(this, U.nuvioPkg(this));
        }
    }

    private boolean openMatchingStream(SportsHub.Result sr) {
        if (sr == null) return false;
        List<SportsHub.Match> pool = !sr.allMatches.isEmpty() ? sr.allMatches : sr.matches;
        if (pool == null || pool.isEmpty()) return false;
        String teamLow = (spSel != null && !TextUtils.isEmpty(spSel.teamName))
                ? spSel.teamName.toLowerCase(Locale.ROOT) : RealMadrid.DEFAULT_TEAM_NAME.toLowerCase(Locale.ROOT);
        String[] parts = teamLow.split("\\s+");
        String shortTok = parts.length > 1 && parts[parts.length - 1].length() >= 4 ? parts[parts.length - 1] : null;
        RealMadrid.Fixture nx = rmData != null ? rmData.nextMatch() : null;
        String homeLow = (nx != null && !TextUtils.isEmpty(nx.teamName)) ? nx.teamName.toLowerCase(Locale.ROOT) : null;
        String awayLow = (nx != null && !TextUtils.isEmpty(nx.opponent)) ? nx.opponent.toLowerCase(Locale.ROOT) : null;
        for (SportsHub.Match m : pool) {
            if (m.title == null) continue;
            String mt = m.title.toLowerCase(Locale.ROOT);
            if (homeLow != null && awayLow != null && containsWord(mt, homeLow) && containsWord(mt, awayLow)) {
                SportsHub.open(this, m);
                return true;
            }
        }
        for (SportsHub.Match m : pool) {
            if (m.title == null) continue;
            String mt = m.title.toLowerCase(Locale.ROOT);
            if (containsWord(mt, teamLow) || (shortTok != null && containsWord(mt, shortTok))) {
                SportsHub.open(this, m);
                return true;
            }
        }
        return false;
    }

    private static boolean containsWord(String text, String word) {
        if (TextUtils.isEmpty(text) || TextUtils.isEmpty(word)) return false;
        return java.util.regex.Pattern.compile("(?<![a-z0-9])" + java.util.regex.Pattern.quote(word) + "(?![a-z0-9])")
                .matcher(text).find();
    }

    // ================================================================== UI Helpers

    private TextView header(LinearLayout parent, String title) {
        LinearLayout h = U.row(this);
        h.setPadding(V.dp(EDGE), 0, V.dp(EDGE), V.dp(6));
        h.addView(V.text(this, title, 14, 700, V.TEXT));
        TextView sub = V.dim(V.text(this, "", 10.5f, 500, V.TEXT), 0.55f);
        h.addView(sub, lp(U.WRAP, U.WRAP, 12, 0, 0, 0));
        parent.addView(h);
        return sub;
    }

    private LinearLayout makeRow(LinearLayout parent, float spacingDp) {
        HorizontalScrollView hs = new HomeActivity.AnchoredRow(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipChildren(false);
        hs.setClipToPadding(false);
        hs.setFocusable(false);
        LinearLayout r = U.row(this);
        r.setPadding(V.dp(EDGE), V.dp(8), V.dp(EDGE), V.dp(10));
        r.setClipChildren(false);
        r.setClipToPadding(false);
        r.setTag(spacingDp);
        hs.addView(r);
        parent.addView(hs, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
        return r;
    }

    private void addToRow(LinearLayout r, View v) {
        float sp = (Float) r.getTag();
        if (v.getId() == View.NO_ID) v.setId(View.generateViewId());
        LinearLayout.LayoutParams p = v.getLayoutParams() instanceof LinearLayout.LayoutParams
                ? (LinearLayout.LayoutParams) v.getLayoutParams()
                : new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        p.rightMargin = V.dp(sp);
        r.addView(v, p);
    }

    private FrameLayout teamBadge(String url, String teamName, float sizeDp) {
        int px = V.dp(sizeDp);
        FrameLayout box = new FrameLayout(this);
        box.setLayoutParams(new LinearLayout.LayoutParams(px, px));
        box.setBackground(V.shape(0x1EFFFFFF, sizeDp / 2f, 0));
        final TextView fb = V.text(this, SportsHub.initials(teamName), 9.5f, 800, U.alpha(V.TEXT, 0.85f));
        fb.setGravity(Gravity.CENTER);
        box.addView(fb, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        if (!TextUtils.isEmpty(url)) {
            final ImageView iv = V.image(this, ImageView.ScaleType.FIT_CENTER);
            int pad = V.dp(3);
            iv.setPadding(pad, pad, pad, pad);
            box.addView(iv, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
            Img.load(this, url, V.dp(48), bm -> {
                if (bm != null) {
                    iv.setImageBitmap(bm);
                    fb.setVisibility(View.GONE);
                }
            });
        }
        return box;
    }

    private TextView tableCell(String text, float wDp, int gravity, float sp, int weight, int color) {
        TextView tv = V.text(this, text == null ? "" : text, sp, weight, color);
        tv.setSingleLine(true);
        tv.setGravity(gravity);
        tv.setLayoutParams(new LinearLayout.LayoutParams(V.dp(wDp), U.WRAP));
        return tv;
    }

    private View focusRing() {
        View ring = new View(this);
        GradientDrawable rg = V.shape(0, 12, 0);
        rg.setStroke(V.dp(2), V.TEXT);
        ring.setBackground(new android.graphics.drawable.InsetDrawable(rg, V.dp(1)));
        ring.setAlpha(0f);
        return ring;
    }

    private View space(float dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, V.dp(dp)));
        return v;
    }

    private View firstChild(ViewGroup g) {
        return (g != null && g.getChildCount() > 0) ? g.getChildAt(0) : null;
    }

    private static boolean isDescendant(ViewGroup parent, View v) {
        if (parent == null || v == null) return false;
        View cur = v;
        while (cur != null) {
            if (cur == parent) return true;
            cur = cur.getParent() instanceof View ? (View) cur.getParent() : null;
        }
        return false;
    }

    private static LinearLayout.LayoutParams lp(int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(V.dp(l), V.dp(t), V.dp(r), V.dp(b));
        return p;
    }

    // ------------------------------------------------------------------ Glass.Source & GlowCard & Shade helpers

    private void setGlassBackdrop(Bitmap bm) {
        if (bm == null || bm.isRecycled()) return;
        currentSportsBm = bm;
        Glass.setSource(this);
        Glass.start();
        Glass.markDirty();
    }

    @Override public boolean capture(Bitmap dst, android.graphics.Canvas canvas) {
        if (currentSportsBm == null || currentSportsBm.isRecycled()) return false;
        int sw = currentSportsBm.getWidth(), sh = currentSportsBm.getHeight();
        int dw = dst.getWidth(), dh = dst.getHeight();
        if (sw <= 0 || sh <= 0 || dw <= 0 || dh <= 0) return false;
        float srcAsp = sw / (float) sh, dstAsp = dw / (float) dh;
        android.graphics.Rect sr;
        if (srcAsp > dstAsp) {
            int cw = Math.round(sh * dstAsp);
            int x0 = (sw - cw) / 2;
            sr = new android.graphics.Rect(x0, 0, x0 + cw, sh);
        } else {
            int ch = Math.round(sw / dstAsp);
            int y0 = (sh - ch) / 2;
            sr = new android.graphics.Rect(0, y0, sw, y0 + ch);
        }
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(currentSportsBm, sr, new android.graphics.Rect(0, 0, dw, dh), p);
        return true;
    }

    private static final class GlowCard extends FrameLayout {
        final FrameLayout body;
        private final View ring;
        private final int pad;

        GlowCard(android.content.Context c, float radiusDp) {
            super(c);
            this.pad = V.dp(3);
            setFocusable(true);
            setFocusableInTouchMode(true);
            setClipChildren(false);
            setClipToPadding(false);
            body = new FrameLayout(c);
            V.round(body, radiusDp);
            addView(body, new LayoutParams(U.MATCH, U.WRAP));
            ring = new View(c);
            ring.setBackground(V.focusRing(radiusDp + 3f, 1.5f));
            ring.setAlpha(0f);
            addView(ring, new LayoutParams(0, 0));
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int wMode = MeasureSpec.getMode(wSpec), wSize = MeasureSpec.getSize(wSpec);
            int hMode = MeasureSpec.getMode(hSpec), hSize = MeasureSpec.getSize(hSpec);
            int bwSpec = wMode == MeasureSpec.UNSPECIFIED ? wSpec : MeasureSpec.makeMeasureSpec(Math.max(0, wSize - pad * 2), wMode);
            int bhSpec = hMode == MeasureSpec.UNSPECIFIED ? hSpec : MeasureSpec.makeMeasureSpec(Math.max(0, hSize - pad * 2), hMode);
            body.measure(bwSpec, bhSpec);
            int mw = resolveSize(body.getMeasuredWidth() + pad * 2, wSpec);
            int mh = resolveSize(body.getMeasuredHeight() + pad * 2, hSpec);
            int bw = Math.max(0, mw - pad * 2), bh = Math.max(0, mh - pad * 2);
            if (body.getMeasuredWidth() != bw || body.getMeasuredHeight() != bh) {
                body.measure(MeasureSpec.makeMeasureSpec(bw, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(bh, MeasureSpec.EXACTLY));
            }
            ring.measure(MeasureSpec.makeMeasureSpec(mw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(mh, MeasureSpec.EXACTLY));
            setMeasuredDimension(mw, mh);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l, h = b - t;
            body.layout(pad, pad, Math.max(pad, w - pad), Math.max(pad, h - pad));
            ring.layout(0, 0, w, h);
        }

        void setCardBackground(android.graphics.drawable.Drawable d) {
            body.setBackground(d);
        }

        void setGlowFocused(boolean has) {
            ring.animate().cancel();
            ring.animate().alpha(has ? 1f : 0f).setDuration(U.lowRam(getContext()) ? 65 : V.FOCUS_MS).start();
        }
    }

    private static final float[] BH_STOPS = {0f, 0.25f, 0.50f, 0.68f, 0.85f, 1f};
    private static final float[] BH_ALPHA = {0.92f, 0.72f, 0.42f, 0.16f, 0.03f, 0f};
    private static final float[] BV_STOPS = {0f, 0.16f, 0.44f, 0.66f, 0.86f, 1f};
    private static final float[] BV_ALPHA = {0.22f, 0f, 0f, 0.24f, 0.66f, 0.96f};
    private static final float[] H_STOPS = {0f, 0.22f, 0.44f, 0.64f, 0.84f, 1f};
    private static final float[] H_ALPHA = {0.92f, 0.74f, 0.44f, 0.18f, 0.04f, 0f};
    private static final float[] V_STOPS = {0f, 0.16f, 0.40f, 0.62f, 0.84f, 1f};
    private static final float[] V_ALPHA = {0.26f, 0f, 0f, 0.22f, 0.68f, 0.96f};
    private static final float[] G_STOPS = {0f, 0.55f, 1f};
    private static final float[] G_ALPHA = {0.16f, 0.05f, 0f};

    private static String s(String v) { return v; }

    private static float ramp(float t, float[] stops, float[] vals) {
        if (t <= stops[0]) return vals[0];
        for (int i = 1; i < stops.length; i++) {
            if (t <= stops[i]) {
                float u = (t - stops[i - 1]) / (stops[i] - stops[i - 1]);
                return vals[i - 1] + (vals[i] - vals[i - 1]) * u;
            }
        }
        return vals[vals.length - 1];
    }

    private static void blurH(int[] src, int[] dst, int w, int h, int radius) {
        int div = radius * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w, rSum = 0, gSum = 0, bSum = 0;
            for (int i = -radius; i <= radius; i++) {
                int c = src[row + Math.max(0, Math.min(w - 1, i))];
                rSum += (c >> 16) & 0xFF; gSum += (c >> 8) & 0xFF; bSum += c & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                dst[row + x] = 0xFF000000 | ((rSum / div) << 16) | ((gSum / div) << 8) | (bSum / div);
                int add = src[row + Math.min(w - 1, x + radius + 1)];
                int sub = src[row + Math.max(0, x - radius)];
                rSum += ((add >> 16) & 0xFF) - ((sub >> 16) & 0xFF);
                gSum += ((add >> 8) & 0xFF) - ((sub >> 8) & 0xFF);
                bSum += (add & 0xFF) - (sub & 0xFF);
            }
        }
    }

    private static void blurV(int[] src, int[] dst, int w, int h, int radius) {
        int div = radius * 2 + 1;
        for (int x = 0; x < w; x++) {
            int rSum = 0, gSum = 0, bSum = 0;
            for (int i = -radius; i <= radius; i++) {
                int c = src[Math.max(0, Math.min(h - 1, i)) * w + x];
                rSum += (c >> 16) & 0xFF; gSum += (c >> 8) & 0xFF; bSum += c & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = 0xFF000000 | ((rSum / div) << 16) | ((gSum / div) << 8) | (bSum / div);
                int add = src[Math.min(h - 1, y + radius + 1) * w + x];
                int sub = src[Math.max(0, y - radius) * w + x];
                rSum += ((add >> 16) & 0xFF) - ((sub >> 16) & 0xFF);
                gSum += ((add >> 8) & 0xFF) - ((sub >> 8) & 0xFF);
                bSum += (add & 0xFF) - (sub & 0xFF);
            }
        }
    }

    private static Bitmap bakeTintedBlur(Bitmap src, int w, int h, int bg, Integer tint, boolean blackTint) {
        if (src == null || src.isRecycled() || src.getWidth() <= 0 || src.getHeight() <= 0) return bakeGradient(w, h, bg, tint);
        Bitmap small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(small);
        android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        int sw = src.getWidth(), sh = src.getHeight();
        float srcAsp = sw / (float) sh, dstAsp = w / (float) h;
        android.graphics.Rect sr = srcAsp > dstAsp
                ? new android.graphics.Rect((sw - Math.round(sh * dstAsp)) / 2, 0, (sw + Math.round(sh * dstAsp)) / 2, sh)
                : new android.graphics.Rect(0, (sh - Math.round(sw / dstAsp)) / 2, sw, (sh + Math.round(sw / dstAsp)) / 2);
        cv.drawBitmap(src, sr, new android.graphics.Rect(0, 0, w, h), pt);
        int[] px = new int[w * h], tmp = new int[w * h];
        small.getPixels(px, 0, w, 0, 0, w, h);
        int radius = Math.max(10, Math.round(w / 17f));
        for (int pass = 0; pass < 3; pass++) { blurH(px, tmp, w, h, radius); blurV(tmp, px, w, h, radius); }
        int darkBase = blackTint ? 0xFF040508 : 0xFF0A0D14;
        float darkMix = blackTint ? 0.66f : 0.52f;
        int glassTint = tint != null ? U.mix(tint, darkBase, darkMix) : U.mix(bg, darkBase, darkMix);
        float tr = android.graphics.Color.red(glassTint), tg = android.graphics.Color.green(glassTint), tb = android.graphics.Color.blue(glassTint);
        float baseBlack = blackTint ? 0.18f : 0f;
        float[] hx = new float[w];
        for (int x = 0; x < w; x++) hx[x] = ramp(x / (w - 1f), BH_STOPS, BH_ALPHA);
        java.util.Random rnd = new java.util.Random(42);
        for (int y = 0; y < h; y++) {
            float vy = ramp(y / (h - 1f), BV_STOPS, BV_ALPHA);
            int row = y * w;
            for (int x = 0; x < w; x++) {
                float mask = 1f - (1f - hx[x]) * (1f - vy);
                float outA = mask + baseBlack * (1f - mask);
                if (mask <= 0.002f) {
                    px[row + x] = baseBlack <= 0f ? 0 : (Math.max(0, Math.min(255, (int) (baseBlack * 255f + rnd.nextFloat() - 0.5f))) << 24);
                    continue;
                }
                int c = px[row + x];
                float tintMix = (blackTint ? 0.46f : 0.36f) + (blackTint ? 0.22f : 0.16f) * mask;
                float rBlur = ((c >> 16) & 0xFF) * (1f - tintMix) + tr * tintMix;
                float gBlur = ((c >> 8) & 0xFF) * (1f - tintMix) + tg * tintMix;
                float bBlur = (c & 0xFF) * (1f - tintMix) + tb * tintMix;
                float scale = mask / outA;
                int A = Math.max(0, Math.min(255, (int) (outA * 255f + rnd.nextFloat() - 0.5f)));
                int R = Math.max(0, Math.min(255, (int) (rBlur * scale + rnd.nextFloat() - 0.5f)));
                int G = Math.max(0, Math.min(255, (int) (gBlur * scale + rnd.nextFloat() - 0.5f)));
                int B = Math.max(0, Math.min(255, (int) (bBlur * scale + rnd.nextFloat() - 0.5f)));
                px[row + x] = (A << 24) | (R << 16) | (G << 8) | B;
            }
        }
        small.setPixels(px, 0, w, 0, 0, w, h);
        return small;
    }

    private static Bitmap bakeFullBlur(Bitmap src, int w, int h, int bg, Integer tint, boolean blackTint) {
        if (src == null || src.isRecycled() || src.getWidth() <= 0 || src.getHeight() <= 0) return bakeGradient(w, h, bg, tint);
        Bitmap small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(small);
        android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        int sw = src.getWidth(), sh = src.getHeight();
        float srcAsp = sw / (float) sh, dstAsp = w / (float) h;
        android.graphics.Rect sr = srcAsp > dstAsp
                ? new android.graphics.Rect((sw - Math.round(sh * dstAsp)) / 2, 0, (sw + Math.round(sh * dstAsp)) / 2, sh)
                : new android.graphics.Rect(0, (sh - Math.round(sw / dstAsp)) / 2, sw, (sh + Math.round(sw / dstAsp)) / 2);
        cv.drawBitmap(src, sr, new android.graphics.Rect(0, 0, w, h), pt);
        int[] px = new int[w * h], tmp = new int[w * h];
        small.getPixels(px, 0, w, 0, 0, w, h);
        int radius = Math.max(12, Math.round(w / 13f));
        for (int pass = 0; pass < 3; pass++) { blurH(px, tmp, w, h, radius); blurV(tmp, px, w, h, radius); }
        int darkBase = blackTint ? 0xFF040508 : 0xFF0B0D14;
        float darkMix = blackTint ? 0.72f : 0.56f;
        int glassTint = tint != null ? U.mix(tint, darkBase, darkMix) : U.mix(bg, darkBase, darkMix);
        float tr = android.graphics.Color.red(glassTint), tg = android.graphics.Color.green(glassTint), tb = android.graphics.Color.blue(glassTint);
        float tintMix = blackTint ? 0.58f : 0.44f;
        java.util.Random rnd = new java.util.Random(42);
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            int R = Math.max(0, Math.min(255, (int) (((c >> 16) & 0xFF) * (1f - tintMix) + tr * tintMix + rnd.nextFloat() - 0.5f)));
            int G = Math.max(0, Math.min(255, (int) (((c >> 8) & 0xFF) * (1f - tintMix) + tg * tintMix + rnd.nextFloat() - 0.5f)));
            int B = Math.max(0, Math.min(255, (int) ((c & 0xFF) * (1f - tintMix) + tb * tintMix + rnd.nextFloat() - 0.5f)));
            px[i] = 0xFF000000 | (R << 16) | (G << 8) | B;
        }
        small.setPixels(px, 0, w, 0, 0, w, h);
        return small;
    }

    private static Bitmap bakeGradient(int w, int h, int bg, Integer glow) {
        int[] px = new int[w * h];
        java.util.Random rnd = new java.util.Random(42);
        float[] hx = new float[w];
        for (int x = 0; x < w; x++) hx[x] = ramp(x / (w - 1f), H_STOPS, H_ALPHA);
        float cx = w * 0.18f, cy = h * 1.02f, radius = w * 0.62f;
        float br = android.graphics.Color.red(bg), bgG = android.graphics.Color.green(bg), bb = android.graphics.Color.blue(bg);
        float gr = glow == null ? 0 : android.graphics.Color.red(glow), gg = glow == null ? 0 : android.graphics.Color.green(glow), gb = glow == null ? 0 : android.graphics.Color.blue(glow);
        for (int y = 0; y < h; y++) {
            float va = ramp(y / (h - 1f), V_STOPS, V_ALPHA);
            float dy = y - cy;
            for (int x = 0; x < w; x++) {
                float a = 1f - (1f - hx[x]) * (1f - va);
                float r = br, g = bgG, bl = bb, outA = a;
                if (glow != null) {
                    float dx = x - cx;
                    float ga = ramp((float) Math.sqrt(dx * dx + dy * dy) / radius, G_STOPS, G_ALPHA);
                    float na = ga + outA * (1f - ga);
                    if (na > 0) {
                        r = (gr * ga + r * outA * (1f - ga)) / na;
                        g = (gg * ga + g * outA * (1f - ga)) / na;
                        bl = (gb * ga + bl * outA * (1f - ga)) / na;
                    }
                    outA = na;
                }
                int A = Math.max(0, Math.min(255, (int) (outA * 255f + rnd.nextFloat() - 0.5f)));
                int R = Math.max(0, Math.min(255, (int) (r + rnd.nextFloat() - 0.5f)));
                int G = Math.max(0, Math.min(255, (int) (g + rnd.nextFloat() - 0.5f)));
                int B = Math.max(0, Math.min(255, (int) (bl + rnd.nextFloat() - 0.5f)));
                px[y * w + x] = (A << 24) | (R << 16) | (G << 8) | B;
            }
        }
        Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bm.setPixels(px, 0, w, 0, 0, w, h);
        return bm;
    }
}
