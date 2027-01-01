package com.lumiere.tv;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Live and upcoming sports matches with team logos, backed by the Nuvio Live Sports catalog
 * (https://nuviosports.xyz). Clicking any match opens it directly inside Nuvio to pick a stream.
 */
final class SportsHub {
    private static final String TAG = "HorizonSports";
    static final String TITLE = "Lumiere Sports";
    static final String SHORT_LABEL = "Sports";
    static final String EYEBROW = "LUMIERE SPORTS";
    static final String HEADLINE = "Live & Upcoming Matches";
    static final String SUBTITLE = "Standings, calendar, highlights & streams in Nuvio";
    static final String BASE = "https://nuviosports.xyz";
    static final String MANIFEST_DEEP_LINK = "nuvio://nuviosports.xyz/manifest.json";

    static final class Match {
        String id, type, title, league, category, channel, timeStr;
        String team1, team2, logo1, logo2, leagueBadge, poster, bg;
        boolean live;
        int priority;

        String key() { return "sport:" + id; }

        String subtitle() {
            List<String> parts = new ArrayList<>();
            if (!TextUtils.isEmpty(league)) parts.add(league);
            else if (!TextUtils.isEmpty(category)) parts.add(prettyCat(category));
            if (!TextUtils.isEmpty(channel)) parts.add(channel);
            if (!TextUtils.isEmpty(timeStr)) parts.add(live ? "Started " + timeStr : timeStr);
            parts.add("Open streams in Nuvio");
            return TextUtils.join("  \u00b7  ", parts);
        }

        String badgeText() {
            if (live) return "\u25cf LIVE";
            return !TextUtils.isEmpty(timeStr) ? timeStr : "UPCOMING";
        }
    }

    static final class Result {
        final List<Match> matches = new ArrayList<>();
        final List<Match> allMatches = new ArrayList<>();
        int liveCount, upcomingCount;
    }

    interface Cb { void done(Result r); }

    private static Result cache;
    private static long cacheAt;

    private SportsHub() {}

    static Result cached() { return cache; }

    static void load(Context c, boolean force, final Cb cb) {
        if (!force && cache != null && System.currentTimeMillis() - cacheAt < 3 * 60_000L) {
            cb.done(cache);
            return;
        }
        U.IO.execute(() -> {
            final Result r = loadSync();
            U.MAIN.post(() -> cb.done(r));
        });
    }

    private static synchronized Result loadSync() {
        Result r = new Result();
        Set<String> seen = new HashSet<>();
        List<Match> live = fetchCatalog(BASE + "/catalog/tv/nuvio_sports_live.json", true, seen);
        List<Match> upcoming = fetchCatalog(BASE + "/catalog/tv/nuvio_sports_upcoming.json", false, seen);

        Collections.sort(live, (a, b) -> Integer.compare(a.priority, b.priority));
        Collections.sort(upcoming, (a, b) -> Integer.compare(a.priority, b.priority));

        for (Match m : live) {
            r.allMatches.add(m);
            if (r.matches.size() < 12) {
                r.matches.add(m);
                r.liveCount++;
            }
        }
        for (Match m : upcoming) {
            r.allMatches.add(m);
            if (r.matches.size() < 24) {
                r.matches.add(m);
                r.upcomingCount++;
            }
        }
        if (!r.matches.isEmpty()) {
            cache = r;
            cacheAt = System.currentTimeMillis();
        }
        return r;
    }

    private static List<Match> fetchCatalog(String url, boolean isLive, Set<String> seen) {
        List<Match> out = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(Http.get(url));
            JSONArray metas = root.optJSONArray("metas");
            if (metas == null) return out;
            for (int i = 0; i < metas.length(); i++) {
                JSONObject o = metas.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (TextUtils.isEmpty(id) || !seen.add(id)) continue;

                Match m = new Match();
                m.id = id;
                m.type = o.optString("type", "tv");
                m.live = isLive;
                m.poster = o.optString("poster", null);
                m.bg = o.optString("background", m.poster);
                m.title = cleanTitle(o.optString("name", ""));

                // Parse rich metadata (team names, team logo URLs, league, channel, kickoff time) from poster URL
                if (!TextUtils.isEmpty(m.poster)) {
                    try {
                        Uri u = Uri.parse(m.poster);
                        m.team1 = nonEmpty(u.getQueryParameter("t1"));
                        m.team2 = nonEmpty(u.getQueryParameter("t2"));
                        m.logo1 = nonEmpty(u.getQueryParameter("b1"));
                        m.logo2 = nonEmpty(u.getQueryParameter("b2"));
                        m.league = nonEmpty(u.getQueryParameter("lg"));
                        m.leagueBadge = nonEmpty(u.getQueryParameter("lb"));
                        m.channel = nonEmpty(u.getQueryParameter("ch"));
                        m.timeStr = nonEmpty(u.getQueryParameter("tm"));
                        m.category = nonEmpty(u.getQueryParameter("cat"));
                        String qpTitle = nonEmpty(u.getQueryParameter("title"));
                        if (TextUtils.isEmpty(m.title) && qpTitle != null) m.title = qpTitle;
                    } catch (Throwable ignored) {}
                }

                // Fallback: split "Team A vs Team B" if team names were not in query params
                if (TextUtils.isEmpty(m.team1) && !TextUtils.isEmpty(m.title)) {
                    String[] vs = m.title.split("(?i)\\s+(?:vs\\.?|v\\.?|@)\\s+", 2);
                    if (vs.length == 2) {
                        m.team1 = vs[0].trim();
                        m.team2 = vs[1].trim();
                    }
                }

                if (TextUtils.isEmpty(m.title)) continue;
                m.priority = sportPriority(m.category, m.league, m.logo1 != null || m.logo2 != null);
                out.add(m);
            }
        } catch (Throwable t) {
            Log.w(TAG, "fetch " + url, t);
        }
        return out;
    }

    private static int sportPriority(String cat, String league, boolean hasLogos) {
        String c = cat == null ? "" : cat.toLowerCase(Locale.ROOT);
        String l = league == null ? "" : league.toLowerCase(Locale.ROOT);
        int base;
        if (c.contains("cricket") || l.contains("cricket") || l.contains("ipl") || l.contains("icc")) base = 0;
        else if (c.contains("football") || c.contains("soccer") || l.contains("premier") || l.contains("champions") || l.contains("liga")) base = 1;
        else if (c.contains("motor") || l.contains("formula") || l.contains("f1") || l.contains("motogp")) base = 2;
        else if (c.contains("basketball") || l.contains("nba")) base = 3;
        else if (c.contains("tennis") || l.contains("atp") || l.contains("wta")) base = 4;
        else if (c.contains("mma") || l.contains("ufc")) base = 5;
        else if (c.contains("american") || l.contains("nfl")) base = 6;
        else if (c.contains("hockey") || c.contains("baseball") || c.contains("rugby")) base = 7;
        else base = 9;
        return base * 2 + (hasLogos ? 0 : 1);
    }

    private static String cleanTitle(String raw) {
        if (raw == null) return "";
        String s = raw.replaceAll("^(?:\\s*[\\p{So}\\p{Cn}\\uFE0F\\u200D]+\\s*)+", "");
        s = s.replaceFirst("(?i)^LIVE\\s*[:\\-]?\\s*", "");
        return s.trim();
    }

    private static String prettyCat(String cat) {
        if (TextUtils.isEmpty(cat)) return "";
        String s = cat.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String nonEmpty(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }

    static String initials(String team) {
        if (TextUtils.isEmpty(team)) return "?";
        String[] parts = team.trim().split("\\s+");
        if (parts.length >= 2) {
            return ("" + parts[0].charAt(0) + parts[1].charAt(0)).toUpperCase(Locale.ROOT);
        }
        return team.substring(0, Math.min(3, team.length())).toUpperCase(Locale.ROOT);
    }

    /** Return a copy of matches prioritized for the user's selected sport and team. */
    static Result prioritize(Result src, String sportKey, String teamName) {
        if (src == null) return null;
        Result out = new Result();
        out.liveCount = src.liveCount;
        out.upcomingCount = src.upcomingCount;
        out.matches.addAll(src.matches);
        final String sp = sportKey == null ? "" : sportKey.toLowerCase(Locale.ROOT);
        final String tm = teamName == null ? "" : teamName.toLowerCase(Locale.ROOT).trim();
        Collections.sort(out.matches, (a, b) -> {
            int sa = matchRelevance(a, sp, tm);
            int sb = matchRelevance(b, sp, tm);
            if (sa != sb) return Integer.compare(sa, sb);
            if (a.live != b.live) return a.live ? -1 : 1;
            return Integer.compare(a.priority, b.priority);
        });
        return out;
    }

    private static int matchRelevance(Match m, String sp, String tm) {
        String title = m.title == null ? "" : m.title.toLowerCase(Locale.ROOT);
        String cat = m.category == null ? "" : m.category.toLowerCase(Locale.ROOT);
        String lg = m.league == null ? "" : m.league.toLowerCase(Locale.ROOT);
        if (!TextUtils.isEmpty(tm) && title.contains(tm)) return 0;
        boolean sportHit = false;
        if ("football".equals(sp)) {
            sportHit = cat.contains("football") || cat.contains("soccer")
                    || lg.contains("liga") || lg.contains("premier") || lg.contains("champions")
                    || lg.contains("serie a") || lg.contains("bundesliga") || lg.contains("ligue");
        } else if ("cricket".equals(sp)) {
            sportHit = cat.contains("cricket") || lg.contains("cricket") || lg.contains("ipl")
                    || lg.contains("icc") || lg.contains("bbl") || lg.contains("t20") || lg.contains("test");
        } else if ("basketball".equals(sp)) {
            sportHit = cat.contains("basketball") || lg.contains("nba") || lg.contains("wnba")
                    || lg.contains("ncaa") || lg.contains("euroleague") || lg.contains("fiba");
        } else if ("f1".equals(sp)) {
            sportHit = cat.contains("motor") || cat.contains("f1") || lg.contains("formula")
                    || lg.contains("f1") || title.contains("grand prix") || title.contains("f1");
        } else if ("motogp".equals(sp)) {
            sportHit = cat.contains("motor") || cat.contains("moto") || lg.contains("motogp")
                    || lg.contains("moto2") || lg.contains("moto3") || title.contains("motogp");
        }
        return sportHit ? 1 : 2;
    }

    /** Open the match directly inside Nuvio so the user sees streams for that match. */
    static boolean open(Context c, Match m) {
        if (m == null || TextUtils.isEmpty(m.id)) return Apps.launchPackage(c, U.nuvioPkg(c));
        String enc = Uri.encode(m.id);
        String[] links = {
                "nuvio://detail/tv/" + enc,
                "nuvio://tv/" + enc,
                "nuvio://meta?type=tv&id=" + enc
        };
        for (String l : links) {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(l))
                    .setPackage(U.nuvioPkg(c))
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if (Apps.start(c, i)) {
                Apps.noteLaunch(c, U.nuvioPkg(c));
                return true;
            }
        }
        return Apps.launchPackage(c, U.nuvioPkg(c));
    }

    static boolean hasAddon(Context c) {
        if (c == null) return false;
        if (U.prefs(c).getBoolean(U.P_SPORTS_ADDON, false)) return true;
        for (Addons.Addon a : Addons.list(c)) {
            if (a != null && a.url != null && a.url.toLowerCase(Locale.ROOT).contains("nuviosports.xyz")) {
                return true;
            }
        }
        return false;
    }

    /** Shows the Nuvio Live Sports setup QR modal (nuviosports.xyz) and opens Nuvio. */
    static void showAddonDialog(final android.app.Activity act, final Runnable onNuvioOpened) {
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        final String url = BASE;
        final android.app.Dialog dlg = new android.app.Dialog(act, android.R.style.Theme_Translucent_NoTitleBar);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x9906080E));
            dlg.getWindow().setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT);
            dlg.getWindow().setDimAmount(0.70f);
        }

        android.widget.LinearLayout card = U.col(act);
        card.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        card.setPadding(V.dp(28), V.dp(24), V.dp(28), V.dp(24));
        card.setBackground(Finish.panel(card, V.dpf(22),
                new Glass.Panel(card, 22f, 0xCC11141C, 210)));

        android.widget.TextView eye = V.text(act, "NUVIO LIVE SPORTS", 10f, 700, 0xFFD8B66A);
        eye.setLetterSpacing(0.14f);
        card.addView(eye);

        android.widget.TextView ttl = V.text(act, "Install Add-on", 22f, 800, V.TEXT);
        android.widget.LinearLayout.LayoutParams tp = new android.widget.LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        tp.topMargin = V.dp(6);
        card.addView(ttl, tp);

        android.widget.TextView sub = V.dim(V.text(act,
                "Configure sports & channels at nuviosports.xyz on your phone, then install the add-on inside Nuvio to stream live matches.",
                11.5f, 400, V.TEXT), 0.78f);
        sub.setGravity(android.view.Gravity.CENTER);
        android.widget.LinearLayout.LayoutParams sp = new android.widget.LinearLayout.LayoutParams(V.dp(340), U.WRAP);
        sp.topMargin = V.dp(6);
        card.addView(sub, sp);

        android.graphics.Bitmap qr = QrCode.toBitmap(url, V.dp(168));
        if (qr != null) {
            android.widget.ImageView qrView = new android.widget.ImageView(act);
            qrView.setImageBitmap(qr);
            qrView.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            V.round(qrView, 14f);
            android.widget.LinearLayout.LayoutParams qp = new android.widget.LinearLayout.LayoutParams(V.dp(168), V.dp(168));
            qp.topMargin = V.dp(16);
            card.addView(qrView, qp);
        }

        android.widget.TextView urlTv = V.dim(V.text(act, url, 11.5f, 600, V.TEXT), 0.72f);
        android.widget.LinearLayout.LayoutParams up = new android.widget.LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        up.topMargin = V.dp(10);
        card.addView(urlTv, up);

        android.widget.LinearLayout btns = U.row(act);
        btns.setGravity(android.view.Gravity.CENTER);
        btns.setClipChildren(false);
        btns.setClipToPadding(false);

        final android.widget.LinearLayout openBtn = V.pill(act, 36, 18, 18);
        openBtn.addView(V.text(act, "Open Nuvio", 11.5f, 700, V.TEXT));
        V.tint(openBtn, V.TEXT);
        openBtn.setBackground(Finish.onPicture(openBtn, V.dpf(18), false, V.shape(0x1EFFFFFF, 18, 0x38FFFFFF)));
        openBtn.setOnFocusChangeListener((v, has) -> {
            openBtn.setBackground(has
                    ? Finish.onPicture(openBtn, V.dpf(18), true, V.cinemaSurface(true, 18))
                    : Finish.onPicture(openBtn, V.dpf(18), false, V.shape(0x1EFFFFFF, 18, 0x38FFFFFF)));
            V.tint(openBtn, V.TEXT);
            V.focusShadow(openBtn, has);
            openBtn.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f)
                    .setDuration(V.FOCUS_MS).setInterpolator(V.EASE_OUT).start();
        });
        openBtn.setOnClickListener(v -> {
            if (Apps.launchPackage(act, U.nuvioPkg(act))) {
                U.prefs(act).edit().putBoolean(U.P_SPORTS_ADDON, true).apply();
                if (onNuvioOpened != null) onNuvioOpened.run();
                dlg.dismiss();
            } else {
                Say.show(act, "Install Nuvio first to add Live Sports", android.widget.Toast.LENGTH_LONG);
            }
        });
        btns.addView(openBtn, new android.widget.LinearLayout.LayoutParams(U.WRAP, V.dp(36)));

        final android.widget.LinearLayout closeBtn = V.pill(act, 36, 20, 20);
        closeBtn.addView(V.text(act, "Close", 11.5f, 700, V.TEXT));
        V.tint(closeBtn, V.TEXT);
        closeBtn.setBackground(Finish.onPicture(closeBtn, V.dpf(18), true, V.cinemaSurface(true, 18)));
        closeBtn.setOnFocusChangeListener((v, has) -> {
            closeBtn.setBackground(has
                    ? Finish.onPicture(closeBtn, V.dpf(18), true, V.cinemaSurface(true, 18))
                    : Finish.onPicture(closeBtn, V.dpf(18), false, V.shape(0x1EFFFFFF, 18, 0x38FFFFFF)));
            V.tint(closeBtn, V.TEXT);
            V.focusShadow(closeBtn, has);
            closeBtn.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f)
                    .setDuration(V.FOCUS_MS).setInterpolator(V.EASE_OUT).start();
        });
        closeBtn.setOnClickListener(v -> dlg.dismiss());
        android.widget.LinearLayout.LayoutParams clp = new android.widget.LinearLayout.LayoutParams(U.WRAP, V.dp(36));
        clp.leftMargin = V.dp(10);
        btns.addView(closeBtn, clp);

        android.widget.LinearLayout.LayoutParams bp = new android.widget.LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        bp.topMargin = V.dp(16);
        card.addView(btns, bp);

        android.widget.FrameLayout wrap = new android.widget.FrameLayout(act);
        wrap.addView(card, U.flp(U.WRAP, U.WRAP, android.view.Gravity.CENTER));
        dlg.setContentView(wrap);
        dlg.show();
        closeBtn.post(closeBtn::requestFocus);
    }

    /** One-click install of the Nuvio Live Sports addon inside Nuvio. */
    static boolean installAddon(Context c) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(MANIFEST_DEEP_LINK)).setPackage(U.nuvioPkg(c));
        if (Apps.start(c, i)) {
            Apps.noteLaunch(c, U.nuvioPkg(c));
            U.prefs(c).edit().putBoolean(U.P_SPORTS_ADDON, true).apply();
            return true;
        }
        return Apps.launchPackage(c, U.nuvioPkg(c));
    }
}
