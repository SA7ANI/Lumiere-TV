package com.lumiere.tv;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Remembers each profile's last Nuvio Continue Watching list (up to {@link #MAX} titles)
 * and tracks which profile opened each Nuvio app last so switching profiles starts Nuvio fresh.
 */
final class LastLists {
    static final int MAX = 12;
    private static final String FILE = "last_lists";
    private static final String LIST_PREFIX = "list:";
    private static final String BY_PREFIX = "by:";

    private LastLists() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static void update(Context c, String fromPkg, List<Nuvio.Item> items) {
        if (c == null || items == null || !Profiles.isMultiProfile(c) || !U.isNuvioPkg(fromPkg)) return;
        String me = Profiles.activeId(c);
        if (Tracker.of(c, me) != null || NuvioConnect.linkedPlace(c) > 0) return;

        List<Nuvio.Item> mineNow = new ArrayList<>();
        for (Nuvio.Item it : items) {
            if (it != null && fromPkg.equals(it.pkg)) mineNow.add(it);
        }

        String key = LIST_PREFIX + fromPkg + ":" + me;
        if (!mineNow.isEmpty()) {
            List<Nuvio.Item> capped = mineNow.size() > MAX ? mineNow.subList(0, MAX) : mineNow;
            String encoded = encode(capped);
            if (encoded != null) prefs(c).edit().putString(key, encoded).apply();
            return;
        }

        List<Nuvio.Item> cached = decode(prefs(c).getString(key, null));
        if (cached.isEmpty()) return;
        Set<String> seen = new HashSet<>();
        for (Nuvio.Item it : items) seen.add(it.key());
        for (Nuvio.Item it : cached) {
            if (seen.add(it.key())) items.add(it);
        }
    }

    static void forgetProfile(Context c, String id) {
        if (c == null || id == null) return;
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor ed = p.edit();
        String suffix = ":" + id;
        for (String k : p.getAll().keySet()) {
            if (k.startsWith(LIST_PREFIX) && k.endsWith(suffix)) ed.remove(k);
        }
        ed.apply();
    }

    static void clear(Context c) {
        if (c != null) prefs(c).edit().clear().apply();
    }

    static String nuvioIn(Intent i) {
        if (i == null) return null;
        String pkg = i.getPackage() != null ? i.getPackage() : (i.getComponent() != null ? i.getComponent().getPackageName() : null);
        return U.isNuvioPkg(pkg) ? pkg : null;
    }

    static boolean fresh(Context c, String nuvioPkg) {
        if (c == null || nuvioPkg == null || !Profiles.isMultiProfile(c)) return false;
        String prev = prefs(c).getString(BY_PREFIX + nuvioPkg, null);
        return prev != null && !prev.equals(Profiles.activeId(c));
    }

    static void openedBy(Context c, String nuvioPkg) {
        if (c == null || nuvioPkg == null) return;
        String me = Profiles.activeId(c);
        SharedPreferences p = prefs(c);
        if (!me.equals(p.getString(BY_PREFIX + nuvioPkg, null))) {
            p.edit().putString(BY_PREFIX + nuvioPkg, me).apply();
        }
    }

    private static String encode(List<Nuvio.Item> items) {
        try {
            JSONArray arr = new JSONArray();
            for (Nuvio.Item it : items) {
                JSONObject o = Watchlist.json(it);
                o.put("pkg", it.pkg);
                o.put("pos", it.positionMs);
                o.put("dur", it.durationMs);
                o.put("eng", it.engaged);
                o.put("wnt", it.watchNextType);
                if (it.episode != null) o.put("ep", it.episode);
                if (it.intentUri != null) o.put("uri", it.intentUri);
                arr.put(o);
            }
            return arr.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    private static List<Nuvio.Item> decode(String raw) {
        List<Nuvio.Item> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                Nuvio.Item it = Watchlist.item(o);
                if (it == null) continue;
                it.pkg = o.optString("pkg", U.NUVIO);
                it.watchNext = true;
                it.positionMs = o.optLong("pos");
                it.durationMs = o.optLong("dur");
                it.engaged = o.optLong("eng");
                it.watchNextType = o.optInt("wnt", -1);
                String ep = o.optString("ep", "");
                if (!ep.isEmpty()) {
                    it.episode = ep;
                    it.numbered = true;
                }
                String uri = o.optString("uri", "");
                if (!uri.isEmpty()) it.intentUri = uri;
                out.add(it);
            }
        } catch (Throwable ignored) {}
        return out;
    }
}
