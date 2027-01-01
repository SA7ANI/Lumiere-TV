package com.lumiere.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Shared motion helper that respects both Lumiere's Reduced motion toggle and the TV's
 * system animation scale (Settings.Global.ANIMATOR_DURATION_SCALE).
 */
final class Motion {
    private Motion() {}

    static boolean reduced(Context c) {
        SharedPreferences p = U.prefs(c);
        return p.contains(U.P_REDUCED_MOTION) ? p.getBoolean(U.P_REDUCED_MOTION, false) : off(tvSpeed(c));
    }

    static float tvSpeed(Context c) {
        try {
            return Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        } catch (Throwable t) {
            return 1f;
        }
    }

    static boolean off(float tvSpeed) { return tvSpeed <= 0.01f; }

    static int ms(Context c, int ms) { return reduced(c) ? 0 : ms; }

    static void zoom(View v, float to, int ms) {
        if (reduced(v.getContext())) {
            v.animate().cancel();
            v.setScaleX(1f);
            v.setScaleY(1f);
        } else {
            v.animate().scaleX(to).scaleY(to).setDuration(ms).setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    static void fade(View v, float to, int ms) {
        if (!reduced(v.getContext())) {
            v.animate().alpha(to).setDuration(ms).start();
            return;
        }
        v.animate().cancel();
        v.setAlpha(to);
    }
}
