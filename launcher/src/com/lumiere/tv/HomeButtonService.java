package com.lumiere.tv;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityEvent;

/**
 * The remote's buttons, as far as Lumiere needs them. Android TV sends the Home key to the system's own
 * home screen; an accessibility service that filters key events is the one supported way to get it first.
 * It started from Veil's HomeButtonService (github.com/trbrnt/Veil, Copyright trbrnt, GPL-3.0), by way of
 * Horizon Home Kit.
 * This service asks for key events and for "a different window is now in front", nothing more: it can't read
 * what's on the screen (canRetrieveWindowContent is off in res/xml/home_button_service.xml).
 *
 * Home button: opens Lumiere. Two quick presses open recent apps and holding it opens All apps, as on the
 * stock home screen (Android only does that itself when it gets the key, and here it never does). If the
 * stock home screen still comes up some other way (a system dialog), Lumiere is put back in front. An update
 * of Lumiere itself is caught when this service starts again (see onServiceConnected).
 *
 * "Ask who's watching on wake": when the screen turns on, or the TV is switched back on while this box stayed
 * awake (its HDMI comes back), Home comes to the front with the profile picker, unless a different app came up
 * with the wake (a cast from a phone). See Profiles.Wake.
 *
 * Netflix button: NVIDIA's system handles it before any app sees it. It starts Netflix, or, when Netflix
 * is switched off (Settings > Device & remote > Remote buttons > Disable Netflix button, or mac/netflix-off.command), opens
 * Netflix's Play Store page. In that second case this sends you straight back to the app you were in.
 */
public class HomeButtonService extends AccessibilityService {
    private static final String TAG = "LumiereTVKey";
    private static final String PLAY_STORE = "com.android.vending";
    /** Stock home screens to replace: package, and how the class name of its main screen ends. */
    private static final String[][] STOCK_HOME_SCREENS = {
            {"com.google.android.tvlauncher", "MainActivity"},        // Android TV
            {"com.google.android.apps.tv.launcherx", "HomeActivity"}, // Google TV
            // Fire TV (1.9.2). Only its home: Fire OS's own settings live in the same app (MainSettingsActivity).
            {FireHome.LAUNCHER, ".ui.HomeActivity_vNext"},
    };

    /** A second Home press starting this soon after the first one ended opens recent apps. */
    private static final long DOUBLE_PRESS_MS = 280;

    private long netflixKeyAt;          // when the Netflix button was last pressed (uptime ms)
    private int bounces;                // how often we've sent you back since that press
    private String netflixJob;          // the Netflix button's job at that press (null: none), 1.7.0
    private boolean netflixJobDone;     // and whether it has run over Netflix since
    private String lastApp, appAtPress; // the app in front now / when the Netflix button was pressed
    private String lastCls, clsAtPress; // and its screen (Lumiere's Settings comes back as Settings)

    private final Handler main = new Handler(Looper.getMainLooper());
    private String appAtSleep;          // the app in front when the screen (or the TV) went off
    private long tvOffAt, lastAskAt;    // elapsedRealtime: HDMI went away / we last asked who's watching
    private boolean screenRxOn, hdmiRxOn;
    /** Context.RECEIVER_NOT_EXPORTED (API 33); Lumiere compiles against an older SDK. */
    private static final int RECEIVER_NOT_EXPORTED_FLAG = 0x4;
    /** Android's (hidden) HDMI hotplug broadcast, sticky, extra "state": the TV on the other end on or off. */
    private static final String ACTION_HDMI_PLUGGED = "android.intent.action.HDMI_PLUGGED";
    private final BroadcastReceiver screenRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                main.removeCallbacks(wakeAsk);
                appAtSleep = lastApp;
                if (volumeHold != null) volumeHold.stop(); // no volume steps in the dark (1.9.0)
            } else if (Intent.ACTION_SCREEN_ON.equals(a)) {
                main.removeCallbacks(wakeAsk);
                if (askOnWake()) main.postDelayed(wakeAsk, Profiles.Wake.WAKE_SETTLE_MS);
            } else if (ACTION_HDMI_PLUGGED.equals(a) && !isInitialStickyBroadcast()) {
                long now = SystemClock.elapsedRealtime();
                if (!i.getBooleanExtra("state", true)) {
                    // The TV went off (or to another input). If this box stays awake, it's back when HDMI is.
                    if (screenOn()) appAtSleep = lastApp;
                    tvOffAt = now;
                    main.removeCallbacks(wakeAsk);
                } else {
                    boolean wake = screenOn() && askOnWake() && Profiles.Wake.tvOnCountsAsWake(tvOffAt, now, lastAskAt);
                    tvOffAt = 0;
                    if (wake) {
                        android.util.Log.i(TAG, "TV back on while awake");
                        main.removeCallbacks(wakeAsk);
                        main.postDelayed(wakeAsk, Profiles.Wake.WAKE_SETTLE_MS);
                    }
                }
            }
        }
    };
    /** Shortly after the screen comes on: Home + "Who's watching?", unless something new came up meanwhile. */
    private final Runnable wakeAsk = () -> {
        if (!askOnWake()) return;
        if (!Profiles.Wake.takeOverOnWake(appAtSleep, lastApp, getPackageName())) {
            android.util.Log.i(TAG, "woke into another app: who's watching waits for Home");
            return;
        }
        android.util.Log.i(TAG, "woke: who's watching");
        lastAskAt = SystemClock.elapsedRealtime();
        openLumiere(false, true);
    };
    private boolean homeWaitingSecond;  // waiting briefly after a single Home press for a second press
    private boolean homeIsSecond;       // the Home press going on is the second of two quick presses
    private boolean homeHeld;           // ... and has been held long enough to open All apps
    private final Runnable pendingHome = () -> {
        homeWaitingSecond = false;
        openLumiere(false);
    };
    private final Runnable onHomeHeld = () -> {
        homeHeld = true;
        homeWaitingSecond = false;
        main.removeCallbacks(pendingHome);
        openLumiere(true);
    };

    /** Where Home notes whether it is on screen (its own small file, so Home's settings listener never sees it). */
    private static final String STATE = "home_state", K_IN_FRONT = "home_in_front";
    private static volatile boolean homeUp; // the same, while Lumiere runs
    private final FireHome fireHome = new FireHome();
    /** How soon after an update this service must be back for it to count as "the update just stopped Home". */
    static final long REOPEN_WINDOW_MS = 30_000;

    /** Called by Home from onResume (true) and onPause (false). An update stops Lumiere without an onPause. */
    static void noteHomeInFront(Context c, boolean inFront) {
        homeUp = inFront;
        if (inFront) FireHome.lumiereUp(SystemClock.uptimeMillis());
        c.getSharedPreferences(STATE, Context.MODE_PRIVATE).edit().putBoolean(K_IN_FRONT, inFront).apply();
    }

    /** When Settings handed an update to Android's installer (1-click update), so Home comes back after it. */
    private static final String K_SELF_UPDATE_AT = "self_update_at";
    /** How long after "Install now" the update may land and still count as that one (time to confirm Android's dialog). */
    static final long SELF_UPDATE_WINDOW_MS = 15 * 60_000L;

    static void noteSelfUpdate(Context c) {
        c.getSharedPreferences(STATE, Context.MODE_PRIVATE).edit().putLong(K_SELF_UPDATE_AT, System.currentTimeMillis()).apply();
    }

    /** Home was on screen when Lumiere was updated, and that update was just now. */
    static boolean reopenAfterUpdate(boolean homeWasInFront, long updatedAtMs, long nowMs) {
        return reopenAfterUpdate(homeWasInFront, 0L, updatedAtMs, nowMs);
    }

    /**
     * The update was just now, and either Home was on screen or the update is the one Lumiere's own
     * "Install now" started (from Settings, so Home wasn't on screen, but that's where you want to land).
     */
    static boolean reopenAfterUpdate(boolean homeWasInFront, long selfUpdateAtMs, long updatedAtMs, long nowMs) {
        long since = nowMs - updatedAtMs;
        if (since < 0 || since >= REOPEN_WINDOW_MS) return false;
        if (homeWasInFront) return true;
        long asked = updatedAtMs - selfUpdateAtMs;
        return selfUpdateAtMs > 0 && asked >= 0 && asked < SELF_UPDATE_WINDOW_MS;
    }

    /** This service while Android runs it; null while it's switched off. */
    private static volatile HomeButtonService live;

    /** Whether {@link #turnOff} can work here: Android 9 and later let the service do it. */
    static boolean canTurnOff() { return live != null && Build.VERSION.SDK_INT >= 28; }

    /** Puts the device to sleep (Android calls it locking the screen), and the TV with it. Only when you asked for it. */
    static boolean turnOff() {
        HomeButtonService s = live;
        return s != null && Build.VERSION.SDK_INT >= 28 && s.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
    }

    /**
     * Whether {@link #recents} has something to open: Android TV's own recent apps screen, as on a Shield (seen there,
     * 3 Dec). Google's Android TV 14 image has none, and then nothing happens (seen in the emulator, 16 Dec).
     */
    static boolean hasRecents(Context c) {
        if (live == null) return false;
        try {
            c.getPackageManager().getActivityInfo(new ComponentName("com.android.systemui", "com.android.systemui.recents.tv.RecentsTvActivity"), 0);
            return true;
        } catch (PackageManager.NameNotFoundException none) {
            return false;
        }
    }

    /** Whether {@link #launchFromBoot} can open Home directly (AccessibilityService bypasses Android 10+ BAL). */
    static boolean launchFromBoot() {
        HomeButtonService s = live;
        if (s == null) return false;
        s.launchOnBootIfNeeded();
        return true;
    }

    private void launchOnBootIfNeeded() {
        try {
            if (!U.prefs(this).getBoolean(U.P_LAUNCH_ON_BOOT, true)) return;
            if (SystemClock.elapsedRealtime() >= 300_000L) return;
            int bootCount = android.provider.Settings.Global.getInt(getContentResolver(),
                    android.provider.Settings.Global.BOOT_COUNT, -1);
            android.content.SharedPreferences st = getSharedPreferences(STATE, MODE_PRIVATE);
            if (bootCount > 0 && st.getInt("boot_count", -1) == bootCount) return;
            if (bootCount > 0) st.edit().putInt("boot_count", bootCount).apply();
            if (!HomeActivity.onScreen()) {
                android.util.Log.i(TAG, "boot complete: opening Lumiere");
                openLumiere();
                // Stock launcher on low-RAM / older Android TVs can steal focus right after boot; re-assert once.
                U.MAIN.postDelayed(() -> {
                    if (live == this && !HomeActivity.onScreen()) openLumiere();
                }, 2500L);
            }
        } catch (Throwable ignored) {}
    }

    /** Whether the user previously enabled HomeButtonService, but the TV turned it off. */
    static boolean wasEnabledButOff(Context c) {
        if (live != null) return false;
        try {
            return c.getSharedPreferences(STATE, MODE_PRIVATE).getBoolean("was_enabled", false);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Recent apps, as two quick presses of Home open them. */
    static boolean recents() {
        HomeButtonService s = live;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_RECENTS);
    }

    @Override protected void onServiceConnected() {
        android.util.Log.i(TAG, "connected");
        live = this;
        try {
            getSharedPreferences(STATE, MODE_PRIVATE).edit().putBoolean("was_enabled", true).apply();
        } catch (Throwable ignored) {}
        askForKeys();
        loadRemap();
        try {
            U.prefs(this).registerOnSharedPreferenceChangeListener(remapChanged);
        } catch (Throwable ignored) {}
        if (!screenRxOn) {
            try {
                IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
                f.addAction(Intent.ACTION_SCREEN_OFF);
                registerReceiver(screenRx, f);
                screenRxOn = true;
            } catch (Throwable ignored) {}
        }
        if (!hdmiRxOn) {
            // On its own: HDMI_PLUGGED is a hidden action. Where a ROM doesn't list it as a system-only broadcast,
            // Android 14+ refuses an unflagged registration, and that must not cost the screen on/off one above.
            // Not exported: only Android itself (and Lumiere) can send it to us.
            try {
                IntentFilter f = new IntentFilter(ACTION_HDMI_PLUGGED);
                if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenRx, f, RECEIVER_NOT_EXPORTED_FLAG);
                else registerReceiver(screenRx, f);
                hdmiRxOn = true;
            } catch (Throwable t) {
                android.util.Log.w(TAG, "no HDMI events: " + t.getClass().getSimpleName());
            }
        }
        // An update stops Lumiere, and Android puts its own home screen in front about a second before this
        // service is running again, so the "stock home came up" event below is missed and the TV stays there.
        // If Home was on screen when the update came, or Lumiere's own "Install now" started it, put Home back.
        try {
            android.content.SharedPreferences st = getSharedPreferences(STATE, MODE_PRIVATE);
            boolean wasInFront = st.getBoolean(K_IN_FRONT, false);
            long selfUpdateAt = st.getLong(K_SELF_UPDATE_AT, 0L);
            if (selfUpdateAt != 0L) st.edit().remove(K_SELF_UPDATE_AT).apply(); // counts for one update only
            long updatedAt = getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime;
            if (reopenAfterUpdate(wasInFront, selfUpdateAt, updatedAt, System.currentTimeMillis())) {
                android.util.Log.i(TAG, wasInFront ? "updated while Home was on screen: back to Home"
                        : "updated from Lumiere's Install now: back to Home");
                openLumiere();
            } else {
                launchOnBootIfNeeded();
            }
        } catch (Throwable ignored) {
            // Never take the service down over this; the next Home press still brings Lumiere.
        }
        launchOnBootIfNeeded();
        Sleep.arm(this); // after a restart of a TV where Lumiere isn't the home app
    }

    @Override public void onDestroy() {
        if (live == this) live = null;
        try {
            U.prefs(this).unregisterOnSharedPreferenceChangeListener(remapChanged);
        } catch (Throwable ignored) {}
        Remap.current = java.util.Collections.emptyMap();
        main.removeCallbacks(onHomeHeld);
        main.removeCallbacks(pendingHome);
        main.removeCallbacks(wakeAsk);
        if (volumeHold != null) volumeHold.stop();
        if (screenRxOn || hdmiRxOn) {
            // One receiver for both registrations: unregistering it removes both.
            screenRxOn = false;
            hdmiRxOn = false;
            try { unregisterReceiver(screenRx); } catch (Throwable ignored) {}
        }
        super.onDestroy();
    }

    @Override public boolean onKeyEvent(KeyEvent e) {
        watchVolume(e); // never takes the key: every event below still goes where it went before
        fireHome.button(e.getKeyCode(), SystemClock.uptimeMillis()); // nor does this
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_HOME:
                onHomeKey(e);
                return true; // the system never sees Home, so its own home screen can't start
            case KeyEvent.KEYCODE_BUTTON_12: // the Netflix button on the SHIELD remote; elsewhere a button like any other
                if (!U.isShield()) return otherKey(e);
                if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                    // NVIDIA's system may act on it whatever we do: what it opens in the next 4 s answers this press
                    // (onAccessibilityEvent). Settings asking which button: Netflix coming up is undone, back to it.
                    netflixKeyAt = SystemClock.uptimeMillis();
                    bounces = 0;
                    appAtPress = lastApp;
                    clsAtPress = lastCls;
                    netflixJob = Remap.netflixJobAtPress(ask != null, screenOn(), Remap.current.get(KeyEvent.KEYCODE_BUTTON_12));
                    netflixJobDone = false;
                }
                // Like any button (1.7.0): a job fires, Settings' question gets its answer, no job passes untouched
                return otherKey(e);
            default:
                return otherKey(e);
        }
    }

    // ------------------------------------------------------------------ held volume (1.9.0, GitHub #19 and #5)

    private VolumeHold volumeHold;

    /** Holding Volume where Android loses the repeats of keys this service sees: see {@link VolumeHold}. */
    /**
     * What to ask Android for: {@code flags} with the buttons, or without them ("Fix for holding Volume"). While any
     * service asks for the buttons, Android gives a volume button to the sound once and drops its repeats, so holding
     * it moves one step.
     */
    static int keyFlags(int flags, boolean leaveKeys) {
        int keys = android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        return leaveKeys ? flags & ~keys : flags | keys;
    }

    /** Asks for the buttons, or stops asking, as chosen. Android starts this service asking for them (its xml). */
    private void askForKeys() {
        try {
            android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) return;
            boolean leave = U.prefs(this).getBoolean(U.P_NO_KEYS, false);
            int flags = keyFlags(info.flags, leave);
            if (flags == info.flags) return;
            info.flags = flags;
            setServiceInfo(info);
            main.removeCallbacks(onHomeHeld);
            main.removeCallbacks(pendingHome);
            homeWaitingSecond = homeIsSecond = homeHeld = false;
            if (volumeHold != null) volumeHold.stop();
            android.util.Log.i(TAG, "fix for holding Volume: " + (leave ? "on, every button is the TV's" : "off"));
        } catch (Throwable t) {
            android.util.Log.w(TAG, "fix for holding Volume: " + t);
        }
    }

    private void watchVolume(KeyEvent e) {
        try {
            if (volumeHold == null) volumeHold = makeVolumeHold();
            // the screen asked only when a hold starts or steps, not at every button press
            volumeHold.key(e.getKeyCode(), e.getAction() == KeyEvent.ACTION_DOWN, e.getRepeatCount(), this::screenOn);
        } catch (Throwable t) { // never at the cost of the key itself
            try {
                android.util.Log.i(TAG, "held volume: couldn't watch it, " + t);
                if (volumeHold != null) volumeHold.stop();
            } catch (Throwable ignored) {}
            volumeHold = null;
        }
    }

    private VolumeHold makeVolumeHold() {
        final android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        final int music = android.media.AudioManager.STREAM_MUSIC;
        VolumeHold.Audio audio = new VolumeHold.Audio() {
            @Override public int volume() { return am.getStreamVolume(music); }
            @Override public int max() { return am.getStreamMaxVolume(music); }
            @Override public boolean fixed() { return am.isVolumeFixed(); }
            @Override public void step(int dir) {
                am.adjustStreamVolume(music, dir > 0 ? android.media.AudioManager.ADJUST_RAISE
                        : android.media.AudioManager.ADJUST_LOWER, android.media.AudioManager.FLAG_SHOW_UI);
            }
            @Override public void ended(String line) { android.util.Log.i(TAG, line); }
        };
        VolumeHold.Clock clock = new VolumeHold.Clock() {
            @Override public long now() { return SystemClock.uptimeMillis(); }
            @Override public void after(Runnable r, long ms) { main.postDelayed(r, ms); }
            @Override public void cancel(Runnable r) { main.removeCallbacks(r); }
        };
        return new VolumeHold(audio, clock, ViewConfiguration.getKeyRepeatTimeout(), ViewConfiguration.getKeyRepeatDelay());
    }

    // ------------------------------------------------------------------ remote buttons with a job (1.7.0)

    /** Settings asking which button to give a job: the next press is the answer, and no app sees that press. */
    interface KeyAsk { void pressed(int keyCode); }

    static volatile KeyAsk ask;
    /** What each key event gets: a press taken for {@link #ask}, a job, or nothing (see {@link Remap.Gate}). */
    private final Remap.Gate gate = new Remap.Gate();
    /**
     * Settings changes the list; a restore replaces every setting, also when the backup has no list at all. Then
     * Android names no key (a cleared file, from Android 11) or none of ours (before), but a restore always moves
     * the profile counter on, as does a profile switch.
     */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener remapChanged = (p, key) -> {
        if (key == null || Remap.P_MAP.equals(key) || Remap.P_HOLD_MAP.equals(key) || U.P_PROFILE_REV.equals(key)) loadRemap();
        if (key == null || U.P_NO_KEYS.equals(key)) askForKeys();
    };

    private void loadRemap() {
        try {
            android.content.SharedPreferences p = U.prefs(this);
            boolean shield = U.isShield();
            Remap.current = Remap.parse(p.getString(Remap.P_MAP, ""), shield);
            Remap.holdCurrent = Remap.parse(p.getString(Remap.P_HOLD_MAP, ""), shield);
        } catch (Throwable t) {
            Remap.current = java.util.Collections.emptyMap();
            Remap.holdCurrent = java.util.Collections.emptyMap();
        }
    }

    private int pendingHoldCode = -1;
    private boolean pendingHoldFired;
    private final Runnable pendingHoldRun = () -> {
        int c = pendingHoldCode;
        if (c < 0) return;
        pendingHoldFired = true;
        String hj = Remap.holdCurrent.get(c);
        if (hj != null) doJob(c, hj);
    };

    private boolean otherKey(KeyEvent e) {
        final int code = e.getKeyCode();
        final boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        final KeyAsk a = ask;
        final java.util.Map<Integer, String> map = Remap.current;
        final java.util.Map<Integer, String> holdMap = Remap.holdCurrent;
        if (a != null && down && e.getRepeatCount() == 0) {
            int verdict = gate.key(map, code, down, e.getRepeatCount(), true, this::screenOn);
            if (verdict == Remap.ANSWER) {
                ask = null;
                try { a.pressed(code); } catch (Throwable ignored) {}
            }
            return verdict != Remap.PASS;
        }
        String clickJob = map.get(code);
        String holdJob = holdMap.get(code);
        if (holdJob != null && screenOn()) {
            if (down && e.getRepeatCount() == 0) {
                main.removeCallbacks(pendingHoldRun);
                pendingHoldCode = code;
                pendingHoldFired = false;
                main.postDelayed(pendingHoldRun, 450L);
                return true;
            } else if (!down && pendingHoldCode == code) {
                main.removeCallbacks(pendingHoldRun);
                boolean fired = pendingHoldFired;
                pendingHoldCode = -1;
                pendingHoldFired = false;
                if (!fired && clickJob != null) doJob(code, clickJob);
                return true;
            }
            return true;
        }
        int verdict = gate.key(map, code, down, e.getRepeatCount(), false, this::screenOn);
        if (verdict == Remap.FIRE) {
            doJob(code, clickJob);
        }
        return verdict != Remap.PASS;
    }

    private void doJob(int code, String job) {
        try {
            String pkg = Remap.appOf(job);
            if (pkg != null) {
                if (!Apps.launchPackage(this, pkg)) {
                    // uninstalled, or turned off: say so, or the button just seems broken
                    android.widget.Toast.makeText(this, Tr.s(R.string.remote_app_cant_open,
                            Remap.buttonName(code, KeyEvent.keyCodeToString(code), U.isShield())), android.widget.Toast.LENGTH_LONG).show();
                }
            } else if (Remap.ALL_APPS.equals(job)) {
                openLumiere(true);
            } else if (Remap.HOME.equals(job)) {
                openLumiere();
            } else if (Remap.GUIDE.equals(job)) {
                // "Live TV" opens what Live TV on Home opens (1.7.0): the app chosen for it, else Lumiere's guide
                String app = Apps.liveTvApp(this);
                if (app == null || !Apps.launchPackage(this, app)) Apps.start(this, new Intent(this, GuideActivity.class));
            } else if (Remap.SETTINGS.equals(job)) {
                // the open one if there is one: pressed again, it never piles up a second Settings
                Apps.start(this, new Intent(this, SettingsActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP));
            } else if (Remap.RECENTS_RAM.equals(job)) {
                Apps.start(this, new Intent(this, RecentsActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP));
            } else if (Remap.SEARCH.equals(job)) {
                Apps.start(this, new Intent(this, HomeActivity.class).putExtra("open_search", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            } else if (Remap.AMBIENT.equals(job)) {
                Apps.start(this, new Intent(this, HomeActivity.class).putExtra("open_ambient", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            } else if (Remap.SLEEP_NOW.equals(job)) {
                Sleep.now(this, null);
            } else if (Remap.CLEAR_RAM.equals(job)) {
                U.IO.execute(() -> {
                    long kb = MemStats.freeUp(getApplicationContext());
                    main.post(() -> android.widget.Toast.makeText(getApplicationContext(),
                            kb >= 1024 ? Tr.s(R.string.rec_freed, MemStats.mb(kb)) : Tr.s(R.string.rec_cleared),
                            android.widget.Toast.LENGTH_SHORT).show());
                });
            } else if (Remap.MUTE.equals(job)) {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_TOGGLE_MUTE, android.media.AudioManager.FLAG_SHOW_UI);
            } else if (Remap.PLAY_PAUSE.equals(job)) {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) {
                    am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                    am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                }
            } else if (Remap.MEDIA_NEXT.equals(job)) {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) {
                    am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT));
                    am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_NEXT));
                }
            } else if (Remap.WIFI_SETTINGS.equals(job)) {
                Apps.start(this, new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else if (Remap.TV_SETTINGS.equals(job)) {
                Apps.start(this, new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else if (Remap.CONTROL_CENTER.equals(job)) {
                Apps.start(this, new Intent(this, HomeActivity.class).putExtra("open_control_center", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            } // Remap.NOTHING: the press is swallowed, that's all
        } catch (Throwable ignored) {
            // never take the service down over a button
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        if (e.getPackageName() == null || e.getClassName() == null) return;
        String pkg = e.getPackageName().toString(), cls = e.getClassName().toString();

        if (netflixKeyAt != 0) {
            int after = Remap.afterNetflixButton(pkg, SystemClock.uptimeMillis() - netflixKeyAt, netflixJob, netflixJobDone,
                    bounces, quietNetflix());
            if (after == Remap.AFTER_JOB) { // Netflix came up anyway: the button's job, over it, once
                netflixJobDone = true;
                if (Remap.NOTHING.equals(netflixJob)) bounceBack(appAtPress, clsAtPress);
                else doJob(KeyEvent.KEYCODE_BUTTON_12, netflixJob);
                return;
            }
            if (after == Remap.AFTER_BACK) {
                bounces++;
                bounceBack(appAtPress, clsAtPress);
                return;
            }
        }
        final long now = SystemClock.uptimeMillis();
        fireHome.window(pkg, now);
        if (FireHome.LAUNCHER.equals(pkg) && isStockHomeScreen(pkg, cls)) {
            String leave = SafeActivity.class.getName().equals(lastCls) ? "crash" : fireHome.leave(homeUp, lastApp, now);
            android.util.Log.i(TAG, "Amazon's home came up: " + (leave == null ? "Lumiere goes over it" : "left alone, " + leave));
            if (homeUp || "crash".equals(leave)) return;
            lastApp = pkg;
            lastCls = cls;
            if (leave == null) openLumiere();
            return;
        }
        if (isActivity(pkg, cls)) {
            if (!pkg.equals(getPackageName()) && !pkg.equals(FireHome.LAUNCHER)) FireHome.offItsWay();
            lastApp = pkg;
            lastCls = cls;
        }
        if (isStockHomeScreen(pkg, cls)) openLumiere();
    }

    @Override public void onInterrupt() {}

    /**
     * One press: Lumiere. Two quick presses: recent apps (without flashing Lumiere first). Hold: All apps.
     */
    private void onHomeKey(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() != 0) return;
            main.removeCallbacks(pendingHome);
            main.removeCallbacks(onHomeHeld);
            homeHeld = false;
            if (homeWaitingSecond) {
                homeWaitingSecond = false;
                homeIsSecond = true;
            } else {
                homeIsSecond = false;
                main.postDelayed(onHomeHeld, ViewConfiguration.getLongPressTimeout());
            }
            return;
        }
        if (e.getAction() != KeyEvent.ACTION_UP) return;
        main.removeCallbacks(onHomeHeld);
        if (e.isCanceled() || homeHeld) {
            homeWaitingSecond = false;
            homeIsSecond = false;
        } else if (homeIsSecond) {
            homeIsSecond = false;
            homeWaitingSecond = false; // a third quick press starts over
            if (!performGlobalAction(GLOBAL_ACTION_RECENTS)) openLumiere(false);
        } else {
            homeWaitingSecond = true;
            main.postDelayed(pendingHome, DOUBLE_PRESS_MS);
        }
    }

    private boolean screenOn() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            return pm == null || pm.isInteractive();
        } catch (Throwable t) {
            return true;
        }
    }

    private boolean askOnWake() {
        try {
            return U.prefs(this).getBoolean(U.P_PROFILE_WAKE, false) && Profiles.isMultiProfile(this);
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean quietNetflix() {
        return U.prefs(this).getBoolean(U.P_QUIET_NETFLIX, true);
    }

    /** Only the stock home screen itself, not its other screens such as its app list. */
    static boolean isStockHomeScreen(String pkg, String cls) {
        for (String[] home : STOCK_HOME_SCREENS) {
            if (pkg.equals(home[0]) && cls.endsWith(home[1])) return true;
        }
        return false;
    }

    private boolean isActivity(String pkg, String cls) {
        try {
            getPackageManager().getActivityInfo(new ComponentName(pkg, cls), 0);
            return true;
        } catch (Throwable notAnActivity) { // dialogs, keyboards and other windows
            return false;
        }
    }

    /** Brings back the app that was in front, as it was (like picking it on a launcher). */
    private void bounceBack(String pkg, String cls) {
        android.util.Log.i(TAG, "netflix button: back to " + pkg);
        if (pkg != null && pkg.equals(getPackageName()) && SettingsActivity.class.getName().equals(cls)) {
            try { // Lumiere's own Settings, as it was (Press the button waits there for an answer)
                startActivity(new Intent(this, SettingsActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
                return;
            } catch (Throwable t) {
                // Home, below
            }
        }
        if (pkg == null || pkg.equals(PLAY_STORE) || pkg.equals(Remap.NETFLIX_APP) || pkg.equals(getPackageName())) { openLumiere(); return; }
        try {
            PackageManager pm = getPackageManager();
            Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (i == null) i = pm.getLaunchIntentForPackage(pkg);
            if (i == null) { performGlobalAction(GLOBAL_ACTION_BACK); return; }
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        } catch (Throwable t) {
            openLumiere();
        }
    }

    private void openLumiere() {
        openLumiere(false);
    }

    private void openLumiere(boolean allApps) {
        openLumiere(allApps, false);
    }

    /** Brings Home to the front; with allApps, opens All apps on top of it; with wakePicker, asks who's watching. */
    private void openLumiere(boolean allApps, boolean wakePicker) {
        try {
            // The HOME intent with our package, not an explicit class: only then does Android reuse the real
            // home-screen task. An explicit start opens a second, ordinary copy of Home next to it.
            Intent i = HomeActivity.homeIntent(this).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if (allApps) i.putExtra(HomeActivity.EXTRA_ALL_APPS, true);
            if (wakePicker) i.putExtra(HomeActivity.EXTRA_WAKE_PICKER, true);
            startActivity(i);
        } catch (Throwable ignored) {
            // If this fails the stock home screen simply stays; never take the service down with it.
            FireHome.offItsWay();
        }
    }
}
