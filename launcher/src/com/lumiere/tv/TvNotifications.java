package com.lumiere.tv;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads active Android TV notifications via {@link NowPlayingListener} and provides safe actions.
 */
final class TvNotifications {
    static final String ACTION_TV_NOTIFICATIONS = "com.android.tvlauncher.NOTIFICATIONS";
    private static final String PREF_HIDDEN = "notif_hidden_v1";

    static final class Entry {
        final String key;
        final String hiddenToken;
        final String packageName;
        final String appName;
        final String title;
        final String text;
        final long postTime;
        final boolean clearable;
        final PendingIntent contentIntent;

        Entry(String key, String hiddenToken, String packageName, String appName, String title, String text,
              long postTime, boolean clearable, PendingIntent contentIntent) {
            this.key = key;
            this.hiddenToken = hiddenToken;
            this.packageName = packageName;
            this.appName = appName;
            this.title = title;
            this.text = text;
            this.postTime = postTime;
            this.clearable = clearable;
            this.contentIntent = contentIntent;
        }
    }

    private static final Map<String, String> appNames = new HashMap<>();
    private static volatile Runnable listener;

    static void setListener(Runnable r) {
        listener = r;
    }

    static void notifyChanged() {
        Runnable r = listener;
        if (r != null) {
            U.MAIN.removeCallbacks(r);
            U.MAIN.postDelayed(r, 120);
        }
    }

    static boolean hasAccess(Context c) {
        return NowPlaying.allowed(c);
    }

    static List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<>();
        StatusBarNotification[] raw = NowPlayingListener.activeNotifications();
        if (raw == null || raw.length == 0) return out;

        String selfPkg = c.getPackageName();
        PackageManager pm = c.getPackageManager();
        Set<String> hidden = hiddenSet(c);
        for (StatusBarNotification sbn : raw) {
            if (sbn == null) continue;
            String pkg = sbn.getPackageName();
            if (TextUtils.isEmpty(pkg) || pkg.equals(selfPkg)) continue;
            String token = sbn.getKey() + "|" + sbn.getPostTime();
            if (hidden.contains(token)) continue;
            Notification n = sbn.getNotification();
            if (n == null) continue;
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;

            Bundle extras = n.extras;
            String title = extras != null ? charSeq(extras.getCharSequence(Notification.EXTRA_TITLE)) : "";
            String text = extras != null ? charSeq(extras.getCharSequence(Notification.EXTRA_TEXT)) : "";
            if (TextUtils.isEmpty(text) && extras != null) {
                text = charSeq(extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
            }
            if (TextUtils.isEmpty(title) && TextUtils.isEmpty(text)) continue;
            if (TextUtils.isEmpty(title)) {
                title = resolveAppName(pm, pkg);
            }

            out.add(new Entry(
                    sbn.getKey(),
                    token,
                    pkg,
                    resolveAppName(pm, pkg),
                    title,
                    text,
                    sbn.getPostTime(),
                    sbn.isClearable(),
                    n.contentIntent
            ));
        }
        Collections.sort(out, (a, b) -> Long.compare(b.postTime, a.postTime));
        return out;
    }

    static int count(Context c) {
        if (!hasAccess(c)) return 0;
        return list(c).size();
    }

    static void open(Context c, Entry e) {
        if (e == null) return;
        boolean launched = false;
        if (e.contentIntent != null) {
            try {
                e.contentIntent.send();
                launched = true;
            } catch (Throwable ignored) {}
        }
        if (!launched) {
            try {
                Intent launch = c.getPackageManager().getLeanbackLaunchIntentForPackage(e.packageName);
                if (launch == null) launch = c.getPackageManager().getLaunchIntentForPackage(e.packageName);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    c.startActivity(launch);
                    launched = true;
                }
            } catch (Throwable ignored) {}
        }
        if (launched) {
            dismiss(c, e);
        }
    }

    static void dismiss(Context c, Entry e) {
        if (e == null) return;
        Set<String> hidden = new HashSet<>(hiddenSet(c));
        hidden.add(e.hiddenToken);
        if (hidden.size() > 60) {
            // Keep preferences bounded if many ongoing notifications are dismissed over time
            Set<String> trimmed = new HashSet<>();
            int i = 0;
            for (String s : hidden) {
                if (i++ >= 40) break;
                trimmed.add(s);
            }
            hidden = trimmed;
        }
        U.prefs(c).edit().putStringSet(PREF_HIDDEN, hidden).apply();
        if (e.clearable) {
            NowPlayingListener.cancel(e.key);
        }
    }

    static void clearAll(Context c) {
        List<Entry> entries = list(c);
        if (entries.isEmpty()) return;
        Set<String> hidden = new HashSet<>(hiddenSet(c));
        for (Entry e : entries) {
            hidden.add(e.hiddenToken);
            if (e.clearable) NowPlayingListener.cancel(e.key);
        }
        U.prefs(c).edit().putStringSet(PREF_HIDDEN, hidden).apply();
    }

    private static Set<String> hiddenSet(Context c) {
        Set<String> s = U.prefs(c).getStringSet(PREF_HIDDEN, null);
        return s != null ? s : Collections.emptySet();
    }

    static boolean hasSystemPanel(Context c) {
        try {
            Intent i = new Intent(ACTION_TV_NOTIFICATIONS);
            return c.getPackageManager().resolveActivity(i, 0) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean openSystemPanel(Context c) {
        return Apps.start(c, new Intent(ACTION_TV_NOTIFICATIONS));
    }

    static void openAccessSettings(Context c) {
        Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        if (!Apps.start(c, i)) {
            Toast.makeText(c, Tr.s(R.string.notif_access_unavailable), Toast.LENGTH_SHORT).show();
        }
    }

    static String relativeTime(long whenMs) {
        if (whenMs <= 0L) return "";
        return android.text.format.DateUtils.getRelativeTimeSpanString(
                whenMs,
                System.currentTimeMillis(),
                android.text.format.DateUtils.MINUTE_IN_MILLIS,
                android.text.format.DateUtils.FORMAT_ABBREV_RELATIVE
        ).toString();
    }

    private static String charSeq(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }

    private static String resolveAppName(PackageManager pm, String pkg) {
        synchronized (appNames) {
            String cached = appNames.get(pkg);
            if (cached != null) return cached;
        }
        String label = pkg;
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence cs = pm.getApplicationLabel(ai);
            if (!TextUtils.isEmpty(cs)) label = cs.toString();
        } catch (Throwable ignored) {}
        synchronized (appNames) {
            appNames.put(pkg, label);
        }
        return label;
    }
}
