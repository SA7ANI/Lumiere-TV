package com.lumiere.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.widget.EditText;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * PublicMetaDB integration: Bearer-token personalized Picks for Spotlight & For you,
 * plus optional watch-history sync via /api/external/watched.
 */
final class PublicMetaDb {
    private static final String TAG = "PublicMetaDb";
    static final String P_KEY = "pmdb_api_key";
    static final String P_SYNC = "pmdb_sync_history";
    static final String P_CACHE = "pmdb_picks_cache";
    static final String P_CACHE_AT = "pmdb_picks_at";
    private static final String P_SYNCED = "pmdb_synced_keys";
    private static final long CACHE_TTL_MS = 3L * 3600_000L;

    private static final String[] PICK_ENDPOINTS = {
            "https://publicmetadb.com/api/external/picks",
            "https://publicmetadb.com/api/picks",
            "https://api.publicmetadb.com/picks",
            "https://publicmetadb.com/api/external/lists"
    };
    private static final String WATCHED_ENDPOINT = "https://publicmetadb.com/api/external/watched";

    private PublicMetaDb() {}

    static String apiKey(Context c) {
        return U.prefs(c).getString(P_KEY, "").trim();
    }

    static boolean isConnected(Context c) {
        return !apiKey(c).isEmpty();
    }

    static boolean isSyncEnabled(Context c) {
        return isConnected(c) && U.prefs(c).getBoolean(P_SYNC, false);
    }

    static String statusLabel(Context c) {
        String m = PhoneSetup.maskSecret(apiKey(c));
        if (m.isEmpty()) return Tr.s(R.string.value_not_set);
        return isSyncEnabled(c) ? m + " · Sync on" : m;
    }

    /** Loads cached PublicMetaDB Picks, refreshing in the background if stale or forced. */
    static List<Nuvio.Item> loadPicks(Context c, boolean force) {
        String key = apiKey(c);
        if (key.isEmpty()) return new ArrayList<>();
        SharedPreferences p = U.prefs(c);
        long age = System.currentTimeMillis() - p.getLong(P_CACHE_AT, 0L);
        String raw = p.getString(P_CACHE, "");
        if (!force && !raw.isEmpty() && age < CACHE_TTL_MS) {
            List<Nuvio.Item> cached = parseCached(raw);
            if (!cached.isEmpty()) return cached;
        }
        return fetchPicks(c, key);
    }

    private static List<Nuvio.Item> fetchPicks(Context c, String key) {
        List<Nuvio.Item> out = new ArrayList<>();
        String body = null;
        for (String ep : PICK_ENDPOINTS) {
            try {
                Answer a = request("GET", ep, key, null);
                if (a.code >= 200 && a.code < 300 && !TextUtils.isEmpty(a.body)) {
                    body = a.body;
                    break;
                }
            } catch (Throwable ignored) {}
        }
        if (TextUtils.isEmpty(body)) return parseCached(U.prefs(c).getString(P_CACHE, ""));

        JSONArray arr = extractArray(body);
        if (arr == null || arr.length() == 0) return parseCached(U.prefs(c).getString(P_CACHE, ""));

        String tmdbKey = Streaming.tmdbKey(c);
        String lang = Streaming.contentLanguage(c);
        Set<String> seen = new HashSet<>();

        for (int i = 0; i < arr.length() && out.size() < 24; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Nuvio.Item it = parsePick(o);
            if (it == null) continue;
            String dedup = HomeActivity.mediaType(it) + ":" + (it.tmdbId > 0 ? it.tmdbId : it.title);
            if (!seen.add(dedup)) continue;

            if (it.tmdbId > 0 && !TextUtils.isEmpty(tmdbKey)
                    && (TextUtils.isEmpty(it.thumb) || TextUtils.isEmpty(it.title))) {
                enrichFromTmdb(c, it, tmdbKey, lang);
            }
            if (!TextUtils.isEmpty(it.title) && SpotSource.picture(it) != null) {
                it.channel = "PublicMetaDB Pick";
                it.spot = "PUBLICMETADB PICK";
                out.add(it);
            }
        }

        if (!out.isEmpty()) {
            saveCache(c, out);
        }
        return out;
    }

    private static Nuvio.Item parsePick(JSONObject o) {
        JSONObject ids = o.optJSONObject("ids");
        long tmdb = o.optLong("tmdb_id", o.optLong("tmdbId",
                ids != null ? ids.optLong("tmdb", 0L) : 0L));
        if (tmdb <= 0) tmdb = o.optLong("id", 0L);

        String rawType = o.optString("type", o.optString("media_type", "movie")).toLowerCase(Locale.ROOT);
        boolean isSeries = rawType.contains("tv") || rawType.contains("series") || rawType.contains("show");
        String type = isSeries ? "series" : "movie";

        String title = o.optString("title", o.optString("name", "")).trim();
        String year = o.optString("year", o.optString("release_year", "")).trim();
        if (year.isEmpty()) {
            String rd = o.optString("release_date", o.optString("first_air_date", ""));
            if (rd.length() >= 4) year = rd.substring(0, 4);
        }

        Nuvio.Item it = new Nuvio.Item();
        it.type = type;
        it.tmdbId = tmdb;
        it.matchId = tmdb;
        it.title = title;
        it.year = year;
        it.desc = o.optString("overview", o.optString("description", "")).trim();
        it.poster = optImage(o, "poster", "poster_path", "posterUrl");
        it.thumb = optImage(o, "backdrop", "backdrop_path", "backdropUrl");
        if (TextUtils.isEmpty(it.thumb)) it.thumb = it.poster;
        double vote = o.optDouble("vote_average", o.optDouble("rating", 0));
        if (vote > 0) it.rating = String.format(Locale.US, "%.1f", vote);
        it.pkg = U.NUVIO;
        if (tmdb > 0) it.imdbId = "tmdb:" + tmdb;
        return (tmdb > 0 || !title.isEmpty()) ? it : null;
    }

    private static String optImage(JSONObject o, String... keys) {
        for (String k : keys) {
            String v = o.optString(k, "").trim();
            if (v.isEmpty() || "null".equals(v)) continue;
            if (v.startsWith("http://") || v.startsWith("https://")) return v;
            if (v.startsWith("/")) return "https://image.tmdb.org/t/p/w1280" + v;
        }
        return null;
    }

    private static void enrichFromTmdb(Context c, Nuvio.Item it, String tmdbKey, String lang) {
        try {
            String path = "series".equals(HomeActivity.mediaType(it)) ? "tv" : "movie";
            String url = "https://api.themoviedb.org/3/" + path + "/" + it.tmdbId
                    + "?api_key=" + tmdbKey + "&language=" + lang;
            String raw = Http.get(url);
            if (TextUtils.isEmpty(raw)) return;
            JSONObject d = new JSONObject(raw);
            if (TextUtils.isEmpty(it.title)) {
                it.title = d.optString("title", d.optString("name", "")).trim();
            }
            if (TextUtils.isEmpty(it.desc)) {
                it.desc = d.optString("overview", "").trim();
            }
            String bd = d.optString("backdrop_path", "");
            if (!bd.isEmpty() && !"null".equals(bd)) {
                it.thumb = "https://image.tmdb.org/t/p/w1280" + bd;
            }
            String ps = d.optString("poster_path", "");
            if (!ps.isEmpty() && !"null".equals(ps)) {
                it.poster = "https://image.tmdb.org/t/p/w500" + ps;
            }
            double v = d.optDouble("vote_average", 0);
            if (v > 0 && TextUtils.isEmpty(it.rating)) {
                it.rating = String.format(Locale.US, "%.1f", v);
            }
            if (TextUtils.isEmpty(it.year)) {
                String rd = d.optString("release_date", d.optString("first_air_date", ""));
                if (rd.length() >= 4) it.year = rd.substring(0, 4);
            }
        } catch (Throwable ignored) {}
    }

    /** Optional background watch-history sync to PublicMetaDB (/api/external/watched). */
    static void syncWatched(Context c, List<Nuvio.Item> items) {
        if (!isSyncEnabled(c) || items == null || items.isEmpty()) return;
        String key = apiKey(c);
        SharedPreferences p = U.prefs(c);
        Set<String> synced = new HashSet<>(p.getStringSet(P_SYNCED, new HashSet<>()));
        JSONArray payload = new JSONArray();
        List<String> newly = new ArrayList<>();
        for (Nuvio.Item it : items) {
            if (it == null || it.tmdbId <= 0) continue;
            String t = "series".equals(HomeActivity.mediaType(it)) ? "show" : "movie";
            String k = t + ":" + it.tmdbId;
            if (synced.contains(k)) continue;
            try {
                JSONObject obj = new JSONObject();
                obj.put("tmdb_id", it.tmdbId);
                obj.put("type", t);
                if (!TextUtils.isEmpty(it.title)) obj.put("title", it.title);
                payload.put(obj);
                newly.add(k);
            } catch (Throwable ignored) {}
            if (newly.size() >= 20) break;
        }
        if (payload.length() == 0) return;
        try {
            JSONObject body = new JSONObject();
            body.put("items", payload);
            Answer a = request("POST", WATCHED_ENDPOINT, key, body.toString());
            if (a.code >= 200 && a.code < 300) {
                synced.addAll(newly);
                p.edit().putStringSet(P_SYNCED, synced).apply();
            }
        } catch (Throwable t) {
            Log.w(TAG, "syncWatched failed", t);
        }
    }

    /** Settings menu for PublicMetaDB API Key (goes straight to Phone Setup QR when not connected). */
    static void openMenu(final Activity act, final GlassMenu menu, final Runnable onPhoneSetup, final Runnable onChange) {
        final boolean has = isConnected(act);
        if (!has && onPhoneSetup != null) {
            onPhoneSetup.run();
            return;
        }
        final boolean sync = isSyncEnabled(act);
        List<String> opts = new ArrayList<>();
        opts.add("Add from Phone Setup (QR)");
        opts.add(has ? "Edit key on TV" : "Enter key on TV");
        if (has) {
            opts.add("Sync watch history: " + (sync ? "On" : "Off"));
            opts.add("Refresh Picks now");
            opts.add("Clear API key");
        }
        menu.show("PublicMetaDB", opts.toArray(new String[0]), which -> {
            if (which == 0) {
                if (onPhoneSetup != null) onPhoneSetup.run();
            } else if (which == 1) {
                promptApiKey(act, onChange);
            } else if (has && which == 2) {
                U.prefs(act).edit().putBoolean(P_SYNC, !sync).apply();
                if (onChange != null) onChange.run();
            } else if (has && which == 3) {
                Say.show(act, "Refreshing PublicMetaDB Picks…", Toast.LENGTH_SHORT);
                U.IO.execute(() -> {
                    List<Nuvio.Item> items = loadPicks(act, true);
                    U.MAIN.post(() -> {
                        Say.show(act, items.isEmpty()
                                ? "No picks returned — check your API key"
                                : "Loaded " + items.size() + " PublicMetaDB Picks", Toast.LENGTH_SHORT);
                        if (onChange != null) onChange.run();
                    });
                });
            } else if (has && which == 4) {
                U.prefs(act).edit().remove(P_KEY).remove(P_CACHE).remove(P_CACHE_AT).apply();
                if (SpotSource.PMDB.equals(SpotSource.of(U.prefs(act)))) {
                    U.prefs(act).edit().putString(U.P_SPOT_SOURCE, SpotSource.PICKS).apply();
                }
                Say.show(act, "PublicMetaDB disconnected", Toast.LENGTH_SHORT);
                if (onChange != null) onChange.run();
            }
        });
    }

    static void promptApiKey(final Activity act, final Runnable onChange) {
        final EditText input = new EditText(act);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        input.setHint("pm-...");
        input.setText(apiKey(act));
        input.setSelection(input.getText().length());
        new AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("PublicMetaDB API Key")
                .setMessage("Paste your free Bearer API key from publicmetadb.com (Settings → API) to feed Picks into Spotlight & For you.")
                .setView(input)
                .setPositiveButton(Tr.s(R.string.save), (d, w) -> {
                    final String key = input.getText().toString().trim();
                    if (key.isEmpty()) {
                        U.prefs(act).edit().remove(P_KEY).remove(P_CACHE).remove(P_CACHE_AT).apply();
                        if (onChange != null) onChange.run();
                        return;
                    }
                    Say.show(act, "Verifying PublicMetaDB key…", Toast.LENGTH_SHORT);
                    U.IO.execute(() -> {
                        int code = verifyKey(key);
                        U.MAIN.post(() -> {
                            if (code == 401 || code == 403) {
                                Say.show(act, "Invalid PublicMetaDB API key", Toast.LENGTH_LONG);
                                return;
                            }
                            U.prefs(act).edit().putString(P_KEY, key).remove(P_CACHE_AT).apply();
                            U.IO.execute(() -> {
                                List<Nuvio.Item> items = loadPicks(act, true);
                                U.MAIN.post(() -> {
                                    Say.show(act, items.isEmpty()
                                            ? "PublicMetaDB key saved"
                                            : "Connected — loaded " + items.size() + " Picks", Toast.LENGTH_SHORT);
                                    if (onChange != null) onChange.run();
                                });
                            });
                        });
                    });
                })
                .setNegativeButton(Tr.s(R.string.cancel), null)
                .show();
    }

    static int verifyKey(String key) {
        try {
            Answer a = request("GET", WATCHED_ENDPOINT, key, null);
            return a.code;
        } catch (Throwable t) {
            return 0;
        }
    }

    private static JSONArray extractArray(String raw) {
        try {
            String t = raw.trim();
            if (t.startsWith("[")) return new JSONArray(t);
            JSONObject o = new JSONObject(t);
            for (String k : new String[] {"picks", "items", "results", "data", "lists"}) {
                JSONArray a = o.optJSONArray(k);
                if (a != null) return a;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void saveCache(Context c, List<Nuvio.Item> items) {
        try {
            JSONArray arr = new JSONArray();
            for (Nuvio.Item it : items) {
                JSONObject o = new JSONObject();
                o.put("type", HomeActivity.mediaType(it));
                o.put("tmdbId", it.tmdbId);
                o.put("title", it.title == null ? "" : it.title);
                o.put("year", it.year == null ? "" : it.year);
                o.put("overview", it.desc == null ? "" : it.desc);
                o.put("poster", it.poster == null ? "" : it.poster);
                o.put("thumb", it.thumb == null ? "" : it.thumb);
                o.put("rating", it.rating == null ? "" : it.rating);
                arr.put(o);
            }
            U.prefs(c).edit()
                    .putString(P_CACHE, arr.toString())
                    .putLong(P_CACHE_AT, System.currentTimeMillis())
                    .apply();
        } catch (Throwable ignored) {}
    }

    private static List<Nuvio.Item> parseCached(String raw) {
        List<Nuvio.Item> out = new ArrayList<>();
        if (TextUtils.isEmpty(raw)) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Nuvio.Item it = new Nuvio.Item();
                it.type = o.optString("type", "movie");
                it.tmdbId = o.optLong("tmdbId", 0L);
                it.matchId = it.tmdbId;
                it.title = o.optString("title", "");
                it.year = o.optString("year", "");
                it.desc = o.optString("overview", "");
                it.poster = o.optString("poster", "");
                it.thumb = o.optString("thumb", "");
                it.rating = o.optString("rating", "");
                it.pkg = U.NUVIO;
                if (it.tmdbId > 0) it.imdbId = "tmdb:" + it.tmdbId;
                it.channel = "PublicMetaDB Pick";
                it.spot = "PUBLICMETADB PICK";
                if (!it.title.isEmpty()) out.add(it);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static final class Answer {
        final int code;
        final String body;
        Answer(int code, String body) { this.code = code; this.body = body; }
    }

    private static Answer request(String method, String urlStr, String bearer, String jsonBody) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(12_000);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("Authorization", "Bearer " + bearer);
        if (jsonBody != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
            }
        }
        int code = conn.getResponseCode();
        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
        }
        conn.disconnect();
        return new Answer(code, sb.toString());
    }
}
