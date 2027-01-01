package com.lumiere.tv;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Unified TMDB picture sizes across Home, Details, Service pages, Ambient, and screensaver:
 * Full HD (1920px) on ~2 GB+ RAM TVs, 1280px on lower-RAM TVs, and w1280 for film logos.
 */
final class Sizes {
    private Sizes() {}

    static final String FULL = "w1920_and_h1080_multi_faces", HD = "w1280", WHOLE = "original";
    static final String NAME = "w1280", NAME_BEFORE = "w500";
    static final int NAME_BEFORE_W = 500;
    private static final String TMDB = "image.tmdb.org/t/p/";

    static int wallWidth(boolean lowRam) { return lowRam ? 1280 : 1920; }

    static String wall(int width) { return width >= 1920 ? FULL : HD; }

    static String name(String url) {
        return isName(url) && NAME_BEFORE.equals(size(url)) ? sized(url, NAME) : url;
    }

    private static boolean isName(String url) { return url != null && url.endsWith(".png"); }

    static String sized(String uri, String size) {
        if (size(uri) == null) return uri;
        int from = uri.indexOf(TMDB) + TMDB.length();
        return uri.substring(0, from) + size + uri.substring(uri.indexOf('/', from));
    }

    static String size(String url) {
        int i = url == null ? -1 : url.indexOf(TMDB);
        if (i < 0) return null;
        int from = i + TMDB.length(), to = url.indexOf('/', from);
        return to < 0 ? null : url.substring(from, to);
    }

    static String instead(String url) {
        String size = size(url);
        if (FULL.equals(size)) return sized(url, WHOLE);
        return NAME.equals(size) && isName(url) ? sized(url, NAME_BEFORE) : null;
    }

    static boolean notThere(int httpCode) { return httpCode == 400 || httpCode == 404; }

    private static final Map<String, Long> MISSING = new HashMap<>();
    static final long DAY_MS = 24L * 3600 * 1000;

    static synchronized void missing(String url, long now) {
        String size = size(url);
        if (size != null) MISSING.put(size + isName(url), now + DAY_MS);
    }

    static synchronized boolean isMissing(String url, long now) {
        Long until = MISSING.get(size(url) + isName(url));
        return until != null && now < until;
    }

    private static final String[] WORDS = {"w300", "w342", "w500", "w780", HD, FULL, WHOLE};
    private static final int[] WIDE = {300, 342, 500, 780, 1280, 1920, 4000};

    static List<String> others(String url, int width) {
        List<String> out = new ArrayList<>();
        String mine = size(url);
        if (mine == null || !(Arrays.asList(WORDS).contains(mine))) return out;
        for (int i = 0; i < WORDS.length; i++) if (WIDE[i] >= width && !WORDS[i].equals(mine)) out.add(sized(url, WORDS[i]));
        for (int i = WORDS.length - 1; i >= 0; i--) if (WIDE[i] < width && WIDE[i] * 2 >= width && !WORDS[i].equals(mine)) out.add(sized(url, WORDS[i]));
        return out;
    }
}
