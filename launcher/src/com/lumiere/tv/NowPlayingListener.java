package com.lumiere.tv;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Listens for media sessions (Now Playing) and active TV notifications when notification access is enabled.
 */
public final class NowPlayingListener extends NotificationListenerService {
    private static volatile NowPlayingListener active;

    @Override public void onListenerConnected() {
        active = this;
        TvNotifications.notifyChanged();
    }

    @Override public void onListenerDisconnected() {
        if (active == this) active = null;
        TvNotifications.notifyChanged();
    }

    @Override public void onDestroy() {
        if (active == this) active = null;
        super.onDestroy();
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        TvNotifications.notifyChanged();
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        TvNotifications.notifyChanged();
    }

    static StatusBarNotification[] activeNotifications() {
        NowPlayingListener s = active;
        if (s == null) return null;
        try {
            return s.getActiveNotifications();
        } catch (Throwable t) {
            return null;
        }
    }

    static void cancel(String key) {
        NowPlayingListener s = active;
        if (s == null || key == null) return;
        try {
            s.cancelNotification(key);
        } catch (Throwable ignored) {}
    }
}
