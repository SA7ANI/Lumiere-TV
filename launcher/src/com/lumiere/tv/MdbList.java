package com.lumiere.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@link Tracker} at MDBList: what's paused, and its Up Next. Lumiere only reads.
 */
final class MdbList extends Tracker {
    private static final String HOST = "api.mdblist.com";
    private static final String APP = "gdOdAGOAEVIsEDJBJZPFV4eBzhAiOwcGhYZoRYeh";

    MdbList() {
        super("MDBList", "mdblist.com", "mdb_", APP, "write", "/oauth/device-authorization/", "/oauth/token/", "/oauth/revoke_token/", "/sync/last_activities",
                new String[] {"/sync/playback", "", "paused_at episode_paused_at"},
                new String[] {"/upnext?limit=100", "items", "journal_at watched_at season_watched_at episode_watched_at dropped_at upnext_at"});
    }

    @Override String url(Context c, String path) { return "https://" + HOST + path; }

    @Override long rest() { return 2 * 60_000; }
    @Override boolean byItself() { return true; }

    @Override List<NuvioAccount.Entry> read(int i, JSONArray l) { return i == 0 ? paused(l) : next(l, todayIso()); }

    @Override String alsoWhen(int part) { return part == 0 ? "" : todayIso(); }

    private static String todayIso() {
        Dates.Day d = Dates.Day.today();
        return String.format(Locale.US, "%04d-%02d-%02d", d.year, d.month, d.day);
    }

    private static List<NuvioAccount.Entry> paused(JSONArray l) {
        List<NuvioAccount.Entry> out = new ArrayList<>();
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            if (o == null) continue;
            final boolean film = "movie".equals(o.optString("type"));
            JSONObject t = o.optJSONObject(film ? "movie" : "show");
            String when = NuvioAccount.text(o, "paused_at");
            NuvioAccount.Entry e = t == null ? null : entry(t, film, when.isEmpty() ? NuvioAccount.text(o, "updated_at") : when);
            if (e != null && !film) {
                JSONObject at = o.optJSONObject("episode"), season = t.optJSONObject("season"), inside = season == null ? null : season.optJSONObject("episode");
                e.season = first(at, "season", "season_number", t, "season", season, "number");
                e.episode = first(at, "number", "episode", "episode_number", t, "episode", inside, "number", season, "episode");
            }
            if (e != null) e = halfway(e, o.optDouble("progress", 0), o.optBoolean("past_watched_mark"));
            if (e != null) out.add(e);
        }
        return out;
    }

    private static int first(Object... at) {
        JSONObject in = null;
        for (Object x : at) {
            if (!(x instanceof String)) in = (JSONObject) x;
            else if (in != null && in.optInt((String) x) > 0) return in.optInt((String) x);
        }
        return 0;
    }

    private static List<NuvioAccount.Entry> next(JSONArray l, String today) {
        List<NuvioAccount.Entry> out = new ArrayList<>();
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i), t = o == null ? null : o.optJSONObject("show"), at = o == null ? null : o.optJSONObject("next_episode");
            NuvioAccount.Entry e = t == null || at == null ? null : entry(t, false, NuvioAccount.text(o, "last_watched_at"));
            if (e == null || NuvioAccount.text(at, "air_date").compareTo(today) > 0) continue;
            e.season = at.optInt("season");
            e.episode = at.optInt("episode");
            if (e.season > 0 && e.episode > 0) out.add(e);
        }
        return out;
    }
}
