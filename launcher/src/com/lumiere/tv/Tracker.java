package com.lumiere.tv;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Watch-progress tracker integration ({@link Simkl} or {@link MdbList}) with OAuth device-code
 * QR sign-in, per-profile storage, and Liquid Glass Settings UI.
 */
abstract class Tracker {
    static final Tracker SIMKL = new Simkl(), MDBLIST = new MdbList();
    static final Tracker[] ALL = {SIMKL, MDBLIST};
    static final long REST = 15 * 60_000;
    static final int OFF = 0, ON = 1, SIGN_IN = 2;
    static final String READ = "read:";
    static final ExecutorService ONE = Executors.newSingleThreadExecutor();

    private static final int MOST = 100;
    private static final String ON_KEY = "on", OVER = "over", ROOM = "room", SEEN = "seen:", PART = "part:";

    final String name, site;
    final String app;
    private final String file;
    private final String scope, device, token, revoke, activities;
    private final String[][] parts;

    Tracker(String name, String site, String file, String app, String scope, String device, String token, String revoke, String activities, String[]... parts) {
        this.name = name;
        this.site = site;
        this.file = file;
        this.app = app;
        this.scope = scope;
        this.device = device;
        this.token = token;
        this.revoke = revoke;
        this.activities = activities;
        this.parts = parts;
    }

    long rest() { return REST; }
    boolean byItself() { return false; }

    abstract String url(Context c, String path) throws IOException;
    abstract List<NuvioAccount.Entry> read(int i, JSONArray l);

    final boolean here() { return !app.isEmpty(); }

    static Tracker of(Context c, String person) {
        for (Tracker t : ALL) if (t.on(c, person)) return t;
        return null;
    }

    static final class Over extends Exception {}

    static final class Code {
        final String text, page, link;
        private final String device;
        final long until;
        long every;

        Code(String text, String page, String link, String device, long until, long every) {
            this.text = text;
            this.page = page;
            this.link = link;
            this.device = device;
            this.until = until;
            this.every = every;
        }
    }

    final Code code(Context c) throws IOException {
        SignIn.Answer a = post(c, device, "client_id", app, "scope", scope);
        if (a.code != 200) throw a.bad();
        JSONObject o = a.object();
        String text = o.optString("user_code"), page = o.optString("verification_uri"), link = o.optString("verification_uri_complete"), dev = o.optString("device_code");
        if (text.isEmpty() || dev.isEmpty() || !page.startsWith("https://") || !link.startsWith("https://")) throw a.bad();
        return new Code(text, page.substring(8), link, dev, SystemClock.elapsedRealtime() + o.optLong("expires_in", 900) * 1000, Math.max(5, o.optLong("interval", 5)) * 1000);
    }

    final NuvioAccount.Pass yes(Context c, Code k) throws Over {
        if (SystemClock.elapsedRealtime() >= k.until) throw new Over();
        try {
            SignIn.Answer a = post(c, token, "client_id", app, "grant_type", "urn:ietf:params:oauth:grant-type:device_code", "device_code", k.device);
            if (a.code == 200) return pass(a, "");
            String why = why(a);
            if ("slow_down".equals(why)) k.every += 5000;
            else if (a.code < 500 && a.code != 429 && !"authorization_pending".equals(why)) throw new Over();
        } catch (IOException ignored) {
        }
        return null;
    }

    private static NuvioAccount.Pass pass(SignIn.Answer a, String again) throws IOException {
        JSONObject o = a.object();
        String access = NuvioAccount.text(o, "access_token"), refresh = NuvioAccount.text(o, "refresh_token");
        if (refresh.isEmpty()) refresh = again;
        if (access.isEmpty() || refresh.isEmpty()) throw a.bad();
        return new NuvioAccount.Pass(access, refresh, System.currentTimeMillis() + Math.max(0, o.optLong("expires_in", 0)) * 1000, "", "");
    }

    private static String why(SignIn.Answer a) {
        try {
            return a.object().optString("error");
        } catch (IOException e) {
            return "";
        }
    }

    final boolean on(Context c, String person) { return prefs(c, person).contains(ON_KEY); }

    final int status(Context c, String person) {
        return !on(c, person) ? OFF : prefs(c, person).contains(OVER) ? SIGN_IN : ON;
    }

    final SharedPreferences prefs(Context c, String person) { return c.getSharedPreferences(file + person, Context.MODE_PRIVATE); }

    final boolean connect(Context c, String person, NuvioAccount.Pass p, int people, int restores) {
        try {
            return ONE.submit(() -> connected(c, person, p, people, restores)).get();
        } catch (Exception e) {
            return false;
        }
    }

    private boolean connected(Context c, String person, NuvioAccount.Pass p, int people, int restores) {
        final boolean kept = keep(c, person, p);
        boolean active = false;
        synchronized (Profiles.class) {
            final SharedPreferences mine = prefs(c, person);
            if (kept && people == Profiles.revision(c) && restores == Backup.restoreGeneration()
                    && mine.edit().putBoolean(ROOM, true).commit()) {
                for (Tracker t : ALL) if (t != this) t.drop(c, person);
                active = mine.edit().clear().putBoolean(ON_KEY, true).commit();
            }
            if (active) {
                quiet.remove(person);
            } else {
                mine.edit().remove(ROOM).apply();
                drop(c, person);
            }
        }
        if (!active) gone(c, person, p);
        for (Tracker t : ALL) if (t != this) t.tidy(c);
        return active;
    }

    final void forget(Context c, String person) {
        if (!on(c, person)) return;
        synchronized (Profiles.class) { drop(c, person); }
        tidy(c);
    }

    final void tidy(Context c) {
        if (!kept(c).isEmpty()) ONE.execute(() -> {
            for (String one : kept(c)) if (!on(c, one)) gone(c, one, pass(c, one));
        });
    }

    private void drop(Context c, String person) {
        if (!on(c, person)) return;
        if (!prefs(c, person).edit().clear().commit()) c.deleteSharedPreferences(file + person);
    }

    final void clear(Context c) {
        for (String person : kept(c)) {
            forget(c, person);
            U.prefs(c).edit().remove(U.P_FY_CACHE).apply();
        }
    }

    final void end(Context c, NuvioAccount.Pass p) {
        ONE.execute(() -> {
            try {
                post(c, revoke, "client_id", app, "token", p.refresh);
            } catch (IOException ignored) {
            }
        });
    }

    private final Map<String, NuvioAccount.Pass> passes = new HashMap<>();

    private List<String> kept(Context c) {
        List<String> out = new ArrayList<>();
        String[] all = c.getNoBackupFilesDir().list();
        for (String f : all == null ? new String[0] : all) if (f.matches(file + "\\w+")) out.add(f.substring(file.length()));
        return out;
    }

    private NuvioAccount.Pass pass(Context c, String person) {
        NuvioAccount.Pass p = passes.get(person);
        if (p != null) return p;
        try {
            JSONObject o = SignIn.read(c, file + person);
            passes.put(person, p = new NuvioAccount.Pass(o.optString("a"), o.optString("r"), o.optLong("t"), "", ""));
            return p;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean keep(Context c, String person, NuvioAccount.Pass p) {
        passes.put(person, p);
        try {
            SignIn.write(c, file + person, new JSONObject().put("a", p.access).put("r", p.refresh).put("t", p.until));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void gone(Context c, String person, NuvioAccount.Pass p) {
        passes.remove(person);
        SignIn.delete(c, file + person);
        if (p != null) end(c, p);
    }

    private NuvioAccount.Pass renewed(Context c, String person, NuvioAccount.Pass old) throws Exception {
        SignIn.Answer a = post(c, token, "client_id", app, "grant_type", "refresh_token", "refresh_token", old.refresh);
        if ("invalid_grant".equals(why(a))) throw new NuvioAccount.SignedOut();
        heard(person, a);
        if (a.code != 200) throw a.bad();
        NuvioAccount.Pass next = pass(a, old.refresh);
        keep(c, person, next);
        return next;
    }

    String alsoWhen(int part) { return ""; }

    final boolean fetch(Context c, String person) throws Exception {
        final SharedPreferences p = prefs(c, person);
        if (p.contains(OVER)) throw new NuvioAccount.SignedOut();
        Map<String, String> got = new HashMap<>();
        try {
            JSONObject moved = ask(c, person, activities).object();
            for (int i = 0; i < parts.length; i++) {
                StringBuilder now = new StringBuilder();
                boolean any = false;
                for (String k : parts[i][2].split(" ")) {
                    int dot = k.indexOf('.');
                    JSONObject o = dot < 0 ? moved : moved.optJSONObject(k.substring(0, dot));
                    String at = o == null ? "" : NuvioAccount.text(o, k.substring(dot + 1));
                    any |= !at.isEmpty();
                    now.append(at).append(' ');
                }
                now.append(alsoWhen(i));
                if (now.toString().equals(p.getString(SEEN + i, null))) continue;
                JSONArray l = any ? list(ask(c, person, parts[i][0]), parts[i][1]) : new JSONArray();
                got.put(SEEN + i, now.toString());
                got.put(PART + i, encodeEntries(newest(read(i, l))));
            }
        } catch (NuvioAccount.SignedOut e) {
            synchronized (Profiles.class) { if (p.contains(ON_KEY)) p.edit().putBoolean(OVER, true).commit(); }
            throw e;
        }
        if (got.isEmpty()) return false;
        synchronized (Profiles.class) {
            if (!p.contains(ON_KEY)) return false;
            SharedPreferences.Editor ed = p.edit();
            for (Map.Entry<String, String> e : got.entrySet()) ed.putString(e.getKey(), e.getValue());
            List<NuvioAccount.Entry> all = new ArrayList<>();
            for (int i = 0; i < parts.length; i++) {
                String raw = got.containsKey(PART + i) ? got.get(PART + i) : p.getString(PART + i, null);
                all.addAll(decodeEntries(raw));
            }
            ed.putString(READ + person, encodeEntries(newestEntries(all))).commit();
        }
        return true;
    }

    final List<NuvioAccount.Entry> cachedEntries(Context c, String person) {
        return decodeEntries(prefs(c, person).getString(READ + person, null));
    }

    private final Map<String, Long> quiet = new ConcurrentHashMap<>();
    private final Map<String, Integer> left = new ConcurrentHashMap<>();

    private void heard(String person, SignIn.Answer a) {
        if (a.rest > 0) quiet.put(person, SystemClock.elapsedRealtime() + a.rest);
        else quiet.remove(person);
        if (a.left >= 0) left.put(person, a.left);
        else if (a.code == 200) left.remove(person);
    }

    final boolean sparing(String person) {
        Integer n = left.get(person);
        return n != null && n < 300;
    }

    private SignIn.Answer ask(Context c, String person, String path) throws Exception {
        NuvioAccount.Pass p = on(c, person) ? pass(c, person) : null;
        if (p == null) throw new NuvioAccount.SignedOut();
        final Long q = quiet.get(person);
        if (q != null && SystemClock.elapsedRealtime() < q) throw new IOException();
        if (System.currentTimeMillis() > p.until - 60_000) p = renewed(c, person, p);
        SignIn.Answer a = get(c, path, p);
        if (a.code == 401) a = get(c, path, renewed(c, person, p));
        heard(person, a);
        if (a.code != 200) throw a.bad();
        return a;
    }

    private SignIn.Answer get(Context c, String path, NuvioAccount.Pass p) throws IOException {
        return SignIn.send(url(c, path), null, "Authorization", "Bearer " + p.access);
    }

    private SignIn.Answer post(Context c, String path, String... with) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < with.length; i += 2) b.append(i == 0 ? "" : "&").append(with[i]).append('=').append(form(with[i + 1]));
        return SignIn.send(url(c, path), b.toString(), "Content-Type", "application/x-www-form-urlencoded");
    }

    static String form(String s) throws IOException { return URLEncoder.encode(s, "UTF-8"); }

    private static JSONArray list(SignIn.Answer a, String name) throws IOException {
        String s = a.body.trim();
        if (s.equals("null") || s.equals("[]") || s.equals("{}")) return new JSONArray();
        JSONArray l = name.isEmpty() ? a.list() : a.object().optJSONArray(name);
        if (l == null) throw a.bad();
        return l;
    }

    static NuvioAccount.Entry halfway(NuvioAccount.Entry e, double share, boolean done) {
        final boolean film = "movie".equals(e.type);
        if (!(share > 0) || film && share < 2) return null;
        if (!film && (e.season < 1 || e.episode < 1)) e.season = e.episode = 0;
        e.done = done || share >= 90;
        if (e.done && !film && e.season == 0) return null;
        e.position = Math.min(Math.round(share * 1000), Nuvio.PERCENT_ONLY_MS);
        e.duration = Nuvio.PERCENT_ONLY_MS;
        return e;
    }

    static NuvioAccount.Entry entry(JSONObject title, boolean film, String when) {
        JSONObject ids = title.optJSONObject("ids");
        if (ids == null) return null;
        String imdb = NuvioAccount.text(ids, "imdb"), tmdb = NuvioAccount.text(ids, "tmdb");
        NuvioAccount.Entry e = new NuvioAccount.Entry();
        e.id = imdb.matches("tt\\d+") ? imdb : tmdb.matches("\\d{1,9}") ? "tmdb:" + tmdb : "";
        e.type = film ? "movie" : "series";
        e.video = "";
        e.at = parseIsoMillis(when);
        if (e.at <= 0) return null;
        return e.id.isEmpty() ? null : e;
    }

    private static long parseIsoMillis(String when) {
        if (when == null || when.isEmpty()) return 0;
        try {
            String iso = when;
            int tzOffsetSec = 0;
            if (iso.endsWith("Z") || iso.endsWith("z")) {
                iso = iso.substring(0, iso.length() - 1);
            } else {
                int tIdx = iso.indexOf('T');
                if (tIdx >= 0) {
                    int plus = iso.indexOf('+', tIdx);
                    int minus = iso.indexOf('-', tIdx);
                    int zIdx = plus >= 0 ? plus : minus;
                    if (zIdx > tIdx) {
                        String z = iso.substring(zIdx);
                        iso = iso.substring(0, zIdx);
                        int sign = z.charAt(0) == '-' ? -1 : 1;
                        String zn = z.substring(1).replace(":", "");
                        if (zn.length() >= 2) {
                            int zh = Integer.parseInt(zn.substring(0, 2));
                            int zm = zn.length() >= 4 ? Integer.parseInt(zn.substring(2, 4)) : 0;
                            tzOffsetSec = sign * (zh * 3600 + zm * 60);
                        }
                    }
                }
            }
            int dot = iso.indexOf('.');
            if (dot >= 0) iso = iso.substring(0, dot);
            SimpleDateFormat fmt = new SimpleDateFormat(
                    iso.length() > 16 ? "yyyy-MM-dd'T'HH:mm:ss" : "yyyy-MM-dd'T'HH:mm", Locale.US);
            fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = fmt.parse(iso);
            return d == null ? 0 : d.getTime() - tzOffsetSec * 1000L;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    static List<NuvioAccount.Entry> newestByTitle(List<NuvioAccount.Entry> all) {
        return newestEntries(all);
    }

    private static List<NuvioAccount.Entry> newestEntries(List<NuvioAccount.Entry> all) {
        List<NuvioAccount.Entry> copy = new ArrayList<>(all);
        Collections.sort(copy, (a, b) -> Long.compare(b.at, a.at));
        Map<String, NuvioAccount.Entry> seen = new HashMap<>();
        List<NuvioAccount.Entry> out = new ArrayList<>();
        for (NuvioAccount.Entry e : copy) {
            String key = e.type + ":" + e.id;
            if (!seen.containsKey(key)) {
                seen.put(key, e);
                out.add(e);
            }
        }
        return out;
    }

    private static List<NuvioAccount.Entry> newest(List<NuvioAccount.Entry> all) {
        List<NuvioAccount.Entry> l = newestEntries(all);
        return l.size() <= MOST ? l : new ArrayList<>(l.subList(0, MOST));
    }

    static String encodeEntries(List<NuvioAccount.Entry> list) {
        JSONArray arr = new JSONArray();
        for (NuvioAccount.Entry e : list) {
            try {
                arr.put(new JSONObject()
                        .put("id", e.id)
                        .put("type", e.type)
                        .put("video", e.video == null ? "" : e.video)
                        .put("season", e.season)
                        .put("episode", e.episode)
                        .put("of", e.of)
                        .put("pos", e.position)
                        .put("dur", e.duration)
                        .put("done", e.done)
                        .put("at", e.at));
            } catch (Throwable ignored) {}
        }
        return arr.toString();
    }

    static List<NuvioAccount.Entry> decodeEntries(String raw) {
        List<NuvioAccount.Entry> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                NuvioAccount.Entry e = new NuvioAccount.Entry();
                e.id = o.optString("id");
                e.type = o.optString("type");
                e.video = o.optString("video");
                e.season = o.optInt("season");
                e.episode = o.optInt("episode");
                e.of = o.optInt("of");
                e.position = o.optLong("pos");
                e.duration = o.optLong("dur");
                e.done = o.optBoolean("done");
                e.at = o.optLong("at");
                if (!e.id.isEmpty()) out.add(e);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    // ---------------------------------------------------------------- Home integration

    private static final Map<String, Long> LAST_LOOK = new ConcurrentHashMap<>();
    private static final long DAYS_90 = 90L * 24 * 60 * 60 * 1000;

    static void into(Context c, Nuvio.Result r) {
        if (c == null || r == null) return;
        String me = Profiles.activeId(c);
        Tracker t = of(c, me);
        if (t == null) return;
        long now = SystemClock.elapsedRealtime();
        Long last = LAST_LOOK.get(me);
        if (last == null || now - last >= t.rest()) {
            LAST_LOOK.put(me, now);
            final Context app = c.getApplicationContext();
            ONE.execute(() -> {
                try {
                    if (t.fetch(app, me)) U.MAIN.post(HomeActivity::continueChanged);
                } catch (Exception ignored) {}
            });
        }
        List<NuvioAccount.Entry> entries = newestEntries(t.cachedEntries(c, me));
        if (entries.isEmpty()) return;
        long cutoff = System.currentTimeMillis() - DAYS_90;
        List<Nuvio.Item> tracked = new ArrayList<>();
        for (NuvioAccount.Entry e : entries) {
            if (tracked.size() >= 20) break;
            if (e.at < cutoff || (e.done && ("movie".equals(e.type) || e.position > 0))) continue;
            Nuvio.Item it = toItem(c, e);
            if (it != null) tracked.add(it);
        }
        if (tracked.isEmpty()) return;
        java.util.Set<String> seen = new java.util.HashSet<>();
        List<Nuvio.Item> merged = new ArrayList<>(tracked);
        for (Nuvio.Item it : tracked) seen.add(it.key());
        for (Nuvio.Item it : r.continueWatching) {
            if (seen.add(it.key())) merged.add(it);
        }
        r.continueWatching.clear();
        r.continueWatching.addAll(merged);
    }

    static Nuvio.Item toItem(Context c, NuvioAccount.Entry e) {
        String key = Streaming.tmdbKey(c);
        if (key == null || key.isEmpty()) return null;
        boolean series = "series".equals(e.type);
        JSONObject o = null;
        long tmdbId = 0;
        if (e.id.startsWith("tmdb:")) {
            try { tmdbId = Long.parseLong(e.id.substring(5)); } catch (NumberFormatException ignored) {}
            if (tmdbId > 0) {
                o = Streaming.cachedObj(c, "https://api.themoviedb.org/3/" + (series ? "tv" : "movie")
                        + "/" + tmdbId + "?api_key=" + key + "&language=" + Streaming.contentLanguage(c));
            }
        } else if (e.id.startsWith("tt")) {
            JSONObject found = Streaming.cachedObj(c, "https://api.themoviedb.org/3/find/" + e.id
                    + "?api_key=" + key + "&external_source=imdb_id&language=" + Streaming.contentLanguage(c));
            if (found != null) {
                JSONArray arr = found.optJSONArray(series ? "tv_results" : "movie_results");
                if (arr != null && arr.length() > 0) o = arr.optJSONObject(0);
                if (o != null) tmdbId = o.optLong("id");
            }
        }
        if (o == null) return null;
        String title = o.optString(series ? "name" : "title");
        if (title.isEmpty()) return null;
        Nuvio.Item it = new Nuvio.Item();
        it.pkg = U.nuvioPkg(c);
        it.type = e.type;
        it.tmdbId = tmdbId;
        if (e.id.startsWith("tt")) it.imdbId = e.id;
        it.title = title;
        String date = o.optString(series ? "first_air_date" : "release_date");
        if (date.length() >= 4) it.year = date.substring(0, 4);
        String posterPath = o.optString("poster_path"), backPath = o.optString("backdrop_path");
        if (!posterPath.isEmpty()) it.posterTall = "https://image.tmdb.org/t/p/w342" + posterPath;
        if (!backPath.isEmpty()) {
            it.thumb = "https://image.tmdb.org/t/p/w780" + backPath;
            it.wide = "https://image.tmdb.org/t/p/original" + backPath;
            it.poster = it.thumb;
        } else if (it.posterTall != null) {
            it.poster = it.posterTall;
        }
        it.watchNext = true;
        boolean next = e.done || e.position <= 0;
        it.watchNextType = next ? Nuvio.Resume.NEXT : Nuvio.Resume.CONTINUE;
        if (!next) {
            it.positionMs = e.position;
            it.durationMs = e.duration;
            it.shareOnly = Nuvio.Resume.shareOnly(true, e.duration);
        }
        it.engaged = e.at;
        if (series && e.season > 0 && e.episode > 0) {
            it.numbered = true;
            it.episode = Tr.s(R.string.episode_code, e.season, e.episode);
        }
        return it;
    }

    // ---------------------------------------------------------------- Lumiere UI

    static String statusLabel(Context c, Tracker t) {
        int st = t.status(c, Profiles.activeId(c));
        if (st == SIGN_IN) return "Sign in again";
        if (st == ON) return "Connected";
        return "Not connected";
    }

    static void openMenu(final Activity act, final Tracker t, final GlassMenu glassMenu, final Runnable onChanged) {
        final String person = Profiles.activeId(act);
        final int st = t.status(act, person);
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (st != ON) {
            labels.add(st == SIGN_IN ? "Reconnect " + t.name : "Connect " + t.name);
            actions.add(() -> startDeviceAuth(act, t, onChanged));
        } else {
            labels.add("Sync now");
            actions.add(() -> syncNow(act, t, person, onChanged));
        }
        if (st != OFF) {
            labels.add("Disconnect");
            actions.add(() -> {
                t.forget(act, person);
                onChanged.run();
                Say.show(act, t.name + " disconnected", Toast.LENGTH_SHORT);
            });
        }
        glassMenu.show(t.name, labels.toArray(new String[0]), i -> actions.get(i).run());
    }

    private static void syncNow(final Activity act, final Tracker t, final String person, final Runnable onChanged) {
        U.IO.execute(() -> {
            try {
                t.fetch(act, person);
                final int count = t.cachedEntries(act, person).size();
                U.MAIN.post(() -> {
                    onChanged.run();
                    Say.show(act, t.name + ": " + count + " item(s) synced", Toast.LENGTH_SHORT);
                });
            } catch (NuvioAccount.SignedOut so) {
                U.MAIN.post(() -> {
                    onChanged.run();
                    Say.show(act, t.name + " session expired — sign in again", Toast.LENGTH_SHORT);
                });
            } catch (Exception e) {
                U.MAIN.post(() -> Say.show(act, t.name + " sync failed", Toast.LENGTH_SHORT));
            }
        });
    }

    static void startDeviceAuth(final Activity act, final Tracker t, final Runnable onChanged) {
        final Context app = act.getApplicationContext();
        final String person = Profiles.activeId(app);
        final int peopleRev = Profiles.revision(app);
        final int restoreGen = Backup.restoreGeneration();
        Say.show(act, "Requesting " + t.name + " code…", Toast.LENGTH_SHORT);
        U.IO.execute(() -> {
            try {
                final Code code = t.code(app);
                final Bitmap qr = QrCode.toBitmap(code.link, V.dp(220));
                U.MAIN.post(() -> showAuthDialog(act, app, t, code, qr, person, peopleRev, restoreGen, onChanged));
            } catch (Throwable err) {
                U.MAIN.post(() -> Say.show(act, "Could not reach " + t.name, Toast.LENGTH_SHORT));
            }
        });
    }

    private static void showAuthDialog(final Activity act, final Context app, final Tracker t,
                                       final Code code, final Bitmap qr, final String person,
                                       final int peopleRev, final int restoreGen, final Runnable onChanged) {
        if (act.isFinishing() || act.isDestroyed()) return;
        final Dialog dlg = new Dialog(act, android.R.style.Theme_Translucent_NoTitleBar);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(0));
            dlg.getWindow().setDimAmount(0.65f);
        }

        LinearLayout card = U.col(act);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(V.dp(26), V.dp(22), V.dp(26), V.dp(20));
        V.round(card, 22f);
        card.setBackground(Finish.panel(card, U.f(22f),
                new Glass.Panel(card, 22f, 0xE6101420, 240)));

        TextView ey = V.caps(act, t.name.toUpperCase(java.util.Locale.ROOT), 9.5f, V.accent());
        ey.setLetterSpacing(0.22f);
        card.addView(ey);

        TextView title = V.text(act, "Connect " + t.name, 18f, 800, V.TEXT);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        tp.topMargin = V.dp(4);
        card.addView(title, tp);

        TextView sub = V.text(act, "Scan with your phone or visit\n" + code.page, 10.5f, 400, U.alpha(V.TEXT, 0.72f));
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(V.dp(340), U.WRAP);
        sp.topMargin = V.dp(6);
        card.addView(sub, sp);

        if (qr != null) {
            ImageView iv = new ImageView(act);
            iv.setImageBitmap(qr);
            iv.setPadding(V.dp(8), V.dp(8), V.dp(8), V.dp(8));
            iv.setBackground(V.shape(0xFFFFFFFF, 14, 0));
            LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(V.dp(180), V.dp(180));
            qp.topMargin = V.dp(14);
            card.addView(iv, qp);
        }

        TextView pin = V.text(act, code.text, 18f, 800, V.TEXT);
        pin.setLetterSpacing(0.14f);
        pin.setPadding(V.dp(20), V.dp(8), V.dp(20), V.dp(8));
        pin.setBackground(V.shape(0x24FFFFFF, 12, 0));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        pp.topMargin = V.dp(12);
        card.addView(pin, pp);

        final TextView status = V.text(act, "Waiting for approval\u2026", 10f, 500, U.alpha(V.TEXT, 0.6f));
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        stp.topMargin = V.dp(8);
        card.addView(status, stp);

        TextView cancel = V.text(act, Tr.s(R.string.cancel), 11.5f, 700, V.TEXT);
        cancel.setGravity(Gravity.CENTER);
        cancel.setFocusable(true);
        cancel.setFocusableInTouchMode(true);
        V.round(cancel, 18f);
        cancel.setBackground(Finish.onPicture(cancel, V.dpf(18), true, V.cinemaSurface(true, 18)));
        cancel.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(V.dp(140), V.dp(36));
        cp.topMargin = V.dp(14);
        card.addView(cancel, cp);

        FrameLayout root = new FrameLayout(act);
        root.addView(card, new FrameLayout.LayoutParams(U.WRAP, U.WRAP, Gravity.CENTER));
        dlg.setContentView(root);
        final boolean[] alive = {true};
        dlg.setOnDismissListener(d -> alive[0] = false);
        dlg.show();
        cancel.post(cancel::requestFocus);

        Thread poll = new Thread(() -> {
            while (alive[0]) {
                try {
                    Thread.sleep(code.every);
                } catch (InterruptedException ignored) {
                    break;
                }
                if (!alive[0]) break;
                try {
                    NuvioAccount.Pass pass = t.yes(app, code);
                    if (pass != null) {
                        boolean ok = t.connect(app, person, pass, peopleRev, restoreGen);
                        U.MAIN.post(() -> {
                            alive[0] = false;
                            if (dlg.isShowing()) dlg.dismiss();
                            if (ok) {
                                onChanged.run();
                                Say.show(act, "Connected to " + t.name, Toast.LENGTH_SHORT);
                            } else {
                                Say.show(act, "Could not save " + t.name + " session", Toast.LENGTH_SHORT);
                            }
                        });
                        return;
                    }
                } catch (Over o) {
                    U.MAIN.post(() -> {
                        alive[0] = false;
                        if (dlg.isShowing()) dlg.dismiss();
                        Say.show(act, t.name + " code expired", Toast.LENGTH_SHORT);
                    });
                    return;
                }
            }
        }, "lumiere-tracker-auth");
        poll.setDaemon(true);
        poll.start();
    }
}
