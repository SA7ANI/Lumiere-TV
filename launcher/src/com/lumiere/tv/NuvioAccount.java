package com.lumiere.tv;

import android.content.Context;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Nuvio account this TV is signed in to (1.10, Nuvio Connect): signing in, staying signed in, and asking Nuvio, only
 * for what's on its page for other apps (nuvio.tv/docs/server-api). It reads, and writes only in someone's library there, for
 * a {@link OneList}. What Lumiere does with the answers is in {@link NuvioConnect}.
 *
 * The sign-in is kept as {@link SignIn} does. The password is sent to Nuvio once and kept nowhere.
 */
final class NuvioAccount {
    static final String HOST = "https://api.nuvio.tv";
    /** Nuvio's public key for other apps, from that page: it says which service this is for, and opens nothing by itself. */
    private static final String APP_KEY = "sb_publishable_1Clq8rlTVACkdcZuqr6_AD__xUUC_EN";
    private static final String FILE = "nuvio_account";
    /** How many places and how much history are asked for: see {@link #progress} and {@link #history}. */
    static final int PLACES = 1000, PAGE = 500, PAGES = 4;

    private NuvioAccount() {}

    /** Email or password not right. */
    static final class Refused extends Exception {}

    /** Nobody is signed in any more: Nuvio ended it, or Lumiere did. */
    static final class SignedOut extends Exception {}

    /** What signing in gives. Without passes ({@link #works}): Nuvio ended it, and only whose account it was is left. */
    static final class Pass {
        final String access, refresh, user, email;
        /** When the first pass ends, as this TV's clock has it. */
        final long until;

        Pass(String access, String refresh, long until, String user, String email) {
            this.access = access;
            this.refresh = refresh;
            this.until = until;
            this.user = user;
            this.email = email;
        }

        boolean works() { return !access.isEmpty(); }

        Pass ended() { return new Pass("", "", 0, user, email); }
    }

    /** A profile in Nuvio. Its lists are asked by {@link #place}, and a place can go to someone else: {@link #id} is who it is. */
    static final class Person {
        final String id, name;
        final int place, color;
        final boolean pin;

        Person(String id, int place, String name, int color, boolean pin) {
            this.id = id;
            this.place = place;
            this.name = name;
            this.color = color;
            this.pin = pin;
        }
    }

    /**
     * One line of what was watched: how far someone is in a film or an episode, or that it's finished ({@link #done}). Without
     * a place, and not finished: this one is next (a {@link Tracker} says so itself).
     */
    static final class Entry {
        String id, type, video;
        int season, episode;
        /** An episode without its season (0), as Simkl has an anime: how many episodes there are where it's counted. */
        int of;
        long at, position, duration;
        boolean done;
    }

    /** A film or series in someone's library in Nuvio. */
    static final class Saved {
        final String id, type;
        final long at;
        /** Finished, or stopped halfway: Nuvio keeps those in there too, but they're not to watch any more. */
        final boolean over;
        /** How Lumiere shows it, from TMDB; null: not asked yet, not known there, or too far back to be shown. */
        Nuvio.Item item;

        Saved(String id, String type, long at, boolean over) {
            this.id = id;
            this.type = type;
            this.at = at;
            this.over = over;
        }

        String key() { return type + "|" + id; }
    }

    // ---------------------------------------------------------------- signing in

    /** Signs in. Nothing is kept yet: that's {@link #keep}, once it's clear who is who. */
    static Pass signIn(String email, String password) throws Exception {
        SignIn.Answer a = send("/auth/v1/token?grant_type=password", new JSONObject().put("email", email).put("password", password), null);
        if (a.code == 400 || a.code == 422) throw new Refused();
        if (a.code == 200) quiet = 0;
        return pass(a, "", email);
    }

    private static Pass pass(SignIn.Answer a, String user, String email) throws IOException {
        if (a.code != 200) throw a.bad();
        try {
            JSONObject o = new JSONObject(a.body), who = o.optJSONObject("user");
            String access = o.optString("access_token"), refresh = o.optString("refresh_token");
            if (who != null && !who.optString("id").isEmpty()) user = who.optString("id");
            if (access.isEmpty() || refresh.isEmpty() || user.isEmpty()) throw new IOException();
            return new Pass(access, refresh, System.currentTimeMillis() + Math.max(0, o.optLong("expires_in", 3600)) * 1000L, user, email);
        } catch (JSONException e) {
            throw new IOException();
        }
    }

    /** What Nuvio says when the sign-in itself is gone. Anything else (no internet, too busy, a fault there) never ends it. */
    private static final Set<String> GONE = new HashSet<>(Arrays.asList("invalid_grant", "refresh_token_not_found", "refresh_token_already_used",
            "session_not_found", "session_expired", "user_not_found", "user_banned"));

    static boolean gone(int code, String body) {
        if (code < 400 || code >= 500 || code == 429) return false;
        try {
            JSONObject o = new JSONObject(body);
            for (String k : new String[] {"error_code", "code", "error"}) if (GONE.contains(o.optString(k))) return true;
        } catch (JSONException ignored) {
            // no reason given: not that one
        }
        return false;
    }

    /** A new pass in place of {@code old}, which renews once: only from {@link NuvioAccount}, so never twice at a time. */
    private static Pass renewed(Context c, Pass old) throws Exception {
        SignIn.Answer a = send("/auth/v1/token?grant_type=refresh_token", new JSONObject().put("refresh_token", old.refresh), null);
        boolean over = gone(a.code, a.body);
        Pass next = over ? old.ended() : pass(a, old.user, old.email);
        synchronized (NuvioAccount.class) {
            if (pass(c) != old) throw new SignedOut(); // disconnected, or signed in again, while Nuvio answered
            keep(c, next); // on the TV before it's used: the one before is worth nothing now. A TV that's full: see ask
        }
        if (over) throw new SignedOut();
        return next;
    }

    // ---------------------------------------------------------------- asking

    /** The profiles of someone who just signed in and isn't kept yet. */
    static List<Person> people(Pass p) throws Exception { return people(ask(p, "sync_pull_profiles", new JSONObject())); }

    /** Who's where now. Never empty: an account without profiles, or half an answer, is no answer. */
    static List<Person> people(Context c) throws Exception {
        List<Person> all = people(ask(c, "sync_pull_profiles", new JSONObject()));
        if (all.isEmpty()) throw new IOException();
        return all;
    }

    private static List<Person> people(SignIn.Answer a) throws Exception {
        List<Person> out = new ArrayList<>();
        JSONArray l = a.list();
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            if (o == null || text(o, "id").isEmpty() || o.optInt("profile_index") < 1) continue;
            out.add(new Person(text(o, "id"), o.optInt("profile_index"), Profiles.Model.sanitizeName(text(o, "name")), color(text(o, "avatar_color_hex")), o.optBoolean("pin_enabled")));
        }
        return out;
    }

    /** "#1E88E5"; 0 for anything else. */
    static int color(String hex) { return hex.matches("#[0-9a-fA-F]{6}") ? 0xFF000000 | Integer.parseInt(hex.substring(1), 16) : 0; }

    /** The number that changes when something in {@code what} ("watch_progress", "watched_items", "library") does. 0 on a new profile. */
    static long cursor(Context c, String what, int place) throws Exception {
        SignIn.Answer a = ask(c, "sync_get_" + what + "_delta_cursor", of(place));
        try {
            return "null".equals(a.body.trim()) ? 0 : Long.parseLong(a.body.trim());
        } catch (NumberFormatException e) {
            throw new IOException();
        }
    }

    /** How far someone is, since then. Newest first, so with more than {@link #PLACES} only the oldest are missing. */
    static List<Entry> progress(Context c, int place, long since) throws Exception {
        List<Entry> out = new ArrayList<>();
        JSONArray l = ask(c, "sync_pull_watch_progress", of(place).put("p_since_last_watched", since).put("p_limit", PLACES)).list();
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            Entry e = o == null ? null : entry(o, o.optLong("last_watched"));
            if (e == null || o.optLong("position") <= 0 || o.optLong("duration") <= 0) continue; // no place, or in nothing: not a place
            e.video = text(o, "video_id");
            e.position = o.optLong("position");
            e.duration = o.optLong("duration");
            e.done = e.position / (double) e.duration >= 0.9; // as Nuvio does
            out.add(e);
        }
        return out;
    }

    /** What's finished since then, also what was only marked as watched. Newest first, {@link #PAGES} pages at most. */
    static List<Entry> history(Context c, int place, long since) throws Exception {
        List<Entry> out = new ArrayList<>();
        for (int page = 1; page <= PAGES; page++) {
            JSONArray l = ask(c, "sync_pull_watched_items", of(place).put("p_page", page).put("p_page_size", PAGE)).list();
            boolean older = false;
            for (int i = 0; i < l.length(); i++) {
                JSONObject o = l.optJSONObject(i);
                if (o == null) continue;
                older = o.optLong("watched_at") < since;
                Entry e = older ? null : entry(o, o.optLong("watched_at"));
                if (e == null) continue;
                e.done = true;
                out.add(e);
            }
            if (older || l.length() < PAGE) break;
        }
        return out;
    }

    /** Which film or episode; null for what doesn't count: another kind, a special, or an episode without its numbers. */
    private static Entry entry(JSONObject o, long at) {
        Entry e = new Entry();
        e.id = text(o, "content_id");
        e.type = text(o, "content_type");
        e.video = "";
        e.at = at;
        boolean series = "series".equals(e.type);
        if (series) {
            e.season = o.optInt("season");
            e.episode = o.optInt("episode");
        }
        return e.id.isEmpty() || !series && !"movie".equals(e.type) || series && (e.season < 1 || e.episode < 1) ? null : e;
    }

    /**
     * The films and series someone saved, newest first; other kinds and numbers stay out. All of it: until a page is empty, since
     * one that isn't full could also be all Nuvio gives at a time, and what's missing here counts as removed.
     */
    static List<Saved> library(Context c, int place) throws Exception {
        List<Saved> out = new ArrayList<>();
        for (int from = 0; from < 40 * PAGE; ) {
            JSONArray l = ask(c, "sync_pull_library", of(place).put("p_limit", PAGE).put("p_offset", from)).list();
            if (l.length() == 0) return out;
            from += l.length();
            for (int i = 0; i < l.length(); i++) {
                JSONObject o = l.optJSONObject(i);
                String id = o == null ? "" : text(o, "content_id"), type = o == null ? "" : text(o, "content_type"), how = o == null ? "" : text(o, "status");
                if (!id.matches("tt\\d+|tmdb:\\d{1,9}") || !"movie".equals(type) && !"series".equals(type)) continue;
                out.add(new Saved(id, type, o.optLong("added_at"), "completed".equals(how) || "dropped".equals(how)));
            }
        }
        throw new IOException(); // it never ends
    }

    /** Saves these in someone's library. {@code user}: only in this account, also when someone else signed in just now. {@code who}: the name of who did it. Not for what's there already: that would be written over. */
    static void save(Context c, String user, int place, List<JSONObject> what, String who) throws Exception {
        ask(c, user, "sync_push_library_items", of(place).put("p_items", new JSONArray(what)).put("p_origin_client_id", who));
    }

    /** Takes these out of someone's library, by {@link Saved#key}. {@code user}: as {@link #save}. */
    static void remove(Context c, String user, int place, Set<String> what, String who) throws Exception {
        JSONArray keys = new JSONArray();
        for (String k : what) keys.put(new JSONObject().put("content_id", k.substring(k.indexOf('|') + 1)).put("content_type", k.substring(0, k.indexOf('|'))));
        ask(c, user, "sync_delete_library_items", of(place).put("p_keys", keys).put("p_origin_client_id", who));
    }

    /** Always with the place: without one Nuvio takes the first profile's. */
    private static JSONObject of(int place) throws JSONException { return new JSONObject().put("p_profile_id", place); }

    /** A text; "" for none, also where the answer says null. */
    static String text(JSONObject o, String k) { return o.isNull(k) ? "" : o.optString(k).trim(); }

    /** Asks as whoever is signed in: with a new pass when this one is about to end, or when Nuvio says it has. */
    private static SignIn.Answer ask(Context c, String what, JSONObject with) throws Exception { return ask(c, null, what, with); }

    /** The same, only when that's {@code user}; null: whoever it is. */
    private static SignIn.Answer ask(Context c, String user, String what, JSONObject with) throws Exception {
        Pass p = pass(c);
        if (p == null || !p.works() || user != null && !user.equals(p.user)) throw new SignedOut();
        if (SystemClock.elapsedRealtime() < quiet) throw new IOException(); // it asked for some rest: whoever wants something waits
        if (p == unsaved) again(c, p);
        if (System.currentTimeMillis() > p.until - 60_000) p = renewed(c, p);
        SignIn.Answer a = send("/rest/v1/rpc/" + what, with, p.access);
        if (a.code == 401) a = send("/rest/v1/rpc/" + what, with, renewed(c, p).access);
        if (a.code != 200 && a.code != 204) throw a.bad(); // 204: done, with nothing to say
        return a;
    }

    private static SignIn.Answer ask(Pass p, String what, JSONObject with) throws Exception {
        SignIn.Answer a = send("/rest/v1/rpc/" + what, with, p.access);
        if (a.code != 200) throw a.bad();
        return a;
    }

    /** Until then Nuvio wants to be left alone, by the clock that never jumps. A new sign-in starts afresh. */
    private static volatile long quiet;

    private static SignIn.Answer send(String path, JSONObject what, String access) throws IOException {
        SignIn.Answer a = SignIn.send(HOST + path, what.toString(), "Content-Type", "application/json", "apikey", APP_KEY, "Authorization", access == null ? null : "Bearer " + access);
        if (a.rest > 0) quiet = SystemClock.elapsedRealtime() + a.rest;
        return a;
    }

    // ---------------------------------------------------------------- the sign-in, on this TV

    private static volatile Pass pass;
    private static volatile boolean read;
    /** A new pass this TV couldn't write down (it's full, say): it works until Lumiere starts again, so it's tried again. */
    private static volatile Pass unsaved;

    /** The sign-in this TV has, or null. Also null when the TV lost the key to it. Only the first time it reads a file. */
    static Pass pass(Context c) {
        if (!read) first(c);
        return pass; // never waits for one that's being written down
    }

    /** Which account that is; "" for none. */
    static String user(Context c) {
        Pass p = pass(c);
        return p == null ? "" : p.user;
    }

    /** Whether it's known already, so {@link #pass} answers at once. */
    static boolean known() { return read; }

    private static synchronized void first(Context c) {
        if (read) return;
        try {
            JSONObject o = SignIn.read(c, FILE);
            pass = new Pass(o.optString("a"), o.optString("r"), o.optLong("t"), o.optString("u"), o.optString("e"));
        } catch (Exception e) {
            pass = null; // none, or nothing this TV can read
        }
        read = true;
    }

    private static synchronized void again(Context c, Pass p) {
        if (p == pass && p == unsaved) keep(c, p); // not when it was disconnected since
    }

    /**
     * Keeps the sign-in, or with null forgets it. False: this TV can't write it down safely; it counts until Lumiere starts
     * again, unless you forget it. Encrypting takes a TV a moment: off the main thread.
     */
    static synchronized boolean keep(Context c, Pass p) {
        pass = unsaved = p;
        read = true;
        if (p == null) {
            SignIn.delete(c, FILE);
            return true;
        }
        try {
            SignIn.write(c, FILE, new JSONObject().put("a", p.access).put("r", p.refresh).put("t", p.until).put("u", p.user).put("e", p.email));
            unsaved = null;
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
