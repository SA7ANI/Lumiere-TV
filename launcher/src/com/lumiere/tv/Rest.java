package com.lumiere.tv;

import android.content.Context;
import android.graphics.Color;
import android.media.AudioManager;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.Date;
import java.util.Locale;

/**
 * Ambient Rest mode: after an hour of Ambient (or 10 min at night, 23:00–06:00) when no audio
 * is playing, fades to a dim floating clock on black that shifts position each minute.
 */
final class Rest extends FrameLayout {
    static final int NEVER = 0, HOUR = 1, NIGHT = 2;
    static final long HOUR_MS = 3_600_000L, NIGHT_MS = 600_000L;
    static final int FROM = 23, UNTIL = 6;
    static final long RIGHT_MS = 1_798_000_000_000L;
    static final long SAME_MS = 5_000L;
    static final int FADE_MS = 4000;
    private static final int MOVE_MS = 700;

    static boolean due(int when, long since, long time, int hour) {
        if (when == HOUR) return since >= HOUR_MS;
        return when == NIGHT && since >= NIGHT_MS && time >= RIGHT_MS && (hour >= FROM || hour < UNTIL);
    }

    static final class Watch {
        private Object who;
        private long since, left;
        private boolean resting;

        void begin(Object w, long now) {
            boolean on = who != null || (left > 0 && now - left <= SAME_MS);
            if (!on) {
                since = now;
                resting = false;
            }
            who = w;
            left = 0;
        }

        boolean resting() { return resting; }

        boolean tick(int when, long now, long time, int hour, boolean sound) {
            if (resting) return false;
            if (sound) since = now;
            return resting = due(when, now - since, time, hour);
        }

        void end(Object w, long now, boolean button) {
            if (w != who) return;
            who = null;
            left = button ? 0 : now;
            if (button) resting = false;
        }
    }

    static final Watch WATCH = new Watch();

    static boolean sound(Context c) {
        try {
            AudioManager a = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            return a != null && a.isMusicActive();
        } catch (Throwable t) {
            return false;
        }
    }

    private final TextView clock;
    private final int edge;
    private final boolean still;

    Rest(Context c, FrameLayout into, int step, boolean still, int fadeMs, final Runnable black) {
        super(c);
        this.still = still;
        edge = V.px(V.edge(c));
        setBackgroundColor(Color.BLACK);
        clock = V.text(c, "", 30, 400, 0x85D6CCBC);
        clock.setFontFeatureSettings("tnum");
        addView(clock, U.flp(U.WRAP, U.WRAP, Gravity.TOP | Gravity.LEFT));
        into.addView(this, U.flp(U.MATCH, U.MATCH, Gravity.CENTER));
        time();
        place(step);
        setAlpha(fadeMs > 0 && !still ? 0f : 1f);
        if (fadeMs > 0 && !still) {
            animate().alpha(1f).setDuration(fadeMs).withEndAction(black).start();
        } else if (black != null) {
            black.run();
        }
    }

    void step(int n) {
        time();
        place(n);
    }

    private void time() {
        String p = DateFormat.is24HourFormat(getContext())
                ? "HH:mm"
                : Tr.datePattern(Locale.getDefault(), "h:mm", "hm");
        clock.setText(DateFormat.format(p, new Date()));
    }

    private void place(int step) {
        int[][] pos = {
                {edge, edge},
                {U.W - edge - V.dp(130), edge},
                {edge, U.H - edge - V.dp(46)},
                {U.W - edge - V.dp(130), U.H - edge - V.dp(46)}
        };
        int[] xy = pos[Math.abs(step) % pos.length];
        if (still) {
            clock.setTranslationX(xy[0]);
            clock.setTranslationY(xy[1]);
        } else {
            clock.animate().translationX(xy[0]).translationY(xy[1]).setDuration(MOVE_MS).start();
        }
    }
}
