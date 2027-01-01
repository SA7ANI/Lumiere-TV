package com.lumiere.tv;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads Stremio's TV home-screen row ({@link #ROW}) into Continue Watching items, tracking
 * change timestamps locally because Stremio's channel does not report watch timestamps.
 */
final class StremioRow {
    private static final String TAG = "LumiereStremio";
    private static final String FILE = "stremio_row", NOTES = "notes";
    static final String ROW = "continue_watching_channel";
    static final long WAIT = 4000;
    static final int FEW = 3;
    static final int GONE = 100;
    static final long STARTED_MS = 1000;

    private static final Pattern LINK = Pattern.compile("stremio:/{2,3}detail/([^/?#]+)/([^/?#]+)(?:/([^?#]*))?(?:[?#].*)?");
    private static final Pattern EPISODE = Pattern.compile(".*:(\\d{1,5}):(\\d{1,5})");

    static volatile long homeSince;

    private StremioRow() {}

    static final class Card {
        final Nuvio.Item it;
        final String id, place;
        final boolean open;

        Card(Nuvio.Item it, String id, String place, boolean open) {
            this.it = it;
            this.id = id;
            this.place = place;
            this.open = open;
        }
    }

    static final class Note {
        long at;
        String place;
        boolean in;
        String by;

        Note(long at, String place, boolean in) {
            this.at = at;
            this.place = place;
            this.in = in;
        }
    }

    static final class Change {
        final String place;
        final long at;
        String by;

        Change(String place, long at, String by) {
            this.place = place;
            this.at = at;
            this.by = by;
        }
    }

    static final class State {
        final Map<String, Note> notes = new LinkedHashMap<>();
        final Map<String, Change> changes = new HashMap<>();
        int people = StremioRow.people;
        String waiting;
        long since;
        List<Nuvio.Item> shown;
        boolean again;
    }

    static Card card(Nuvio.Item it, String link, String own, boolean live, int programType) {
        Matcher m = link == null ? null : LINK.matcher(link);
        final boolean read = m != null && m.matches();
        String kind = read ? m.group(1) : programType == Nuvio.Resume.PROGRAM_MOVIE ? "movie" : Nuvio.Resume.kindOf(programType);
        final boolean series = "series".equals(kind);
        if (live || !series && !"movie".equals(kind)) return null;
        String id = read ? decoded(m.group(2)) : own, video = read ? decoded(m.group(3)) : null;
        Nuvio.Resume.exactIds(it, Addons.imdbOf(video) != null ? video : id, kind, programType);
        String place = (video == null ? "" : video) + "@" + it.positionMs;
        boolean next = series && it.positionMs > 0 && it.positionMs < STARTED_MS;
        boolean started = it.positionMs >= STARTED_MS && (it.durationMs <= 0 || it.positionMs * 100 < it.durationMs * 95);
        it.watchNextType = next ? Nuvio.Resume.NEXT : Nuvio.Resume.CONTINUE;
        if (next) it.positionMs = it.durationMs = 0;
        Matcher e = video == null ? null : EPISODE.matcher(video);
        if (series && !it.numbered && e != null && e.matches()) {
            it.episode = Tr.s(R.string.episode_code, e.group(1), e.group(2)) + (it.episode == null || it.episode.isEmpty() ? "" : "  " + it.episode);
            it.numbered = true;
        }
        it.posterTall = it.poster;
        if (it.thumb != null && !it.thumb.isEmpty()) it.poster = it.thumb;
        return new Card(it, kind + " " + (id == null || id.isEmpty() ? it.title : id), place, next || started);
    }

    private static String decoded(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            return java.net.URLDecoder.decode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    static List<Nuvio.Item> look(State s, List<Card> row, long up, long now, String who) {
        s.again = false;
        Set<String> here = new HashSet<>();
        StringBuilder b = new StringBuilder();
        int fresh = 0;
        for (Card x : row) {
            b.append(x.id).append('@').append(x.place).append('\n');
            if (!here.add(x.id)) continue;
            Note n = s.notes.get(x.id);
            if (n == null) fresh++;
            else if (x.place.equals(n.place)) {
                s.changes.remove(x.id);
                continue;
            }
            Change was = s.changes.get(x.id);
            if (was == null || !was.place.equals(x.place)) s.changes.put(x.id, new Change(x.place, now - here.size() + 1, who));
        }
        boolean gone = !here.containsAll(s.changes.keySet());
        for (Map.Entry<String, Note> e : s.notes.entrySet()) if (e.getValue().in && !here.contains(e.getKey())) gone = true;
        if (gone || fresh > 0) {
            String is = b.toString();
            if (!is.equals(s.waiting)) {
                s.waiting = is;
                s.since = up;
            }
            if (up - s.since < WAIT) {
                s.again = true;
                return s.shown != null ? s.shown : titles(row, s.notes);
            }
        }
        s.waiting = null;
        final boolean whole = fresh > FEW || s.notes.isEmpty();
        for (Map.Entry<String, Note> e : s.notes.entrySet()) e.getValue().in = here.contains(e.getKey());
        for (Card x : row) {
            Change e = s.changes.remove(x.id);
            if (e == null) continue;
            Note n = s.notes.get(x.id);
            if (n == null) s.notes.put(x.id, n = new Note(whole ? 0 : noticed(s, e), e.place, true));
            else {
                n.at = e.at;
                n.place = e.place;
            }
            n.by = e.by;
        }
        s.changes.clear();
        int left = 0;
        for (Note n : s.notes.values()) if (!n.in) left++;
        for (Iterator<Note> it = s.notes.values().iterator(); left > GONE && it.hasNext();) if (!it.next().in) { it.remove(); left--; }
        return s.shown = titles(row, s.notes);
    }

    private static long noticed(State s, Change e) {
        if (!e.place.startsWith("@")) for (Note n : s.notes.values()) if (e.place.equals(n.place)) return n.at;
        return e.at;
    }

    static List<Nuvio.Item> titles(List<Card> row, Map<String, Note> notes) {
        List<Card> known = new ArrayList<>();
        for (Card x : row) {
            Note n = notes.get(x.id);
            if (n == null) continue;
            x.it.engaged = n.at;
            x.it.arrived = n.at == 0;
            x.it.by = n.by;
            known.add(x);
        }
        Collections.sort(known, (p, q) -> Long.compare(q.it.engaged, p.it.engaged));
        Map<String, Long> last = new HashMap<>();
        for (Map.Entry<String, Note> e : notes.entrySet()) {
            String number = number(e.getKey(), e.getValue().place);
            Long at = last.get(number);
            if (number != null && (at == null || at < e.getValue().at)) last.put(number, e.getValue().at);
        }
        List<Nuvio.Item> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Card x : known) {
            String number = x.it.imdbId != null ? x.it.type + " " + x.it.imdbId : x.id;
            Long at = last.get(number);
            if (seen.add(number) && x.open && (at == null || at <= x.it.engaged)) out.add(x.it);
        }
        return out;
    }

    private static String number(String id, String place) {
        int kind = id.indexOf(' '), at = place.lastIndexOf('@');
        String imdb = kind < 0 || at < 0 ? null : Addons.imdbOf(place.substring(0, at));
        return imdb == null ? null : id.substring(0, kind) + " " + imdb;
    }

    static final class Row {
        List<Nuvio.Item> titles = new ArrayList<>();
        boolean shares, again;
    }

    private static volatile State state;

    static boolean on() { return state != null; }

    static synchronized Row load(Context c, boolean wanted) {
        Row r = new Row();
        if (!wanted || !U.isInstalled(c.getPackageManager(), U.STREMIO)) {
            state = null;
            if (prefs(c).contains(NOTES)) prefs(c).edit().clear().apply();
            return r;
        }
        if (!Opened.allowed(c)) return r;
        if (state == null) state = parse(prefs(c).getString(NOTES, ""));
        final int as = people;
        if (state.people != as) {
            for (Note n : state.notes.values()) n.by = null;
            for (Change e : state.changes.values()) e.by = null;
            if (state.shown != null) for (Nuvio.Item it : state.shown) it.by = null;
            state.people = as;
        }
        List<Card> row = cards(c);
        if (row == null) {
            if (state.shown != null) r.titles = new ArrayList<>(state.shown);
            r.again = state.again;
            r.shares = !r.titles.isEmpty();
            return r;
        }
        long now = System.currentTimeMillis(), home = homeSince;
        r.titles = new ArrayList<>(look(state, row, SystemClock.elapsedRealtime(), home > 0 ? Math.min(now, home) : now, Profiles.activeId(c)));
        r.shares = !row.isEmpty();
        r.again = state.again;
        String text = format(state);
        if (!text.equals(prefs(c).getString(NOTES, ""))) prefs(c).edit().putString(NOTES, text).apply();
        return r;
    }

    private static volatile int people;

    static void forgetWho() { people++; }

    static List<Nuvio.Item> now(Context c) {
        List<Card> row = U.isInstalled(c.getPackageManager(), U.STREMIO) && Opened.allowed(c) ? cards(c) : null;
        if (row == null) return new ArrayList<>();
        Map<String, Note> all = new LinkedHashMap<>();
        for (Card x : row) all.put(x.id, new Note(0, x.place, true));
        return titles(row, all);
    }

    private static List<Card> cards(Context c) {
        List<Card> out = new ArrayList<>();
        Cursor cur = null;
        try {
            long row = -1;
            cur = c.getContentResolver().query(TvContract.Channels.CONTENT_URI, new String[] {TvContract.Channels._ID,
                    TvContract.Channels.COLUMN_PACKAGE_NAME, TvContract.Channels.COLUMN_INTERNAL_PROVIDER_ID}, null, null, null);
            if (cur == null) return null;
            while (row < 0 && cur.moveToNext()) if (U.STREMIO.equals(cur.getString(1)) && ROW.equals(cur.getString(2))) row = cur.getLong(0);
            if (row < 0) return out;
            cur.close();
            cur = c.getContentResolver().query(TvContract.buildPreviewProgramsUriForChannel(row), null, null, null, null);
            if (cur == null) return null;
            while (cur.moveToNext()) {
                Nuvio.Item it = Nuvio.read(cur, true);
                if (it == null || !U.STREMIO.equals(it.pkg)) continue;
                Card x = card(it, link(it.intentUri), Nuvio.get(cur, "internal_provider_id"), "1".equals(Nuvio.get(cur, "live")), Nuvio.getInt(cur, "type", -1));
                if (x != null) out.add(x);
            }
            return out;
        } catch (Throwable t) {
            Log.w(TAG, "row", t);
            return null;
        } finally {
            if (cur != null) cur.close();
        }
    }

    private static String link(String uri) {
        if (uri == null || !uri.startsWith("intent:")) return uri;
        try {
            return Intent.parseUri(uri, Intent.URI_INTENT_SCHEME).getDataString();
        } catch (Throwable t) {
            return null;
        }
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    static String format(State s) {
        StringBuilder b = new StringBuilder("1");
        for (Map.Entry<String, Note> e : s.notes.entrySet()) {
            Note n = e.getValue();
            b.append('\n').append(Profiles.Model.esc(e.getKey())).append('|').append(n.at).append('|').append(n.in ? 1 : 0).append('|').append(Profiles.Model.esc(n.place));
        }
        return b.toString();
    }

    static State parse(String raw) {
        State s = new State();
        if (raw == null || !raw.startsWith("1\n")) return s;
        try {
            String[] lines = raw.split("\n");
            for (int i = 1; i < lines.length; i++) {
                List<String> f = Profiles.Model.splitEscaped(lines[i], '|');
                s.notes.put(f.get(0), new Note(Long.parseLong(f.get(1)), f.get(3), "1".equals(f.get(2))));
            }
        } catch (RuntimeException e) {
            return new State();
        }
        return s;
    }
}
