package com.lumiere.tv;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;
import java.util.Iterator;
import java.util.Locale;

/**
 * Diagnostic ring buffer of recent Home / button / display / playback events (up to {@link #KEPT}),
 * stored locally without titles, app names, or links for inclusion in diagnostics reports.
 */
final class Events {
    static final int KEPT = 40;

    enum What {
        HOME_STARTED("Lumiere Home started"),
        IN_FRONT("Lumiere Home in front"),
        LEFT("Lumiere Home left the screen"),
        OTHER_APP("Another app in front"),
        TV_HOME("The TV's own home screen in front"),
        HELPER_ON("Lumiere Home button started"),
        HELPER_OFF("Lumiere Home button stopped"),
        HOME("Home pressed"),
        HOME_TWICE("Home pressed twice"),
        HOME_HELD("Home held"),
        ASKED("Lumiere asked to come in front"),
        REFUSED("The TV didn't let Lumiere come in front"),
        AWAKE("Screen on"),
        ASLEEP("Screen off"),
        HDMI_ON("HDMI connected"),
        HDMI_OFF("HDMI disconnected"),
        SAVER("Screensaver started"),
        SAVER_END("Screensaver ended"),
        OPENED("A title opened in an app"),
        NOT_OPENED("A title didn't open");

        final String says;

        What(String says) { this.says = says; }

        boolean place() { return this == IN_FRONT || this == LEFT || this == OTHER_APP; }
    }

    private static final class Event {
        final long at;
        final What what;

        Event(long at, What what) {
            this.at = at;
            this.what = what;
        }
    }

    private static final String FILE = "events", KEY = "last";
    private static Deque<Event> all;

    private Events() {}

    static synchronized void note(Context c, What what) {
        try {
            if (all == null) all = read(c.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, ""));
            if (!add(all, System.currentTimeMillis(), what)) return;
            c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, write(all)).apply();
        } catch (Throwable ignored) {}
    }

    static synchronized String told(Context c) {
        try {
            return told(all != null ? all : read(c.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, "")));
        } catch (Throwable t) {
            return "";
        }
    }

    private static boolean add(Deque<Event> to, long at, What what) {
        if (what.place() && !to.isEmpty() && to.getLast().what == what) return false;
        to.addLast(new Event(at, what));
        while (to.size() > KEPT) to.removeFirst();
        return true;
    }

    private static String told(Deque<Event> of) {
        if (of.isEmpty()) return "";
        SimpleDateFormat time = new SimpleDateFormat("d MMM HH:mm:ss", Locale.ENGLISH);
        StringBuilder b = new StringBuilder("\n\nThe last ").append(of.size()).append(" events, newest first:");
        for (Iterator<Event> i = of.descendingIterator(); i.hasNext(); ) {
            Event e = i.next();
            b.append('\n').append(time.format(new Date(e.at))).append("  ").append(e.what.says);
        }
        return b.toString();
    }

    private static String write(Deque<Event> of) {
        StringBuilder b = new StringBuilder();
        for (Event e : of) b.append(b.length() == 0 ? "" : " ").append(e.at).append(':').append(e.what.name());
        return b.toString();
    }

    private static Deque<Event> read(String s) {
        Deque<Event> out = new ArrayDeque<>();
        for (String one : s.split(" ")) {
            int colon = one.indexOf(':');
            try {
                add(out, Long.parseLong(one.substring(0, colon)), What.valueOf(one.substring(colon + 1)));
            } catch (RuntimeException ignored) {}
        }
        return out;
    }
}
