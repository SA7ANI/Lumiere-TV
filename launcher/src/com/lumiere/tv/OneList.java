package com.lumiere.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Two-way Watchlist sync with a linked {@link NuvioAccount} profile.
 * Local saves stay in {@link Watchlist}; remote items and sync markers live per profile in {@link NuvioConnect#prefs}.
 */
final class OneList {
    static final String LIST = "list:";
    private static final int TRIES = 3;

    private static final class Turn {
        private static final long LONG = 15_000, SHORT = 5_000;
        private long since;
        boolean out, got;

        boolean over() { return over(LONG); }

        boolean over(long most) {
            if (since == 0) since = SystemClock.elapsedRealtime();
            out |= SystemClock.elapsedRealtime() - since > most;
            return out;
        }
    }

    private OneList() {}

    static final class State {
        final String start;
        long read = -1;
        List<NuvioAccount.Saved> there = new ArrayList<>();
        final Map<String, Boolean> went = new LinkedHashMap<>();

        State(String start) { this.start = start; }

        NuvioAccount.Saved find(Nuvio.Item it) {
            Set<String> mine = numbers(it);
            String kind = Watchlist.Ident.kindOf(it);
            NuvioAccount.Saved over = null;
            for (NuvioAccount.Saved t : there) {
                if (!t.type.equals(kind) || !shares(t, mine)) continue;
                if (!t.over) return t;
                over = t;
            }
            return over;
        }

        boolean has(Nuvio.Item it) {
            NuvioAccount.Saved t = find(it);
            return t != null && !t.over;
        }

        String went(Nuvio.Item it) {
            for (String n : numbers(it)) {
                String k = Watchlist.Ident.kindOf(it) + "|" + n;
                if (went.containsKey(k)) return k;
            }
            return null;
        }

        List<NuvioAccount.Saved> newest() {
            List<NuvioAccount.Saved> out = new ArrayList<>();
            for (NuvioAccount.Saved t : there) if (!t.over && out.size() < Watchlist.MAX) out.add(t);
            return out;
        }

        List<Nuvio.Item> with(List<Nuvio.Item> own) {
            List<Nuvio.Item> out = new ArrayList<>();
            List<NuvioAccount.Saved> top = newest();
            Set<NuvioAccount.Saved> shown = new HashSet<>(top);
            Map<String, Integer> at = new HashMap<>();
            for (int i = there.size() - 1; i >= 0; i--) {
                NuvioAccount.Saved t = there.get(i);
                if (t.over) continue;
                at.put(t.type + "|" + t.id, i);
                for (String n : numbers(t.item)) at.put(t.type + "|" + n, i);
            }
            Set<String> had = new HashSet<>();
            for (Nuvio.Item it : own) {
                int first = there.size();
                for (String n : numbers(it)) first = Math.min(first, at.getOrDefault(Watchlist.Ident.kindOf(it) + "|" + n, first));
                NuvioAccount.Saved t = first == there.size() ? null : there.get(first);
                if (t != null && (t.item != null || !shown.contains(t))) continue;
                out.add(it);
                for (String n : numbers(it)) had.add(Watchlist.Ident.kindOf(it) + n);
            }
            for (NuvioAccount.Saved t : top) {
                if (t.item == null) continue;
                boolean once = had.add(t.type + t.id);
                for (String n : numbers(t.item)) if (!n.equals(t.id)) once &= had.add(t.type + n);
                if (once) out.add(t.item);
            }
            return out;
        }

        void take(List<NuvioAccount.Saved> all, long number, List<Nuvio.Item> own) {
            Map<String, NuvioAccount.Saved> now = new HashMap<>();
            for (NuvioAccount.Saved t : all) now.put(t.key(), t);
            for (NuvioAccount.Saved old : there) if (now.get(old.key()) != null) now.get(old.key()).item = old.item;
            there = all;
            read = number;
            Set<String> still = new HashSet<>();
            for (Iterator<Nuvio.Item> i = own.iterator(); i.hasNext(); ) {
                Nuvio.Item it = i.next();
                String k = went(it);
                if (k == null) continue;
                NuvioAccount.Saved t = now.get(k);
                if (t == null ? Boolean.TRUE.equals(went.get(k)) : t.over) {
                    NuvioAccount.Saved twin = find(it);
                    if (twin == null || twin.over) i.remove();
                    continue;
                }
                still.add(k);
            }
            went.keySet().retainAll(still);
        }

        Map<String, Nuvio.Item> line(List<Nuvio.Item> own, Set<String> asked, Set<String> later) {
            Map<String, Nuvio.Item> out = new LinkedHashMap<>();
            for (Nuvio.Item it : own) {
                String k = went(it), kind = Watchlist.Ident.kindOf(it);
                NuvioAccount.Saved t = find(it);
                if (t != null) {
                    if (t.over) continue;
                    if (t.item == null) t.item = it;
                    if (k != null && Boolean.TRUE.equals(went.get(k))) continue;
                    if (t.id.startsWith("tt")) it.imdbId = t.id;
                    else if (t.id.startsWith("tmdb:")) {
                        try { it.tmdbId = Long.parseLong(t.id.substring(5)); } catch (NumberFormatException ignored) {}
                    }
                    went.remove(k);
                    went.put(t.key(), true);
                    continue;
                }
                String imdb = null, tmdb = null;
                for (String n : numbers(it)) if (n.startsWith("tt")) imdb = n; else tmdb = n;
                String id = imdb != null ? imdb : asked.contains(kind + "|" + tmdb) ? tmdb : null;
                if (id != null && Collections.disjoint(names(it), later)) out.put(kind + "|" + id, it);
            }
            return out;
        }

        Set<String> under(Nuvio.Item it, Set<String> known, List<Nuvio.Item> own) {
            Set<String> all = new HashSet<>(), out = new HashSet<>();
            for (String n : known) all.add(name(Watchlist.Ident.kindOf(it), n));
            boolean byNumber = false;
            for (NuvioAccount.Saved t : there) byNumber |= !t.over && !Collections.disjoint(names(t), all);
            for (Nuvio.Item x : own) byNumber |= !Collections.disjoint(names(x), all);
            Nuvio.Item named = null;
            if (!byNumber) for (Nuvio.Item x : own) {
                if (!Watchlist.Ident.of(it).same(Watchlist.Ident.of(x)) || another(known, numbers(x))) continue;
                if (named != null || !known.isEmpty() && !numbers(x).isEmpty()) return null;
                named = x;
            }
            all.addAll(names(named));
            for (int had = -1; had != all.size(); ) {
                had = all.size();
                for (Nuvio.Item x : own) if (!Collections.disjoint(names(x), all)) all.addAll(names(x));
                for (NuvioAccount.Saved t : there) {
                    if (t.over || Collections.disjoint(names(t), all)) continue;
                    out.add(t.key());
                    all.addAll(names(t));
                }
            }
            for (Iterator<Nuvio.Item> i = own.iterator(); i.hasNext(); ) {
                Nuvio.Item x = i.next();
                if (x != named && Collections.disjoint(names(x), all)) continue;
                if (went(x) != null) out.add(went(x));
                i.remove();
            }
            return out;
        }

        String text() {
            try {
                JSONArray list = new JSONArray(), sent = new JSONArray();
                for (NuvioAccount.Saved t : there) {
                    JSONObject o = new JSONObject().put("i", t.id).put("k", t.type).put("a", t.at).put("o", t.over ? 1 : 0);
                    if (t.item != null) o.put("w", Watchlist.json(t.item));
                    list.put(o);
                }
                for (Map.Entry<String, Boolean> e : went.entrySet()) sent.put((Boolean.TRUE.equals(e.getValue()) ? "+" : "-") + e.getKey());
                return new JSONObject().put("s", start).put("r", read).put("t", list).put("w", sent).toString();
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        }

        private static volatile Object[] lastRead;

        private static JSONObject parsed(String s) throws JSONException {
            Object[] was = lastRead;
            if (was != null && s.equals(was[0])) return (JSONObject) was[1];
            JSONObject o = new JSONObject(s);
            lastRead = new Object[] {s, o};
            return o;
        }

        static State of(String s) {
            if (s == null) return null;
            try {
                JSONObject o = parsed(s);
                State out = new State(o.optString("s"));
                out.read = o.optLong("r");
                JSONArray list = o.optJSONArray("t"), sent = o.optJSONArray("w");
                if (list != null) for (int i = 0; i < list.length(); i++) {
                    JSONObject t = list.optJSONObject(i);
                    if (t == null) continue;
                    NuvioAccount.Saved one = new NuvioAccount.Saved(t.optString("i"), t.optString("k"), t.optLong("a"), t.optInt("o") == 1);
                    if (t.optJSONObject("w") != null) one.item = Watchlist.item(t.optJSONObject("w"));
                    out.there.add(one);
                }
                if (sent != null) for (int i = 0; i < sent.length(); i++) {
                    String sv = sent.optString(i);
                    if (sv.length() > 1) out.went.put(sv.substring(1), sv.startsWith("+"));
                }
                return out;
            } catch (JSONException | RuntimeException e) {
                return null;
            }
        }
    }

    private static final Pattern IMDB = Pattern.compile("tt\\d+");

    static Set<String> numbers(Nuvio.Item it) {
        Set<String> out = new HashSet<>();
        if (it == null || it.guess()) return out;
        if (it.imdbId != null && IMDB.matcher(it.imdbId).matches()) out.add(it.imdbId);
        long n = it.tmdbId > 0 ? it.tmdbId : it.matchId;
        if (n > 0) out.add("tmdb:" + n);
        return out;
    }

    private static String name(String kind, String number) { return number.startsWith("tt") ? number : kind + "|" + number; }

    private static Set<String> names(Nuvio.Item it) {
        Set<String> out = new HashSet<>();
        for (String n : numbers(it)) out.add(name(Watchlist.Ident.kindOf(it), n));
        return out;
    }

    private static Set<String> names(NuvioAccount.Saved t) {
        Set<String> out = names(t.item);
        out.add(name(t.type, t.id));
        return out;
    }

    private static boolean another(Set<String> a, Set<String> b) {
        for (String x : a) for (String y : b) if (x.startsWith("tt") == y.startsWith("tt")) return true;
        return false;
    }

    private static boolean shares(NuvioAccount.Saved t, Set<String> numbers) {
        return numbers.contains(t.id) || !Collections.disjoint(numbers(t.item), numbers);
    }

    static boolean on(Context c, String person) { return NuvioConnect.prefs(c).contains(LIST + person); }

    private static State state(Context c, String person) { return State.of(NuvioConnect.prefs(c).getString(LIST + person, null)); }

    private static State state(Context c, String person, String start) {
        State s = state(c, person);
        return s != null && s.start.equals(start) ? s : null;
    }

    static void start(Context c, String person) {
        synchronized (Profiles.class) {
            if (NuvioConnect.linkedPlace(c, person) <= 0 || on(c, person)) return;
            ASKED.remove(person);
            NuvioConnect.prefs(c).edit().putString(LIST + person, new State(UUID.randomUUID().toString()).text()).commit();
        }
    }

    static void stop(Context c, String person) {
        synchronized (Profiles.class) {
            SharedPreferences all = NuvioConnect.prefs(c);
            String was = all.getString(LIST + person, null);
            if (was == null) return;
            if (!all.edit().remove(LIST + person).commit()) all.edit().putString(LIST + person, was).apply();
        }
    }

    static List<Nuvio.Item> with(Context c, List<Nuvio.Item> own) {
        State s = state(c, Profiles.activeId(c));
        return s == null ? own : s.with(own);
    }

    private static SharedPreferences prefs(Context c, String person) {
        return person.equals(Profiles.activeId(c)) ? U.prefs(c) : Profiles.profilePrefs(c, person);
    }

    private static List<Nuvio.Item> own(Context c, String person) {
        return Watchlist.read(prefs(c, person).getString(Watchlist.PREF_KEY, ""));
    }

    private static boolean keep(Context c, String person, State s, List<Nuvio.Item> own) {
        List<Nuvio.Item> had = own(c, person);
        State cur = state(c, person);
        String saw = Watchlist.write(cur == null ? had : cur.with(had)), mine = Watchlist.write(own);
        if (mine == null) return false;
        if (!mine.equals(Watchlist.write(had)) && !prefs(c, person).edit().putString(Watchlist.PREF_KEY, mine).commit()) return false;
        if (!NuvioConnect.prefs(c).edit().putString(LIST + person, s.text()).commit()) return false;
        if (person.equals(Profiles.activeId(c)) && !Watchlist.write(s.with(own)).equals(saw)) {
            U.MAIN.removeCallbacks(HOME);
            U.MAIN.post(HOME);
        }
        return true;
    }

    private static final Runnable HOME = HomeActivity::savedChanged;

    private static final Map<String, Long> ASKED = Collections.synchronizedMap(new HashMap<String, Long>());

    static void look(Context c, boolean now) {
        final String me = Profiles.activeId(c);
        Long last = ASKED.get(me);
        if (!on(c, me) || !now && last != null && SystemClock.elapsedRealtime() - last < NuvioConnect.REST) return;
        ASKED.put(me, SystemClock.elapsedRealtime());
        NuvioConnect.ONE.execute(() -> sync(c.getApplicationContext(), me));
    }

    static void sync(Context c, String person) {
        try {
            State s = state(c, person);
            int place = NuvioConnect.linkedPlace(c, person);
            if (s == null || place <= 0 || asItIs(c, person, place, s.start) == null) return;
            final Turn turn = new Turn();
            if (send(c, person, place, s.start, turn)) asItIs(c, person, place, s.start);
            if (person.equals(Profiles.activeId(c))) pictures(c, person, s.start, turn);
            if (turn.out && turn.got) NuvioConnect.ONE.execute(() -> sync(c, person));
        } catch (Exception ignored) {
        }
    }

    private static State asItIs(Context c, String person, int place, String start) throws Exception {
        State s = state(c, person, start);
        if (s != null && NuvioAccount.cursor(c, "library", place) != s.read) fetch(c, person, place, start);
        return seen(c, person, start);
    }

    private static State seen(Context c, String person, String start) throws IOException {
        synchronized (Profiles.class) {
            State s = state(c, person, start);
            if (s == null) return null;
            List<Nuvio.Item> own = own(c, person);
            String was = s.text() + Watchlist.write(own);
            s.line(own, Collections.<String>emptySet(), Collections.<String>emptySet());
            if (!was.equals(s.text() + Watchlist.write(own)) && !keep(c, person, s, own)) throw new IOException();
            return s;
        }
    }

    private static final int LOT = 10;

    private static void fetch(Context c, String person, int place, String start) throws Exception {
        State s = state(c, person, start);
        if (s == null) return;
        final Set<String> had = keys(s.there);
        List<NuvioAccount.Saved> all = null;
        Set<String> less = null;
        long number = -1, at = -1;
        for (int i = 0; i < TRIES && all == null; i++) {
            number = NuvioAccount.cursor(c, "library", place);
            List<NuvioAccount.Saved> got = NuvioAccount.library(c, place);
            if (NuvioAccount.cursor(c, "library", place) != number) continue;
            if (keys(got).containsAll(had) || number == at && keys(got).equals(less)) all = got;
            less = keys(got);
            at = number;
        }
        if (all == null) throw new IOException();
        if (all.isEmpty() && s.went.size() >= LOT) return;
        if (NuvioConnect.linkedPlace(c, person) != place) return;
        synchronized (Profiles.class) {
            State now = state(c, person, start);
            if (now == null) return;
            List<Nuvio.Item> own = own(c, person);
            now.take(all, number, own);
            if (!keep(c, person, now, own)) throw new IOException();
        }
    }

    private static Set<String> keys(List<NuvioAccount.Saved> all) {
        Set<String> out = new HashSet<>();
        for (NuvioAccount.Saved t : all) out.add(t.key());
        return out;
    }

    private static boolean send(Context c, String person, int place, String start, Turn turn) throws Exception {
        final String user = NuvioAccount.user(c);
        if (user == null || user.isEmpty()) return false;
        final Map<String, Nuvio.Item> tmdb = new HashMap<>();
        final Set<String> asked = new HashSet<>();
        State s = state(c, person, start);
        if (s == null) return false;
        final Set<String> later = new HashSet<>();
        for (Nuvio.Item it : own(c, person)) {
            NuvioAccount.Saved t = s.find(it);
            Set<String> n = numbers(it);
            if (t != null || n.isEmpty() || n.size() == 2 && poster(it) != null) continue;
            if (turn.over()) {
                later.addAll(names(it));
                continue;
            }
            String one = n.iterator().next(), kind = Watchlist.Ident.kindOf(it);
            Nuvio.Item resolved = resolveTitle(c, one, "series".equals(kind));
            if (resolved == null) continue;
            if (s.went(it) == null) turn.got = true;
            tmdb.put(kind + "|" + one, resolved);
            asked.add(kind + "|" + "tmdb:" + resolved.tmdbId);
        }
        if (s.line(own(c, person), asked, later).isEmpty()) return false;
        if (NuvioConnect.linkedPlace(c, person) != place || asItIs(c, person, place, start) == null) return false;
        final List<JSONObject> out = new ArrayList<>();
        synchronized (Profiles.class) {
            s = state(c, person, start);
            if (s == null) return false;
            List<Nuvio.Item> own = own(c, person);
            for (Nuvio.Item it : own) for (String n : numbers(it)) {
                Nuvio.Item a = tmdb.get(Watchlist.Ident.kindOf(it) + "|" + n);
                if (a == null) continue;
                if (it.tmdbId <= 0) it.tmdbId = a.tmdbId;
                if (numbers(a).size() == 2) it.imdbId = a.imdbId;
                if (poster(it) == null && a.posterTall != null) it.posterTall = a.posterTall;
            }
            Map<String, Nuvio.Item> line = s.line(own, asked, later);
            final long at = System.currentTimeMillis();
            for (Map.Entry<String, Nuvio.Item> e : line.entrySet()) {
                Nuvio.Item it = e.getValue();
                s.went.remove(s.went(it));
                s.went.put(e.getKey(), false);
                String type = e.getKey().substring(0, e.getKey().indexOf('|')), id = e.getKey().substring(type.length() + 1);
                out.add(new JSONObject().put("content_id", id).put("content_type", type).put("name", it.title).put("poster", poster(it))
                        .put("release_info", Watchlist.Ident.yearOf(it.year)).put("added_at", at - out.size() * 1000L));
            }
            if (!keep(c, person, s, own)) throw new IOException();
        }
        if (out.isEmpty()) return false;
        NuvioAccount.save(c, user, place, out, start);
        return true;
    }

    private static String poster(Nuvio.Item it) {
        String p = it.posterTall;
        return p != null && p.startsWith("https://image.tmdb.org/") ? p.replace("/w342/", "/w500/") : null;
    }

    static final int FEW = 8;

    private static void pictures(Context c, String person, String start, Turn turn) throws IOException {
        State s = state(c, person, start);
        if (s == null) return;
        Map<String, Nuvio.Item> got = new HashMap<>();
        int nr = 0;
        boolean first = true;
        for (NuvioAccount.Saved t : s.newest()) first &= t.item == null;
        for (NuvioAccount.Saved t : s.newest()) {
            boolean home = nr++ < Watchlist.ON_HOME;
            if (t.item != null) continue;
            if (turn.over(home ? Turn.LONG : Turn.SHORT)) break;
            Nuvio.Item a = resolveTitle(c, t.id, "series".equals(t.type));
            if (a != null) got.put(t.key(), a);
            if (first && got.size() == FEW) turn.out = true;
        }
        if (got.isEmpty()) return;
        turn.got = true;
        synchronized (Profiles.class) {
            s = state(c, person, start);
            if (s == null) return;
            for (NuvioAccount.Saved t : s.there) if (t.item == null) t.item = got.get(t.key());
            Set<NuvioAccount.Saved> shown = new HashSet<>(s.newest());
            for (NuvioAccount.Saved t : s.there) if (!shown.contains(t)) t.item = null;
            if (!keep(c, person, s, own(c, person))) throw new IOException();
        }
    }

    private static Nuvio.Item resolveTitle(Context c, String id, boolean series) {
        NuvioAccount.Entry e = new NuvioAccount.Entry();
        e.id = id;
        e.type = series ? "series" : "movie";
        return Tracker.toItem(c, e);
    }

    static boolean remove(Context c, Nuvio.Item it, java.util.function.Consumer<Watchlist.Result> end) {
        final String me = Profiles.activeId(c);
        final State s = state(c, me);
        if (s == null) return false;
        List<Nuvio.Item> own = own(c, me);
        int had = own.size();
        Set<String> out = s.under(it, numbers(it), own);
        if (out == null || !out.isEmpty()) NuvioConnect.ONE.execute(() -> end.accept(remove(c, me, s.start, it)));
        else end.accept(own.size() == had ? Watchlist.Result.NOT_SAVED : keep(c, me, s, own) ? Watchlist.Result.REMOVED : Watchlist.Result.FAILED);
        return true;
    }

    private static Watchlist.Result remove(Context c, String person, String start, Nuvio.Item it) {
        try {
            final String user = NuvioAccount.user(c);
            Set<String> known = numbers(it);
            if (known.size() == 1) {
                Nuvio.Item resolved = resolveTitle(c, known.iterator().next(), "series".equals(Watchlist.Ident.kindOf(it)));
                if (resolved != null) known.addAll(numbers(resolved));
            }
            int place = NuvioConnect.linkedPlace(c, person);
            State s = place <= 0 ? null : asItIs(c, person, place, start);
            if (s == null) return Watchlist.Result.PROFILE_CHANGED;
            Set<String> out = s.under(it, known, own(c, person));
            if (out == null) return Watchlist.Result.FAILED;
            if (!out.isEmpty() && user != null && !user.isEmpty()) NuvioAccount.remove(c, user, place, out, start);
            synchronized (Profiles.class) {
                s = state(c, person, start);
                if (s == null) return Watchlist.Result.PROFILE_CHANGED;
                List<Nuvio.Item> own = own(c, person);
                int had = own.size();
                s.under(it, known, own);
                for (Iterator<Nuvio.Item> i = own.iterator(); i.hasNext(); ) if (out.contains(s.went(i.next()))) i.remove();
                for (Iterator<NuvioAccount.Saved> i = s.there.iterator(); i.hasNext(); ) if (out.contains(i.next().key())) i.remove();
                s.went.keySet().removeAll(out);
                if (out.isEmpty() && own.size() == had) return Watchlist.Result.NOT_SAVED;
                return keep(c, person, s, own) ? Watchlist.Result.REMOVED : Watchlist.Result.FAILED;
            }
        } catch (Exception e) {
            return Watchlist.Result.NO_ANSWER;
        }
    }
}
