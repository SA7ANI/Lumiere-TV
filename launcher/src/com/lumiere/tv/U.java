package com.lumiere.tv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small helpers shared by the whole launcher. Sizes are written in "design units" on a 1280x720 board. */
final class U {
    static float k = 1.5f;
    static int W = 1920, H = 1080;

    static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Separate pools so slow ADB timeouts or GIF decoding never starve API calls or posters. */
    static final ExecutorService IO = Executors.newFixedThreadPool(4);
    static final ExecutorService IMG = Executors.newFixedThreadPool(3);
    static final ExecutorService ADB = Executors.newSingleThreadExecutor();
    static final ExecutorService BLUR = Executors.newSingleThreadExecutor();
    /** A backdrop that just came in: its colour and brightness, off the main thread and never behind a download. */
    static final ExecutorService ART = Executors.newSingleThreadExecutor();

    static final Typeface THIN = Typeface.create("sans-serif-thin", Typeface.NORMAL);
    static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    static final Typeface REG = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    static final Typeface COND = Typeface.create("sans-serif-condensed", Typeface.BOLD);

    // Preference keys
    static final String P_AMBIENT_MIN = "ambient_min";
    static final String P_HERO_SECS = "hero_secs";
    static final String P_HERO_FILL = "hero_fill";
    static final String P_NAME = "name";
    static final String P_GREET = "greet";
    static final String P_APPS_FIRST = "apps_first";
    static final String P_CINEMA_DOCK = "cinema_dock";
    /** Over the Cinema Dock, Down shows one shelf at a time (1.8.0); off: every shelf together, as in 1.7.2 (1.8.2). TV-wide. */
    static final String P_ONE_SHELF = "one_shelf";
    /**
     * The song that's playing, in a pill at the top of Home and over Ambient's clock (1.9.0): NowPlaying.OFF (until
     * chosen), WORDS, COVER or COVER_ONLY. A number, TV-wide.
     */
    static final String P_SONG_TOP = "song_top";
    static final String P_BRIGHT_SVC = "bright_svc";
    static final String P_AMBIENT_ART = "ambient_art";
    static final String P_AMBIENT_CLOCK = "ambient_clock";
    static final String P_AMBIENT_REST = "ambient_rest";
    static final String P_QUIET_NETFLIX = "quiet_netflix";
    /** Home shows its HDMI button (on a TV with HDMI inputs); TV-wide, 1.7.0. */
    static final String P_HDMI_BUTTON = "hdmi_button";
    /** 1.7.0 (asked for on Reddit): what Live TV opens. Empty: Lumiere's TV guide; else the package of the app chosen
     *  (one with its own guide). TV-wide, like Live TV on Home: the TV's apps, not a profile's. */
    static final String P_LIVE_OPENS = "live_opens";
    /** 1.7.0: apps that may not fill in Continue watching (and Home's picks) under "Fill in from other apps", one
     *  package per line. Empty: every app may, as before. TV-wide, like the switch itself. */
    static final String P_FILL_OFF = "fill_off";
    static final String P_NUVIO_PKG = "nuvio_pkg";
    static final String P_PLAYER_PKG = "player_pkg";
    static final String P_TMDB_LANG = "tmdb_lang";
    static final String P_TMDB_REGION = "tmdb_region";
    /** A second country whose titles join the content region's (1.9.0, GitHub #17); "" = off. */
    static final String P_TMDB_REGION2 = "tmdb_region2";
    static final String P_CW_HIDDEN = "cw_hidden_v1";
    static final String P_FY_ON = "fy_on";
    static final String P_FY_CACHE = "fy_cache_v1";
    static final String P_FY_HIDDEN = "fy_hidden_v1";
    /** The Watchlist shelf shows For you instead of saved titles (flipped by the switch tile). */
    static final String P_WL_FY = "wl_fy";
    static final String P_SPOT_TYPE = "spot_type";
    /** Where the spotlight's titles come from (1.8.0, per profile): see {@link SpotSource}. */
    static final String P_SPOT_SOURCE = "spot_source";
    static final String P_SPOT_MIN_RATING = "spot_min_rating";
    static final String P_SPOT_REFRESH = "spot_refresh_min";
    static final String P_SPOT_MIX_FY = "spot_mix_fy";
    /** Reduced motion (1.6.0, per profile): no gliding ring, card zoom, sliding shelves, smooth row scrolling or drifting backdrop. */
    static final String P_REDUCED_MOTION = "reduced_motion";
    static final String P_CLOCK_24H = "clock_24h";
    static final String P_CLOCK_DATE = "clock_date";
    /** The welcome when the TV starts (1.6.0, IntroSky). Shared by every profile: it shows before one is picked. */
    static final String P_INTRO = "intro_on";
    static final String P_TEMP_F = "temp_f";
    static final String P_WX_REV = "wx_rev";
    static final String P_DOCK_ORDER = "dock_order";
    static final String P_DOCK_SHAPE = "dock_shape";
    static final String P_DOCK_TILE_SHAPE = "dock_tile_shape";
    static final String P_DOCK_SIZE = "dock_size";
    static final String P_DOCK_DIVIDER = "dock_divider";
    static final String P_DOCK_CARDS = "dock_cards";
    static final String P_DOCK_LIMIT = "dock_limit";
    static final String P_DOCK_AUTOHIDE = "dock_autohide";
    static final String P_DOCK_CAPTION = "dock_caption";
    static final String P_HDMI_LAST = "hdmi_last";
    static final String P_CW_SHARED = "cw_shared_v1";
    static final String P_NO_KEYS = "home_no_keys";
    static final String P_NIGHT_DIM = "night_dim_until";
    static final String P_OPENED = "recently_opened";
    static final String P_LIST_SHELVES = "list_shelves";
    static final String P_SERVICES = "services_shelf";
    static final String P_BACKDROP_MOTION = "backdrop_motion";
    static final String P_SPOT_MINIMAL = "spot_minimal";
    static final String P_CARD_BADGES = "card_badges";
    static final String P_PERF_HUD = "perf_hud";
    static final String P_PERF_TINY = "perf_hud_tiny";
    static final String P_PERF_MODE = "perf_hud_mode";
    static final String P_SHELF_CW = "shelf_cw";
    static final String P_SHELF_WL = "shelf_wl";
    static final String P_SHELF_SVC = "shelf_svc";
    static final String P_UI_SOUNDS = "ui_sounds";
    static final String P_LAUNCH_ON_BOOT = "launch_on_boot";
    static final String P_AUTO_BOOST = "auto_boost_wake";
    static final String P_RGB565 = "perf_rgb565";
    static final String P_FAST_NAV = "perf_fast_nav";
    static final String P_SMOOTH_SCROLL = "perf_smooth_scroll";
    /** Your own order in All apps (1.8.0, {@link Apps#order}): packages, for the groups you changed. Shared by every profile, like the groups. */
    static final String P_APPS_ORDER = "apps_order";
    /** Live TV has a tile on Home (the dock, or the services row in Classic layout). Shared by every profile. */
    static final String P_LIVE_HOME = "live_home";
    static final String P_SPORTS_HOME = "sports_home";
    static final String P_SPORTS_ADDON = "sports_addon_installed";
    static final String P_SPORTS_TICKER = "sports_live_ticker";
    static final String P_ATMOSPHERE = "atmosphere";
    static final String P_POSTER_LABELS = "poster_labels";
    static final String P_WHOLE_CARDS = "whole_cards";
    static final String P_SEE_ALL_START = "see_all_start";
    static final String P_GRID_BANNER = "grid_banner";
    static final String P_ICON_REV = "icon_rev";
    static final String P_AUTO_UPD_CHECK = "auto_upd_check";
    static final String P_PROFILES = "profiles_v1";
    static final String P_PROFILE_ACTIVE = "profile_active";
    static final String P_PROFILE_REV = "profile_rev";
    static final String P_PROFILE_WAKE = "profile_wake";
    static final String P_CW_OWNERS = "cw_owners_v1";
    static final String P_CW_SEEN = "cw_seen_v1";

    static final String NUVIO_ARC = "com.nuvio.tv.test";
    static final String NUVIO_STD = "com.nuvio.tv";
    static final String NUVIO_KE = "com.nuvio.tv.ke";
    static final String NUVIO_ENHANCED = "com.nuvio.enhanced";
    /** The same Nuvio TV code published under another package name; it shares home rows too. */
    static final String NUVIO_APP = "com.nuvio.app";
    static final String NUVIO_RS = "com.nuvioreshaped.tv";
    static final String NUVIO_DEBUG = "com.nuviodebug.com";
    static final String STREMIO = "com.stremio.one";
    static final String STREMIO_ALT = "com.stremio.android";
    static final String JELLYFIN_TV = "org.jellyfin.androidtv";
    static final String JELLYFIN_MOBILE = "org.jellyfin.mobile";
    /** LumiereTV, a separate app by another maker that happens to share the name (GitHub #9). */
    static final String LUMIERETV = "com.nox.nox_iptv";
    static final String NUVIO = NUVIO_ARC;
    private static final String[] KNOWN_NUVIO = {NUVIO_ARC, NUVIO_STD, NUVIO_KE, NUVIO_ENHANCED, NUVIO_APP, NUVIO_RS, NUVIO_DEBUG};
    private static final String[] KNOWN_STREMIO = {STREMIO, STREMIO_ALT};

    private static volatile String resolvedNuvio;
    private static volatile String resolvedPlayer;
    private static volatile Set<String> discoveredNuvio = Collections.emptySet();
    private static volatile Set<String> discoveredStremio = Collections.emptySet();

    private U() {}

    static boolean backdropMotion(Context c) {
        SharedPreferences p = prefs(c);
        return !p.getBoolean(P_REDUCED_MOTION, false) && p.getBoolean(P_BACKDROP_MOTION, !lowRam(c));
    }

    static boolean isXgimi() {
        return Build.MANUFACTURER != null && Build.MANUFACTURER.toLowerCase(Locale.ROOT).contains("xgimi");
    }

    private static Boolean lowRam;
    private static long totalMem;
    static final long LOW_RAM_BYTES = 1600L << 20;
    /** Under this (as Android reports it), a TV that isn't low-RAM has about 2 GB: see {@link #midRam}. */
    static final long MID_RAM_BYTES = 2300L << 20;

    /**
     * A TV with under 2 GB of memory (Fire TV Sticks with 1 or 1.5 GB, Chromecast with Google TV HD) or one Android
     * calls low-RAM. Home keeps less in memory there: a smaller picture cache, and its pictures go while a film plays.
     * Android leaves memory the system keeps for itself out of totalMem, so a 2 GB TV reports a little under 2 GB
     * and a 1.5 GB one a little under 1.5: hence the cut at 1.6 GB, which keeps 2 GB TVs out.
     */
    static boolean lowRam(Context c) {
        if (lowRam == null) {
            boolean low = true;
            try {
                android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                totalMem = mi.totalMem;
                low = am.isLowRamDevice() || mi.totalMem < LOW_RAM_BYTES;
            } catch (Throwable ignored) {}
            lowRam = low;
        }
        return lowRam;
    }

    /**
     * A TV with about 2 GB of memory that isn't low-RAM (a Fire TV Stick 4K Max, say): a middle-sized picture cache
     * there (see Img.Budget), where a 3 GB Shield keeps the full one.
     */
    static boolean midRam(Context c) {
        return !lowRam(c) && totalMem > 0 && totalMem < MID_RAM_BYTES;
    }

    static boolean isShield() {
        return Build.MANUFACTURER != null && Build.MANUFACTURER.toLowerCase(Locale.ROOT).contains("nvidia");
    }

    static String deviceLabel() {
        if (isXgimi()) return "XGIMI";
        if (isShield()) return "NVIDIA Shield";
        return "Android TV";
    }

    /** Pure helpers kept in a nested class so host-JVM regression checks don't trigger U's Android static fields. */
    static final class Forks {
        static boolean matches(String pkg) {
            return pkg != null && (pkg.startsWith("com.nuvio.") || pkg.equals(NUVIO_RS) || pkg.equals(NUVIO_DEBUG));
        }
        static boolean isStremio(String pkg) {
            return pkg != null && (pkg.equals("com.stremio.one") || pkg.equals("com.stremio.android") || pkg.startsWith("com.stremio."));
        }
        /** True when a stremio:// intent handler is actually Stremio (Nuvio also handles stremio:// for addon installs). */
        static boolean acceptStremioHandler(String pkg, Set<String> nuvioPkgs) {
            if (pkg == null || pkg.isEmpty() || "com.lumiere.tv".equals(pkg)) return false;
            return !matches(pkg) && (nuvioPkgs == null || !nuvioPkgs.contains(pkg));
        }
        static String fallbackLabel(String pkg) {
            if ("com.nuvio.tv.test".equals(pkg)) return "Nuvio Arc";
            if ("com.nuvio.tv.ke".equals(pkg)) return "Nuvio KE";
            if ("com.nuvio.enhanced".equals(pkg)) return "Nuvio Enhanced";
            if (NUVIO_RS.equals(pkg)) return "Nuvio RS";
            if (isStremio(pkg)) return "Stremio";
            if (LUMIERETV.equals(pkg)) return "LumiereTV";
            if (playerScheme(pkg) != null) return "wuplay".equals(playerScheme(pkg)) ? "WuPlay" : "STRMR";
            return "Nuvio";
        }
    }

    /** Converts Celsius from Open-Meteo to the user's preferred unit. */
    static String formatTemp(Context c, int tempC) {
        return WeatherGlyph.formatTemp(tempC, prefs(c).getBoolean(P_TEMP_F, false));
    }

    /** Every installed Nuvio app / fork (known packages, any com.nuvio.*, and any nuvio:// intent handler). */
    static List<String> installedNuvioPkgs(Context c) {
        PackageManager pm = c.getPackageManager();
        LinkedHashSet<String> found = new LinkedHashSet<>();
        for (String pkg : KNOWN_NUVIO) if (isInstalled(pm, pkg)) found.add(pkg);
        try {
            Intent probe = new Intent(Intent.ACTION_VIEW, Uri.parse("nuvio://tmdb/movie/1"));
            for (ResolveInfo ri : pm.queryIntentActivities(probe, 0)) {
                if (ri.activityInfo != null && ri.activityInfo.packageName != null) {
                    String p = ri.activityInfo.packageName;
                    if (!"com.lumiere.tv".equals(p)) found.add(p);
                }
            }
        } catch (Throwable ignored) {}
        try {
            for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                if (ai.packageName != null && ai.packageName.startsWith("com.nuvio.")) found.add(ai.packageName);
            }
        } catch (Throwable ignored) {}
        discoveredNuvio = new HashSet<>(found);
        return new ArrayList<>(found);
    }

    /** Human-readable name for a Nuvio package (reads its actual Android app label when installed). */
    static String nuvioLabel(Context c, String pkg) {
        if (TextUtils.isEmpty(pkg)) return "Nuvio";
        if (c != null) {
            try {
                PackageManager pm = c.getPackageManager();
                CharSequence lab = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
                if (lab != null && lab.length() > 0) {
                    String s = lab.toString().trim();
                    // Nuvio Arc sometimes labels itself "Nuvio TV" or "Nuvio"; distinguish Arc cleanly when standard Nuvio is also present
                    if (NUVIO_ARC.equals(pkg) && "Nuvio".equalsIgnoreCase(s)) return "Nuvio Arc";
                    return s;
                }
            } catch (Throwable ignored) {}
        }
        return Forks.fallbackLabel(pkg);
    }

    /** Active Nuvio package: respects user override, else prefers installed Nuvio forks in priority order. */
    static String nuvioPkg(Context c) {
        String pref = prefs(c).getString(P_NUVIO_PKG, "");
        if (!TextUtils.isEmpty(pref) && isValidPackageName(pref)) return pref;
        String cached = resolvedNuvio;
        if (cached != null) return cached;
        List<String> installed = installedNuvioPkgs(c);
        String chosen = installed.isEmpty() ? NUVIO_ARC : installed.get(0);
        if (installed.size() > 1) {
            long bestAt = 0;
            for (String p : installed) {
                long at = Apps.usedAt(c, p);
                if (at > bestAt) { bestAt = at; chosen = p; }
            }
        }
        resolvedNuvio = chosen;
        return chosen;
    }

    static void clearNuvioCache() { resolvedNuvio = null; resolvedPlayer = null; }

    /** Every installed Stremio app / fork (known packages and any stremio:// intent handler, excluding Nuvio). */
    static List<String> installedStremioPkgs(Context c) {
        // Nuvio registers stremio:// for addon installs; discover Nuvio first so no Nuvio build is misclassified as Stremio.
        if (discoveredNuvio.isEmpty()) installedNuvioPkgs(c);
        PackageManager pm = c.getPackageManager();
        LinkedHashSet<String> found = new LinkedHashSet<>();
        for (String pkg : KNOWN_STREMIO) if (isInstalled(pm, pkg)) found.add(pkg);
        try {
            Intent probe = new Intent(Intent.ACTION_VIEW, Uri.parse("stremio:///detail/movie/tt0133093"));
            for (ResolveInfo ri : pm.queryIntentActivities(probe, 0)) {
                if (ri.activityInfo != null && ri.activityInfo.packageName != null) {
                    String p = ri.activityInfo.packageName;
                    if (Forks.acceptStremioHandler(p, discoveredNuvio)) found.add(p);
                }
            }
        } catch (Throwable ignored) {}
        discoveredStremio = new HashSet<>(found);
        return new ArrayList<>(found);
    }

    /** All installed playback apps supported by "Open with…": Nuvio forks, Stremio, LumiereTV, then Jellyfin. */
    static List<String> installedPlayerPkgs(Context c) {
        LinkedHashSet<String> all = new LinkedHashSet<>();
        all.addAll(installedNuvioPkgs(c));
        all.addAll(installedStremioPkgs(c));
        if (lumiereTvTakesTitles(c)) all.add(LUMIERETV);
        PackageManager pm = c.getPackageManager();
        if (isInstalled(pm, JELLYFIN_TV)) all.add(JELLYFIN_TV);
        if (isInstalled(pm, JELLYFIN_MOBILE)) all.add(JELLYFIN_MOBILE);
        addOwnLinkPkgs(c, "wuplay", all);
        addOwnLinkPkgs(c, "strmr", all);
        return new ArrayList<>(all);
    }

    static String playerScheme(String pkg) {
        if (pkg == null) return null;
        return pkg.startsWith("app.wuplay.") ? "wuplay" : pkg.startsWith("com.strmr") ? "strmr" : null;
    }

    private static void addOwnLinkPkgs(Context c, String scheme, Set<String> all) {
        try {
            Intent probe = new Intent(Intent.ACTION_VIEW, Uri.parse(scheme + "://movie/tt0133093"));
            for (android.content.pm.ResolveInfo ri : c.getPackageManager().queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)) {
                if (ri.activityInfo != null && scheme.equals(playerScheme(ri.activityInfo.packageName))) {
                    all.add(ri.activityInfo.packageName);
                }
            }
        } catch (Throwable ignored) {}
    }

    static boolean isJellyfinPkg(String pkg) {
        return JELLYFIN_TV.equals(pkg) || JELLYFIN_MOBILE.equals(pkg);
    }

    /** Jellyfin's own search with these words in it; null when it isn't on this TV or takes no search. */
    static Intent jellyfinSearch(Context c, String pkg, String words) {
        if (!isJellyfinPkg(pkg)) return null;
        try {
            Intent i = new Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra(android.app.SearchManager.QUERY, words);
            for (android.content.pm.ResolveInfo ri : c.getPackageManager().queryIntentActivities(i, 0)) {
                if (ri.activityInfo != null) return i.setClassName(pkg, ri.activityInfo.name);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** Whether the LumiereTV on this TV opens a title from a link. Older versions don't, and aren't offered as a player. */
    private static boolean lumiereTvTakesTitles(Context c) {
        try {
            Intent probe = new Intent(Intent.ACTION_VIEW, Uri.parse("lumieretv://title?type=movie&tmdb=1")).setPackage(LUMIERETV);
            return !c.getPackageManager().queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY).isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean isStremioPkg(String pkg) {
        if (pkg == null || isNuvioPkg(pkg)) return false;
        return Forks.isStremio(pkg) || discoveredStremio.contains(pkg);
    }

    /** Preferred playback app for "Open in …": respects user override, else the first of {@link #installedPlayerPkgs}. */
    static String playerPkg(Context c) {
        String pref = prefs(c).getString(P_PLAYER_PKG, "");
        if (!TextUtils.isEmpty(pref) && isValidPackageName(pref)) return pref;
        String nuvioPref = prefs(c).getString(P_NUVIO_PKG, "");
        if (!TextUtils.isEmpty(nuvioPref) && isValidPackageName(nuvioPref)) return nuvioPref;
        String cached = resolvedPlayer;
        if (cached != null) return cached;
        List<String> installed = installedPlayerPkgs(c);
        String chosen = installed.isEmpty() ? NUVIO_ARC : installed.get(0);
        resolvedPlayer = chosen;
        return chosen;
    }

    static String playerLabel(Context c, String pkg) {
        return nuvioLabel(c, pkg);
    }

    static boolean isInstalled(PackageManager pm, String pkg) {
        try {
            pm.getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isNuvioPkg(String pkg) {
        return Forks.matches(pkg) || (pkg != null && discoveredNuvio.contains(pkg));
    }

    static boolean isValidNextDnsId(String id) {
        return id != null && id.matches("[a-zA-Z0-9_-]{4,16}");
    }

    /**
     * The Netflix button on the SHIELD remote. NVIDIA's system handles it (see HomeButtonService), and
     * Lumiere has no use for it. Every Lumiere screen swallows it: a key no screen takes is turned by
     * Android into an OK press, which would open or start whatever has focus.
     */
    static boolean isNetflixButton(KeyEvent e) {
        return e.getKeyCode() == KeyEvent.KEYCODE_BUTTON_12;
    }

    static boolean isValidPackageName(String pkg) {
        return pkg != null && pkg.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+");
    }

    static void init(Activity a) {
        Screens.watch(a.getApplication()); // every screen calls this first: counts what's on the TV (see Screens)
        measure(a, a.getWindowManager().getDefaultDisplay());
    }

    /** The screen's size for something that isn't one of Lumiere's screens (the screensaver): no counting. */
    static void initScreen(Context c) {
        measure(c, ((android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay());
    }

    private static void measure(Context c, android.view.Display display) {
        DisplayMetrics dm = new DisplayMetrics();
        display.getRealMetrics(dm);
        W = Math.max(dm.widthPixels, dm.heightPixels);
        H = Math.min(dm.widthPixels, dm.heightPixels);
        k = W / 1280f * V.size(c) / 100f;
    }

    static int s(float v) { return Math.round(v * k); }
    static float f(float v) { return v * k; }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("home", Context.MODE_PRIVATE);
    }

    static TextView text(Context c, String s, float size, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, f(size));
        t.setTextColor(color);
        int w = tf == THIN || tf == LIGHT ? 300 : tf == MED ? 600 : tf == BOLD ? 800 : tf == COND ? 700 : 450;
        t.setTypeface(V.font(c, w));
        t.setIncludeFontPadding(false);
        return t;
    }

    static int alpha(int color, float a) {
        return Color.argb(Math.round(Math.max(0, Math.min(1, a)) * 255), Color.red(color), Color.green(color), Color.blue(color));
    }

    static int mix(int a, int b, float t) {
        return Color.argb(
                Math.round(Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    static GradientDrawable round(int color, float radiusUnits) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(f(radiusUnits));
        return g;
    }

    static GradientDrawable ring(int fill, int stroke, float strokeUnits, float radiusUnits) {
        GradientDrawable g = round(fill, radiusUnits);
        g.setStroke(Math.max(1, s(strokeUnits)), stroke);
        return g;
    }

    static FrameLayout.LayoutParams flp(int w, int h, int gravity) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, h);
        p.gravity = gravity;
        return p;
    }

    static FrameLayout.LayoutParams flp(int w, int h, int gravity, float l, float t, float r, float b) {
        FrameLayout.LayoutParams p = flp(w, h, gravity);
        p.setMargins(s(l), s(t), s(r), s(b));
        return p;
    }

    static LinearLayout.LayoutParams llp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams llp(int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(s(l), s(t), s(r), s(b));
        return p;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static final int WRAP = FrameLayout.LayoutParams.WRAP_CONTENT;
    static final int MATCH = FrameLayout.LayoutParams.MATCH_PARENT;

    static void gone(View v, boolean gone) { if (v != null) v.setVisibility(gone ? View.GONE : View.VISIBLE); }

    /** Reads a small local file as UTF-8 without java.nio.file.Files (which requires API 26+). */
    static String readUtf8(java.io.File f) throws java.io.IOException {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f);
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream((int) Math.min(Math.max(f.length(), 64), 65536))) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static final ExecutorService SOUND_EXEC = Executors.newSingleThreadExecutor();
    private static long lastTickAt;
    private static android.media.AudioTrack tickMove, tickOk, tickBack;

    /** Subtle Apple tvOS-style micro-click & pop synthesized via AudioTrack (works regardless of TV system sounds). */
    static void playUiTick(Context c, int keyCode) {
        if (c == null || !prefs(c).getBoolean(P_UI_SOUNDS, false)) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastTickAt < 45L) return;
        lastTickAt = now;
        final int kind;
        if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT
                || keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT
                || keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP
                || keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
            kind = 0; // soft navigation tap
        } else if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == android.view.KeyEvent.KEYCODE_ENTER
                || keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) {
            kind = 1; // crisp select pop
        } else if (keyCode == android.view.KeyEvent.KEYCODE_BACK) {
            kind = 2; // gentle back thud
        } else {
            return;
        }
        SOUND_EXEC.execute(() -> {
            try {
                android.media.AudioTrack track = kind == 0 ? tickMove : kind == 1 ? tickOk : tickBack;
                if (track == null) {
                    int sr = 48000;
                    int n = kind == 0 ? 320 : kind == 1 ? 520 : 420;
                    short[] pcm = new short[n];
                    for (int i = 0; i < n; i++) {
                        double t = i / (double) sr;
                        double env = Math.exp(-i / (kind == 0 ? 52.0 : kind == 1 ? 95.0 : 75.0))
                                * (1.0 - i / (double) n);
                        double sig;
                        if (kind == 0) {
                            sig = 0.65 * Math.sin(2.0 * Math.PI * 820.0 * t)
                                    + 0.35 * Math.sin(2.0 * Math.PI * 2250.0 * t) * Math.exp(-i / 18.0);
                        } else if (kind == 1) {
                            double f = 560.0 + 380.0 * (i / (double) n);
                            sig = 0.75 * Math.sin(2.0 * Math.PI * f * t)
                                    + 0.25 * Math.sin(2.0 * Math.PI * 1950.0 * t) * Math.exp(-i / 24.0);
                        } else {
                            double f = 460.0 - 160.0 * (i / (double) n);
                            sig = Math.sin(2.0 * Math.PI * f * t);
                        }
                        pcm[i] = (short) (sig * env * (kind == 0 ? 20000.0 : 24000.0));
                    }
                    track = new android.media.AudioTrack(
                            new android.media.AudioAttributes.Builder()
                                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .build(),
                            new android.media.AudioFormat.Builder()
                                    .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                                    .setSampleRate(sr)
                                    .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO)
                                    .build(),
                            n * 2, android.media.AudioTrack.MODE_STATIC,
                            android.media.AudioManager.AUDIO_SESSION_ID_GENERATE);
                    track.write(pcm, 0, n);
                    if (kind == 0) tickMove = track;
                    else if (kind == 1) tickOk = track;
                    else tickBack = track;
                }
                if (track.getState() == android.media.AudioTrack.STATE_INITIALIZED) {
                    track.stop();
                    track.reloadStaticData();
                    track.play();
                }
            } catch (Throwable ignored) {}
        });
    }

    private static long lastRightClickTime = -1L;

    /** Turn a mouse/air-mouse right-click (BUTTON_SECONDARY / BUTTON_BACK) into a Back key press across activities. */
    static boolean handleRightClickBack(android.app.Activity a, android.view.MotionEvent e) {
        if (a == null || e == null) return false;
        int action = e.getActionMasked();
        int btn = e.getActionButton();
        boolean isSecBtn = btn == android.view.MotionEvent.BUTTON_SECONDARY || btn == android.view.MotionEvent.BUTTON_BACK;
        boolean press = (action == android.view.MotionEvent.ACTION_BUTTON_PRESS && isSecBtn)
                || (action == android.view.MotionEvent.ACTION_DOWN
                    && (e.getButtonState() & (android.view.MotionEvent.BUTTON_SECONDARY | android.view.MotionEvent.BUTTON_BACK)) != 0);
        if (press) {
            long t = e.getEventTime();
            if (t != lastRightClickTime) {
                lastRightClickTime = t;
                a.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK));
                a.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK));
            }
            return true;
        }
        return action == android.view.MotionEvent.ACTION_BUTTON_RELEASE && isSecBtn;
    }

}
