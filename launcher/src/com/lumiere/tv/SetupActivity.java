package com.lumiere.tv;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Full-screen Liquid Glass initial setup wizard shown on install or update so a user can configure
 * TMDB, connected apps & trackers, default launcher / Home button, Live TV & Sports, and Look & feel
 * without needing to hunt through Settings.
 */
public final class SetupActivity extends Activity {

    private static final int TOTAL_PAGES = 6;

    private SharedPreferences prefs;
    private FrameLayout root;
    private SettingsActivity.BehindHome behind;
    private LinearLayout contentSplit, leftCol, rightCol, stepDots;
    private TextView stepLabel;
    private GlassMenu glassMenu;
    private PhoneSetup phoneSetup;
    private TextView phoneStatusView;
    private boolean phoneSaved;
    private int page;
    private final List<Runnable> refreshers = new ArrayList<>();

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setFormat(android.graphics.PixelFormat.TRANSLUCENT);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        U.init(this);
        V.init(this);
        prefs = U.prefs(this);
        Finish.load(this);
        if (savedInstanceState != null) page = Math.max(0, Math.min(TOTAL_PAGES - 1, savedInstanceState.getInt("page", 0)));

        root = new FrameLayout(this);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        behind = new SettingsActivity.BehindHome(this);
        root.addView(behind, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        Glass.register(behind);
        applyBackdrop();

        LinearLayout shell = U.col(this);
        shell.setPadding(V.dp(48), V.dp(28), V.dp(48), V.dp(28));
        shell.setClipChildren(false);
        shell.setClipToPadding(false);

        // Minimal floating header (no heavy full-width box)
        LinearLayout topBar = U.row(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        Icon star = new Icon(this, Icon.LUMIERE_STAR);
        star.setColor(0xFFD8B66A);
        topBar.addView(star, U.llp(V.dp(15), V.dp(15), 0, 0, 8, 0));
        TextView brand = V.text(this, "Lumiere TV", 13f, 700, U.alpha(V.TEXT, 0.92f));
        topBar.addView(brand, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

        LinearLayout stepPill = U.row(this);
        stepPill.setGravity(Gravity.CENTER_VERTICAL);
        stepPill.setPadding(V.dp(12), V.dp(6), V.dp(12), V.dp(6));
        stepPill.setBackground(Finish.onPicture(stepPill, V.dpf(99), false, V.shape(0x1CFFFFFF, 99, 0x33FFFFFF)));

        stepDots = U.row(this);
        stepDots.setGravity(Gravity.CENTER_VERTICAL);
        stepPill.addView(stepDots, U.llp(U.WRAP, U.WRAP, 0, 0, 10, 0));

        stepLabel = V.text(this, "", 10f, 600, U.alpha(V.TEXT, 0.86f));
        stepLabel.setSingleLine(true);
        stepPill.addView(stepLabel, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
        topBar.addView(stepPill, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
        shell.addView(topBar, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 20));

        // Two-column wizard body
        contentSplit = U.row(this);
        contentSplit.setGravity(Gravity.CENTER_VERTICAL);
        contentSplit.setClipChildren(false);
        contentSplit.setClipToPadding(false);

        leftCol = U.col(this);
        leftCol.setClipChildren(false);
        leftCol.setClipToPadding(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, U.WRAP, 0.44f);
        lp.rightMargin = V.dp(36);
        contentSplit.addView(leftCol, lp);

        rightCol = U.col(this);
        rightCol.setClipChildren(false);
        rightCol.setClipToPadding(false);
        contentSplit.addView(rightCol, new LinearLayout.LayoutParams(0, U.WRAP, 0.56f));

        shell.addView(contentSplit, new LinearLayout.LayoutParams(U.MATCH, 0, 1f));
        root.addView(shell, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        glassMenu = new GlassMenu(this, root);
        setContentView(root);
        renderPage();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("page", page);
    }

    @Override protected void onResume() {
        super.onResume();
        for (Runnable r : refreshers) r.run();
    }

    @Override protected void onDestroy() {
        stopPhoneServer();
        super.onDestroy();
    }

    private FrameLayout qrOverlay;

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (U.isNetflixButton(e)) return true;
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) U.playUiTick(this, e.getKeyCode());
        if (qrOverlay != null) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && (e.getKeyCode() == KeyEvent.KEYCODE_BACK || e.getKeyCode() == KeyEvent.KEYCODE_ESCAPE)) {
                closeQrOverlay();
                return true;
            }
            return super.dispatchKeyEvent(e);
        }
        if (glassMenu != null && glassMenu.isOpen()) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && (e.getKeyCode() == KeyEvent.KEYCODE_BACK || e.getKeyCode() == KeyEvent.KEYCODE_ESCAPE)) {
                glassMenu.handleBack();
                return true;
            }
            return super.dispatchKeyEvent(e);
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN && (e.getKeyCode() == KeyEvent.KEYCODE_BACK || e.getKeyCode() == KeyEvent.KEYCODE_ESCAPE)) {
            finish();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private void applyBackdrop() {
        root.setBackgroundColor(0xEB04060B);
        Glass.markDirty();
        Glass.invalidateAll();
    }

    private void stopPhoneServer() {
        closeQrOverlay();
        if (phoneSetup != null) {
            phoneSetup.stop();
            phoneSetup = null;
        }
        phoneStatusView = null;
    }

    private void renderPage() {
        stopPhoneServer();
        refreshers.clear();
        leftCol.removeAllViews();
        rightCol.removeAllViews();
        updateStepIndicator();

        switch (page) {
            case 0: buildWelcomePage(); break;
            case 1: buildTmdbPage(); break;
            case 2: buildAccountsPage(); break;
            case 3: buildTvHomePage(); break;
            case 4: buildLiveSportsPage(); break;
            case 5: buildLookFinishPage(); break;
        }

        leftCol.post(() -> {
            View first = findFirstFocusable(leftCol);
            if (first != null) first.requestFocus();
        });
    }

    private void updateStepIndicator() {
        stepDots.removeAllViews();
        for (int i = 0; i < TOTAL_PAGES; i++) {
            View d = new View(this);
            boolean active = i == page;
            d.setBackground(V.shape(active ? V.accent() : i < page ? 0x99FFFFFF : 0x33FFFFFF, 99, 0));
            stepDots.addView(d, U.llp(V.dp(active ? 18 : 6), V.dp(6), 0, 0, i < TOTAL_PAGES - 1 ? 5 : 0, 0));
        }
        stepLabel.setText("Step " + (page + 1) + " of " + TOTAL_PAGES);
    }

    private void nextPage() {
        if (page < TOTAL_PAGES - 1) {
            page++;
            renderPage();
        } else {
            finish();
        }
    }

    // ------------------------------------------------------------------ Page 0: Welcome & apps overview

    private void buildWelcomePage() {
        addLeftCopy("LUMIERE TV",
                "Your cinema home,\nunified",
                "Bring your players, watchlists, Live TV and Sports together in one Liquid Glass launcher.");
        LinearLayout btns = U.row(this);
        btns.setClipChildren(false);
        btns.setClipToPadding(false);
        btns.addView(pillButton("Get started  \u2192", true, this::nextPage), U.llp(U.WRAP, U.WRAP, 0, 0, 10, 0));
        btns.addView(pillButton("Skip", false, this::finish), U.llp(U.WRAP, U.WRAP));
        leftCol.addView(btns, U.llp(U.MATCH, U.WRAP, 0, 22, 0, 0));

        LinearLayout card1 = glassCard();
        card1.addView(V.caps(this, "Stream & play", 9.5f, 0xFFD8B66A), U.llp(U.MATCH, U.WRAP, 0, 0, 0, 8));
        List<String> nuvios = U.installedNuvioPkgs(this);
        String nuvioPkg = nuvios.isEmpty() ? null : nuvios.get(0);
        addOverviewRow(card1, nuvioPkg, Icon.PLAY, 0xFFD8B66A, "Nuvio",
                "Profile-linked Continue Watching, Watchlist & Collections",
                nuvioPkg != null ? "Installed" : null, true);
        addOverviewRow(card1, hasPkg("com.stremio.one") ? "com.stremio.one" : null, Icon.APPS, 0xFF8B5CF6, "Stremio",
                "Sync your Stremio library & playback directly to Home",
                hasPkg("com.stremio.one") ? "Installed" : null, true);
        addOverviewRow(card1, hasPkg("org.jellyfin.androidtv") ? "org.jellyfin.androidtv" : null, Icon.WALL, 0xFF38BDF8, "Jellyfin",
                "Open your personal media server titles from Home",
                hasPkg("org.jellyfin.androidtv") ? "Installed" : null, false);
        rightCol.addView(card1, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 12));

        LinearLayout card2 = glassCard();
        card2.addView(V.caps(this, "Sync & discover", 9.5f, 0xFFD8B66A), U.llp(U.MATCH, U.WRAP, 0, 0, 0, 8));
        addOverviewRow(card2, null, Icon.SUN, 0xFFD8B66A, "TMDB & PublicMetaDB",
                "4K backdrop art, Spotlight & personalized Picks", null, true);
        addOverviewRow(card2, null, Icon.CHECK, 0xFF60A5FA, "Simkl & MDBList",
                "Two-way watch history & curated list sync", null, true);
        addOverviewRow(card2, null, Icon.LUMIERE_STAR, 0xFF34D399, "Lumiere Sports & Live TV",
                "Live match ticker, 5-sport hub & M3U TV guide", null, false);
        rightCol.addView(card2, U.llp(U.MATCH, U.WRAP));
    }

    private void addOverviewRow(LinearLayout parent, String pkg, int fallbackIcon, int tint, String title, String sub, String status, boolean divider) {
        LinearLayout row = U.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, V.dp(7), 0, V.dp(7));

        FrameLayout icBox = new FrameLayout(this);
        icBox.setBackground(Finish.onPicture(icBox, V.dpf(9), false, V.shape(0x1EFFFFFF, 9, 0x2EFFFFFF)));
        android.graphics.drawable.Drawable appIcon = pkg != null ? Glyphs.appIcon(this, pkg, U.s(20)) : null;
        if (appIcon != null) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(appIcon);
            icBox.addView(iv, U.flp(V.dp(20), V.dp(20), Gravity.CENTER));
        } else {
            Icon ic = new Icon(this, fallbackIcon);
            ic.setColor(tint);
            icBox.addView(ic, U.flp(V.dp(15), V.dp(15), Gravity.CENTER));
        }
        row.addView(icBox, U.llp(V.dp(30), V.dp(30), 0, 0, 12, 0));

        LinearLayout txt = U.col(this);
        txt.addView(V.text(this, title, 12.5f, 600, V.TEXT));
        txt.addView(V.text(this, sub, 9.8f, 400, U.alpha(V.TEXT, 0.68f)), U.llp(U.MATCH, U.WRAP, 0, 1, 0, 0));
        row.addView(txt, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

        if (!TextUtils.isEmpty(status)) {
            row.addView(V.text(this, status, 9.8f, 600, 0xFFD8B66A), U.llp(U.WRAP, U.WRAP, 8, 0, 0, 0));
        }
        parent.addView(row, U.llp(U.MATCH, U.WRAP));
        if (divider) {
            View line = new View(this);
            line.setBackgroundColor(0x1FFFFFFF);
            parent.addView(line, U.llp(U.MATCH, 1));
        }
    }

    // ------------------------------------------------------------------ Page 1: Artwork & metadata (TMDB QR)

    private void buildTmdbPage() {
        boolean hasKey = !TextUtils.isEmpty(prefs.getString("tmdb_key", ""));
        addLeftCopy("ARTWORK & METADATA",
                "TMDB posters &\nbackdrops",
                "Scan the QR code with your phone to add your free TMDB key in seconds, or type it on your TV.");

        LinearLayout btns = U.row(this);
        btns.setClipChildren(false);
        btns.setClipToPadding(false);
        final TextView primary = pillButton(hasKey ? "Continue" : "Type it here", true, () -> {
            if (!TextUtils.isEmpty(prefs.getString("tmdb_key", ""))) nextPage();
            else editTmdbOnTv();
        });
        btns.addView(primary, U.llp(U.WRAP, U.WRAP, 0, 0, 10, 0));
        btns.addView(pillButton(hasKey ? "Next" : "Skip for now", false, this::nextPage), U.llp(U.WRAP, U.WRAP));
        leftCol.addView(btns, U.llp(U.MATCH, U.WRAP, 0, 22, 0, 0));

        LinearLayout qrWrap = U.col(this);
        qrWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        phoneSaved = false;
        phoneSetup = new PhoneSetup(this, new PhoneSetup.Listener() {
            @Override public void onEvent(String msg) {
                phoneSaved = true;
                Say.show(SetupActivity.this, msg, Toast.LENGTH_SHORT);
                if (!isFinishing() && !isDestroyed()) {
                    if (phoneStatusView != null) phoneStatusView.setText("\u2713  " + msg);
                    primary.setText(Tr.s(R.string.wn_continue));
                    for (Runnable r : refreshers) r.run();
                }
            }

            @Override public void onStatus(String status) {
                if (!isFinishing() && !isDestroyed() && !phoneSaved && phoneStatusView != null) {
                    phoneStatusView.setText("\u2713  " + Tr.s(R.string.phone_connected));
                }
            }
        });
        String url = phoneSetup.start();
        if (url != null) {
            try {
                Bitmap qr = QrCode.toBitmap(url, V.dp(172));
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(qr);
                iv.setPadding(V.dp(12), V.dp(12), V.dp(12), V.dp(12));
                iv.setBackground(V.shape(0xFFFFFFFF, 18, 0));
                qrWrap.addView(iv, U.llp(V.dp(196), V.dp(196), 0, 0, 0, 12));

                String shortUrl = url.replace("http://", "");
                TextView urlTv = V.text(this, shortUrl, 10.5f, 600, V.accent());
                urlTv.setGravity(Gravity.CENTER);
                qrWrap.addView(urlTv, U.llp(U.WRAP, U.WRAP, 0, 0, 0, 4));
            } catch (Throwable ignored) {}
        }
        phoneStatusView = V.text(this,
                hasKey ? "\u2713  TMDB key already saved" : "Scan this code with your phone",
                11.5f, 600, V.TEXT);
        phoneStatusView.setGravity(Gravity.CENTER);
        qrWrap.addView(phoneStatusView, U.llp(U.WRAP, U.WRAP, 0, 2, 0, 2));
        TextView wifi = V.text(this, "On the same Wi-Fi as your TV", 9.5f, 400, U.alpha(V.TEXT, 0.6f));
        wifi.setGravity(Gravity.CENTER);
        qrWrap.addView(wifi, U.llp(U.WRAP, U.WRAP));

        rightCol.addView(qrWrap, U.llp(U.MATCH, U.WRAP));
    }

    // ------------------------------------------------------------------ Page 2: Accounts & feeds

    private void buildAccountsPage() {
        addLeftCopy("Accounts & feeds",
                "Sync your\nwatchlists",
                "Connect Nuvio, PublicMetaDB, Simkl or MDBList so your Continue Watching, Watchlist and Picks stay in sync.");
        LinearLayout btns = U.row(this);
        btns.setClipChildren(false);
        btns.setClipToPadding(false);
        btns.addView(pillButton("Continue", true, this::nextPage), U.llp(U.WRAP, U.WRAP, 0, 0, 10, 0));
        btns.addView(pillButton("Back", false, () -> { page--; renderPage(); }), U.llp(U.WRAP, U.WRAP));
        leftCol.addView(btns, U.llp(U.MATCH, U.WRAP, 0, 22, 0, 0));

        LinearLayout card = glassCard();
        addInteractiveRow(card, "Nuvio Connect", "Sync Continue Watching, Watchlist & profiles",
                () -> NuvioConnect.statusLabel(this),
                () -> NuvioConnect.openMenu(this, glassMenu, this::refreshAll));
        addInteractiveRow(card, "PublicMetaDB", "Personalized Picks & watch-history sync",
                () -> PublicMetaDb.statusLabel(this),
                () -> PublicMetaDb.openMenu(this, glassMenu,
                        () -> PublicMetaDb.promptApiKey(this, this::refreshAll),
                        this::refreshAll));
        addInteractiveRow(card, "Simkl", "Sync your Simkl Continue Watching & history",
                () -> Tracker.statusLabel(this, Tracker.SIMKL),
                () -> Tracker.openMenu(this, Tracker.SIMKL, glassMenu, this::refreshAll));
        addInteractiveRow(card, "MDBList", "Sync your MDBList watchlists",
                () -> Tracker.statusLabel(this, Tracker.MDBLIST),
                () -> Tracker.openMenu(this, Tracker.MDBLIST, glassMenu, this::refreshAll));
        addInteractiveRow(card, "Add-ons & collections", "Scan QR to upload Nuvio collections JSON or add-ons",
                () -> {
                    int addons = Addons.list(this).size();
                    if (Folders.any(this)) {
                        int folders = Folders.load(this).folders();
                        return folders + " folders \u00b7 " + addons + " add-ons";
                    }
                    return addons + " add-ons";
                },
                () -> showQrOverlay("Add-ons & collections",
                        "Scan this QR code with your phone to upload your Nuvio collections file or manage add-ons."));
        rightCol.addView(card, U.llp(U.MATCH, U.WRAP));
    }

    // ------------------------------------------------------------------ Page 3: TV & Home setup

    private void buildTvHomePage() {
        addLeftCopy("Your TV",
                "Make Lumiere\nyour Home",
                "Set Lumiere as your default TV launcher, enable the Home button, and allow Continue watching access.");
        LinearLayout btns = U.row(this);
        btns.setClipChildren(false);
        btns.setClipToPadding(false);
        btns.addView(pillButton("Continue", true, this::nextPage), U.llp(U.WRAP, U.WRAP, 0, 0, 10, 0));
        btns.addView(pillButton("Back", false, () -> { page--; renderPage(); }), U.llp(U.WRAP, U.WRAP));
        leftCol.addView(btns, U.llp(U.MATCH, U.WRAP, 0, 22, 0, 0));

        LinearLayout card = glassCard();
        addInteractiveRow(card, Tr.s(R.string.check_2), Tr.s(R.string.check_2_help),
                () -> lumiereChosenHome() ? "\u2713 Lumiere" : Tr.s(R.string.check_set_default),
                this::requestDefaultHomeRole);
        final boolean fire = fireTv();
        addInteractiveRow(card, Tr.s(R.string.check_3),
                fire ? getString(R.string.homebtn_firetv_help) : Tr.s(R.string.check_3_help),
                () -> fire ? getString(R.string.homebtn_firetv_value) : lumiereA11yOn() ? Tr.s(R.string.check_on) : Tr.s(R.string.check_turn_on),
                this::openGuidedAccessibility);
        addInteractiveRow(card, Tr.s(R.string.check_4), Tr.s(R.string.check_4_help),
                () -> hasTvListingsPerm() ? Tr.s(R.string.check_on) : "Allow >",
                this::requestWatchNextAccess);
        rightCol.addView(card, U.llp(U.MATCH, U.WRAP));
    }

    // ------------------------------------------------------------------ Page 4: Live TV & Sports

    private void buildLiveSportsPage() {
        addLeftCopy("Live & sports",
                "Live TV &\nSports Hub",
                "Install the Nuvio Sports add-on for live matches, or toggle Live TV and Sports rows on Home.");
        LinearLayout btns = U.row(this);
        btns.setClipChildren(false);
        btns.setClipToPadding(false);
        btns.addView(pillButton("Continue", true, this::nextPage), U.llp(U.WRAP, U.WRAP, 0, 0, 10, 0));
        btns.addView(pillButton("Back", false, () -> { page--; renderPage(); }), U.llp(U.WRAP, U.WRAP));
        leftCol.addView(btns, U.llp(U.MATCH, U.WRAP, 0, 22, 0, 0));

        LinearLayout card = glassCard();
        addInteractiveRow(card, "Install Sports Add-on", "Scan QR to install Nuvio Sports for live matches",
                () -> "\u203a", () -> SportsHub.showAddonDialog(this, null));
        addInteractiveRow(card, "Sports on Home", "Show the Lumiere Sports hub pill in the top bar",
                () -> prefs.getBoolean(U.P_SPORTS_HOME, true) ? Tr.s(R.string.on) : Tr.s(R.string.off),
                () -> {
                    prefs.edit().putBoolean(U.P_SPORTS_HOME, !prefs.getBoolean(U.P_SPORTS_HOME, true)).apply();
                    refreshAll();
                });
        addInteractiveRow(card, "Live TV on Home", "Show Live TV guide tile on Home",
                () -> prefs.getBoolean(U.P_LIVE_HOME, true) ? Tr.s(R.string.on) : Tr.s(R.string.off),
                () -> {
                    prefs.edit().putBoolean(U.P_LIVE_HOME, !prefs.getBoolean(U.P_LIVE_HOME, true)).apply();
                    refreshAll();
                });
        addInteractiveRow(card, "My playlist (M3U)", "Scan QR to add your M3U playlist & EPG URL",
                () -> Playlist.url(this).isEmpty() ? Tr.s(R.string.none) : "Saved",
                () -> showQrOverlay("My playlist (M3U)",
                        "Scan this QR code with your phone to add your M3U playlist and EPG guide URL."));
        rightCol.addView(card, U.llp(U.MATCH, U.WRAP));
    }

    // ------------------------------------------------------------------ Page 5: Look & finish

    private void buildLookFinishPage() {
        addLeftCopy("LIQUID GLASS",
                "Choose your\nlook & feel",
                "Preview your colour theme and surface finish live before jumping into Home.");
        LinearLayout btns = U.row(this);
        btns.setClipChildren(false);
        btns.setClipToPadding(false);
        btns.addView(pillButton("Enter Lumiere TV", true, this::finish), U.llp(U.WRAP, U.WRAP, 0, 0, 10, 0));
        btns.addView(pillButton("Back", false, () -> { page--; renderPage(); }), U.llp(U.WRAP, U.WRAP));
        leftCol.addView(btns, U.llp(U.MATCH, U.WRAP, 0, 22, 0, 0));

        LinearLayout card = glassCard();
        card.addView(V.caps(this, "Colour theme", 9.5f, V.accent()), U.llp(U.MATCH, U.WRAP, 0, 0, 0, 8));
        LinearLayout themeGrid = U.col(this);
        themeGrid.setClipChildren(false);
        themeGrid.setClipToPadding(false);
        for (int r = 0; r < 2; r++) {
            LinearLayout row = U.row(this);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            for (int c = 0; c < 4; c++) {
                int idx = r * 4 + c;
                if (idx >= V.THEMES.length) break;
                final String[] th = V.THEMES[idx];
                final int thAccent = Color.parseColor(th[3]);
                final int thBg = Color.parseColor(th[2]);
                final LinearLayout tile = themeChip(th[1], thAccent, thBg, () -> {
                    prefs.edit().putString("theme", th[0]).apply();
                    V.loadTheme(this);
                    applyBackdrop();
                    refreshAll();
                });
                final Runnable styleTile = () -> {
                    boolean sel = th[0].equals(prefs.getString("theme", "ember"));
                    boolean foc = tile.hasFocus();
                    int fill = sel || foc ? U.mix(thAccent, 0xFF151924, 0.62f) : U.mix(thAccent, 0xFF0E1119, 0.84f);
                    int stroke = foc ? 0xE6FFFFFF : sel ? thAccent : U.alpha(thAccent, 0.35f);
                    tile.setBackground(Finish.onPicture(tile, V.dpf(10), sel || foc, V.shape(fill, 10, stroke)));
                };
                tile.setOnFocusChangeListener((v, has) -> {
                    styleTile.run();
                    v.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(110).start();
                });
                refreshers.add(styleTile);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, V.dp(34), 1f);
                if (c > 0) tp.leftMargin = V.dp(6);
                row.addView(tile, tp);
            }
            themeGrid.addView(row, U.llp(U.MATCH, U.WRAP, 0, 0, 0, r == 0 ? 6 : 0));
        }
        card.addView(themeGrid, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 14));

        card.addView(V.caps(this, "Surface finish", 9.5f, V.accent()), U.llp(U.MATCH, U.WRAP, 0, 0, 0, 8));
        LinearLayout finRow = U.row(this);
        finRow.setClipChildren(false);
        finRow.setClipToPadding(false);
        int[] finishes = {Finish.FROST, Finish.BASALT, Finish.LIQUID_GLASS};
        for (int i = 0; i < finishes.length; i++) {
            final int kind = finishes[i];
            final TextView chip = chipButton(Finish.NAMES[kind], () -> {
                prefs.edit().putInt(Finish.P_KIND, kind).apply();
                Finish.load(this);
                applyBackdrop();
                renderPage();
            });
            final Runnable styleFin = () -> {
                int cur = Finish.of(prefs.getInt(Finish.P_KIND, Finish.FROST));
                if (cur == Finish.CRYSTAL) cur = Finish.LIQUID_GLASS;
                boolean sel = cur == kind;
                boolean foc = chip.hasFocus();
                chip.setBackground(Finish.onPicture(chip, V.dpf(10), sel || foc,
                        V.shape(sel || foc ? 0x2EFFFFFF : 0x12FFFFFF, 10, foc ? 0xE6FFFFFF : sel ? V.accent() : 0x26FFFFFF)));
            };
            chip.setOnFocusChangeListener((v, has) -> {
                styleFin.run();
                v.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(110).start();
            });
            refreshers.add(styleFin);
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(0, V.dp(34), 1f);
            if (i > 0) fp.leftMargin = V.dp(6);
            finRow.addView(chip, fp);
        }
        card.addView(finRow, U.llp(U.MATCH, U.WRAP));
        rightCol.addView(card, U.llp(U.MATCH, U.WRAP));
        refreshAll();
    }

    // ------------------------------------------------------------------ Helpers

    private void showQrOverlay(String title, String subtitle) {
        closeQrOverlay();
        if (phoneSetup != null) {
            phoneSetup.stop();
            phoneSetup = null;
        }
        final View returnFocus = getCurrentFocus();
        final FrameLayout ov = new FrameLayout(this);
        ov.setBackgroundColor(0xB805070D);
        ov.setClickable(true);

        LinearLayout box = U.col(this);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(V.dp(28), V.dp(24), V.dp(28), V.dp(24));
        box.setBackground(Finish.onPicture(box, V.dpf(20), true, V.shape(0xE610131C, 20, 0x3DFFFFFF)));

        TextView tt = V.text(this, title, 18f, 800, V.TEXT);
        tt.setGravity(Gravity.CENTER);
        box.addView(tt, U.llp(U.WRAP, U.WRAP, 0, 0, 0, 6));

        TextView sub = V.text(this, subtitle, 11f, 400, U.alpha(V.TEXT, 0.74f));
        sub.setGravity(Gravity.CENTER);
        sub.setMaxWidth(V.dp(360));
        box.addView(sub, U.llp(U.WRAP, U.WRAP, 0, 0, 0, 16));

        final TextView status = V.text(this, "Scan this code with your phone", 11f, 600, V.TEXT);
        status.setGravity(Gravity.CENTER);

        phoneSetup = new PhoneSetup(this, new PhoneSetup.Listener() {
            @Override public void onEvent(String msg) {
                Say.show(SetupActivity.this, msg, Toast.LENGTH_SHORT);
                if (!isFinishing() && !isDestroyed()) {
                    status.setText("\u2713  " + msg);
                    refreshAll();
                }
            }

            @Override public void onStatus(String s) {
                if (!isFinishing() && !isDestroyed()) {
                    status.setText("\u2713  " + Tr.s(R.string.phone_connected));
                }
            }
        });
        String url = phoneSetup.start();
        if (url != null) {
            try {
                Bitmap qr = QrCode.toBitmap(url, V.dp(172));
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(qr);
                iv.setPadding(V.dp(12), V.dp(12), V.dp(12), V.dp(12));
                iv.setBackground(V.shape(0xFFFFFFFF, 16, 0));
                box.addView(iv, U.llp(V.dp(196), V.dp(196), 0, 0, 0, 10));

                TextView urlTv = V.text(this, url.replace("http://", ""), 10.5f, 600, V.accent());
                urlTv.setGravity(Gravity.CENTER);
                box.addView(urlTv, U.llp(U.WRAP, U.WRAP, 0, 0, 0, 6));
            } catch (Throwable ignored) {}
        } else {
            status.setText(Tr.s(R.string.phone_needs_network));
        }

        box.addView(status, U.llp(U.WRAP, U.WRAP, 0, 0, 0, 14));
        TextView done = pillButton("Done", true, () -> {
            closeQrOverlay();
            if (returnFocus != null && returnFocus.isAttachedToWindow()) returnFocus.requestFocus();
        });
        box.addView(done, U.llp(U.WRAP, U.WRAP));

        ov.addView(box, U.flp(U.WRAP, U.WRAP, Gravity.CENTER));
        root.addView(ov, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        qrOverlay = ov;
        done.post(done::requestFocus);
    }

    private void closeQrOverlay() {
        if (qrOverlay != null) {
            root.removeView(qrOverlay);
            qrOverlay = null;
        }
        if (phoneSetup != null && page != 1) {
            phoneSetup.stop();
            phoneSetup = null;
        }
    }

    private void refreshAll() {
        for (Runnable r : refreshers) r.run();
    }

    private void addLeftCopy(String eyebrow, String headline, String body) {
        TextView eb = V.text(this, eyebrow, 10.5f, 600, V.accent());
        leftCol.addView(eb, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 8));
        TextView hl = V.text(this, headline, 29f, 800, V.TEXT);
        hl.setLineSpacing(0f, 1.05f);
        leftCol.addView(hl, U.llp(U.MATCH, U.WRAP, 0, 0, 0, 12));
        TextView bd = V.text(this, body, 12f, 400, U.alpha(V.TEXT, 0.74f));
        bd.setLineSpacing(0f, 1.25f);
        leftCol.addView(bd, U.llp(U.MATCH, U.WRAP));
    }

    private LinearLayout glassCard() {
        LinearLayout card = U.col(this);
        card.setPadding(V.dp(20), V.dp(15), V.dp(20), V.dp(15));
        card.setClipChildren(false);
        card.setClipToPadding(false);
        Glass.Panel gp = new Glass.Panel(card, 22f, 0xCC111622, 235);
        card.setBackground(Finish.panel(card, V.dpf(22), gp));
        if (Finish.kind == Finish.LIQUID_GLASS && Build.VERSION.SDK_INT >= 33) {
            card.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        }
        return card;
    }

    private void addInteractiveRow(LinearLayout card, String title, String sub,
                                   final java.util.function.Supplier<String> valFn, final Runnable onClick) {
        final LinearLayout row = U.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(V.dp(10), V.dp(9), V.dp(10), V.dp(9));
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        row.setBackground(V.shape(0, 10, 0));

        LinearLayout txt = U.col(this);
        txt.addView(V.text(this, title, 12f, 600, V.TEXT));
        txt.addView(V.text(this, sub, 9.5f, 400, U.alpha(V.TEXT, 0.65f)), U.llp(U.MATCH, U.WRAP, 0, 1, 0, 0));
        row.addView(txt, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

        final TextView val = V.text(this, "", 10.5f, 600, V.accent());
        row.addView(val, U.llp(U.WRAP, U.WRAP, 10, 0, 0, 0));

        Runnable sync = () -> val.setText(valFn.get());
        refreshers.add(sync);
        sync.run();

        row.setOnFocusChangeListener((v, has) -> {
            v.setBackground(has ? Finish.onPicture(v, V.dpf(10), true, V.shape(0x28FFFFFF, 10, 0x80FFFFFF)) : V.shape(0, 10, 0));
        });
        row.setOnClickListener(v -> onClick.run());
        card.addView(row, U.llp(U.MATCH, U.WRAP, 0, 1, 0, 1));
    }

    private TextView pillButton(String label, boolean primary, final Runnable onClick) {
        final TextView b = V.text(this, label, 12f, 600, V.TEXT);
        b.setGravity(Gravity.CENTER);
        b.setPadding(V.dp(20), V.dp(10), V.dp(20), V.dp(10));
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        final int idleFill = primary ? 0x26FFFFFF : 0x14FFFFFF;
        final int idleStroke = primary ? 0x55FFFFFF : 0x2BFFFFFF;
        b.setBackground(Finish.onPicture(b, V.dpf(99), primary, V.shape(idleFill, 99, idleStroke)));
        b.setOnFocusChangeListener((v, has) -> {
            b.setTextColor(has ? 0xFF0A0D14 : V.TEXT);
            b.setBackground(has
                    ? V.shape(0xF5FFFFFF, 99, 0xFFFFFFFF)
                    : Finish.onPicture(b, V.dpf(99), primary, V.shape(idleFill, 99, idleStroke)));
            b.setElevation(has ? V.dpf(10) : 0f);
            b.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(120).start();
        });
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    private LinearLayout themeChip(String label, int thAccent, int thBg, final Runnable onClick) {
        LinearLayout row = U.row(this);
        row.setGravity(Gravity.CENTER);
        row.setPadding(V.dp(8), 0, V.dp(8), 0);
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);

        View dot = new View(this);
        GradientDrawable dg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {thAccent, thBg});
        dg.setShape(GradientDrawable.OVAL);
        dg.setStroke(Math.max(1, V.dp(1f)), 0x66FFFFFF);
        dot.setBackground(dg);
        row.addView(dot, U.llp(V.dp(12), V.dp(12), 0, 0, 7, 0));

        TextView tv = V.text(this, label, 10.5f, 600, V.TEXT);
        tv.setSingleLine(true);
        row.addView(tv, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private TextView chipButton(String label, final Runnable onClick) {
        final TextView b = V.text(this, label, 10.5f, 600, V.TEXT);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    private View findFirstFocusable(View v) {
        if (v.isFocusable() && v.getVisibility() == View.VISIBLE) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = findFirstFocusable(g.getChildAt(i));
                if (hit != null) return hit;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ TV / System actions

    private void editTmdbOnTv() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        input.setHint(Tr.s(R.string.tmdb_hint));
        input.setText(prefs.getString("tmdb_key", ""));
        input.setSelection(input.getText().length());
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(SettingsIndex.TMDB_KEY.title())
                .setMessage(Tr.s(R.string.tmdb_message))
                .setView(input)
                .setPositiveButton(Tr.s(R.string.save), (d, w) -> {
                    final String key = PhoneSetup.cleanTmdbKey(input.getText().toString());
                    if (key.isEmpty()) return;
                    String fmtErr = PhoneSetup.validateTmdbKeyFormat(key);
                    if (fmtErr != null) { Say.show(this, fmtErr, Toast.LENGTH_LONG); return; }
                    Say.show(this, Tr.s(R.string.tmdb_checking), Toast.LENGTH_SHORT);
                    U.IO.execute(() -> {
                        int code = PhoneSetup.verifyTmdbKeyOnline(key);
                        U.MAIN.post(() -> {
                            if (code == 200) {
                                prefs.edit().putString("tmdb_key", key).apply();
                                Say.show(this, "TMDB key saved", Toast.LENGTH_SHORT);
                                nextPage();
                            } else {
                                Say.show(this, "That TMDB key did not work", Toast.LENGTH_LONG);
                            }
                        });
                    });
                })
                .setNegativeButton(Tr.s(R.string.cancel), null)
                .show();
    }

    private boolean hasPkg(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean fireTv() {
        return SettingsActivity.isFireTv(Build.MANUFACTURER, getPackageManager().hasSystemFeature("amazon.hardware.fire_tv"));
    }

    private boolean lumiereIsHome() {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo r = getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
    }

    private boolean lumiereChosenHome() {
        if (lumiereIsHome()) return true;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager rm = (RoleManager) getSystemService(ROLE_SERVICE);
                return rm != null && rm.isRoleHeld(RoleManager.ROLE_HOME);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private boolean lumiereA11yOn() {
        String s = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return SettingsActivity.hasAccessibilityService(s, getPackageName(), getPackageName() + ".HomeButtonService");
    }

    private boolean hasTvListingsPerm() {
        return checkSelfPermission("com.android.providers.tv.permission.READ_EPG_DATA") == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission("android.permission.READ_TV_LISTINGS") == PackageManager.PERMISSION_GRANTED;
    }

    private void requestDefaultHomeRole() {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                RoleManager rm = (RoleManager) getSystemService(ROLE_SERVICE);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                    if (rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                        Say.show(this, Tr.s(R.string.home_already), Toast.LENGTH_SHORT);
                        return;
                    }
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 41);
                    return;
                }
            } catch (Throwable ignored) {}
        }
        if (!Apps.start(this, new Intent(Settings.ACTION_HOME_SETTINGS))) {
            Apps.start(this, new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void openGuidedAccessibility() {
        if (fireTv()) {
            Say.show(this, getString(R.string.homebtn_firetv_help), Toast.LENGTH_LONG);
            return;
        }
        if (HomeUnlock.offered(Build.VERSION.SDK_INT, false, lumiereA11yOn())) {
            glassMenu.show(Tr.s(R.string.a11y_title), Tr.s(R.string.a11y_restricted),
                    new String[] {Tr.s(R.string.a11y_open)}, -1, which -> Apps.openAccessibility(this));
        } else {
            glassMenu.confirm(Tr.s(R.string.a11y_title), Tr.s(R.string.a11y_text),
                    Tr.s(R.string.a11y_open), () -> Apps.openAccessibility(this));
        }
    }

    private void requestWatchNextAccess() {
        if (!hasTvListingsPerm()) {
            try {
                requestPermissions(new String[] {"com.android.providers.tv.permission.READ_EPG_DATA",
                        "android.permission.READ_TV_LISTINGS", Manifest.permission.READ_EXTERNAL_STORAGE}, 3);
            } catch (Throwable ignored) {}
        } else {
            Say.show(this, Tr.s(R.string.cw_on), Toast.LENGTH_SHORT);
        }
    }
}
