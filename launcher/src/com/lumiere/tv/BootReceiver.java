package com.lumiere.tv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.UserManager;

/**
 * Opens Lumiere TV automatically when the TV or box finishes booting, if enabled in
 * Settings → Device & remote → Open Lumiere on TV restart.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_USER_UNLOCKED.equals(action)
                && !"android.intent.action.QUICKBOOT_POWERON".equals(action)) return;
        if (Build.VERSION.SDK_INT >= 24) {
            UserManager um = (UserManager) context.getSystemService(Context.USER_SERVICE);
            if (um != null && !um.isUserUnlocked()) return;
        }
        try {
            if (!U.prefs(context).getBoolean(U.P_LAUNCH_ON_BOOT, true)) return;
        } catch (Throwable ignored) {
            return;
        }
        if (HomeButtonService.launchFromBoot()) return;
        Intent i = HomeActivity.homeIntent(context).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            context.startActivity(i);
        } catch (Throwable ignored) {}
    }
}
