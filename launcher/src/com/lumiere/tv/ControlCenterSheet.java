package com.lumiere.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/**
 * tvOS-style Control Center drawer: interactive Now Playing card (artwork, transport controls,
 * and open source app) plus 2-column Liquid Glass quick tiles for RAM, Cache, Sleep timer,
 * Ambient mode, Evening mode, Wi-Fi, Bluetooth, and TV Settings.
 */
final class ControlCenterSheet {
    interface Host {
        void openSleepMenu();
        void enterAmbient();
        void toggleEvening();
        void onControlCenterClosed();
    }

    private final Activity act;
    private final FrameLayout root;
    private final Host host;
    private FrameLayout scrim, sheet;
    private View returnFocus;
    private boolean open;

    private TextView npTitle, npSub, npAppBtn, npPlayBtn, ramSub, eveningSub, sleepSub;
    private ImageView npArt;
    private String activePkg;

    ControlCenterSheet(Activity act, FrameLayout root, Host host) {
        this.act = act;
        this.root = root;
        this.host = host;
    }

    boolean isOpen() { return open; }

    void show() {
        if (open) return;
        returnFocus = act.getCurrentFocus();
        open = true;

        scrim = new FrameLayout(act);
        scrim.setBackgroundColor(0x66060910);
        scrim.setAlpha(0f);
        scrim.setOnClickListener(v -> hide());

        sheet = new FrameLayout(act);
        sheet.setBackground(Finish.panel(sheet, V.dpf(26), V.shape(0xE8101622, 26, 0x33FFFFFF)));
        sheet.setElevation(V.dpf(20));

        ScrollView scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);

        LinearLayout col = U.col(act);
        col.setPadding(V.dp(22), V.dp(22), V.dp(22), V.dp(22));
        col.setClipChildren(false);
        col.setClipToPadding(false);

        // Header
        LinearLayout hdr = U.row(act);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = V.text(act, Tr.s(R.string.cc_title), 20, 800, V.TEXT);
        hdr.addView(title, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        TextView prof = V.text(act, Profiles.active(act).name, 11.5f, 600, U.alpha(V.TEXT, 0.72f));
        prof.setPadding(V.dp(10), V.dp(4), V.dp(10), V.dp(4));
        prof.setBackground(V.shape(0x1EFFFFFF, 12, 0x26FFFFFF));
        hdr.addView(prof);
        col.addView(hdr, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        // Interactive Now Playing Card
        LinearLayout npCard = U.col(act);
        npCard.setPadding(V.dp(14), V.dp(14), V.dp(14), V.dp(14));
        npCard.setBackground(Finish.dock(npCard, V.dpf(18), V.shape(0x1AFFFFFF, 18, 0x2AFFFFFF)));

        LinearLayout npTop = U.row(act);
        npTop.setGravity(Gravity.CENTER_VERTICAL);
        npArt = V.image(act, ImageView.ScaleType.CENTER_CROP);
        V.round(npArt, 12);
        npArt.setBackground(V.shape(0x22FFFFFF, 12, 0));
        npTop.addView(npArt, new LinearLayout.LayoutParams(V.dp(54), V.dp(54)));

        LinearLayout npInfo = U.col(act);
        npTitle = V.text(act, Tr.s(R.string.cc_nothing_playing), 13.5f, 700, V.TEXT);
        npTitle.setMaxLines(1);
        npTitle.setEllipsize(TextUtils.TruncateAt.END);
        npSub = V.text(act, Tr.s(R.string.cc_media_idle), 11, 500, U.alpha(V.TEXT, 0.68f));
        npSub.setMaxLines(1);
        npSub.setEllipsize(TextUtils.TruncateAt.END);
        npInfo.addView(npTitle);
        LinearLayout.LayoutParams nsp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        nsp.topMargin = V.dp(2);
        npInfo.addView(npSub, nsp);
        LinearLayout.LayoutParams nip = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
        nip.leftMargin = V.dp(12);
        npTop.addView(npInfo, nip);
        npCard.addView(npTop, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        LinearLayout npBtns = U.row(act);
        npBtns.setGravity(Gravity.CENTER_VERTICAL);
        View prevBtn = mediaBtn("\u23ee", () -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        TextView playTv = mediaBtn("\u23ef", () -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        npPlayBtn = playTv;
        View nextBtn = mediaBtn("\u23ed", () -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT));
        npAppBtn = mediaBtn(Tr.s(R.string.rec_open), () -> {
            if (!TextUtils.isEmpty(activePkg)) {
                hide();
                Apps.launchPackage(act, activePkg);
            }
        });
        npBtns.addView(prevBtn, new LinearLayout.LayoutParams(0, V.dp(36), 1f));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, V.dp(36), 1f);
        pLp.leftMargin = V.dp(8);
        npBtns.addView(playTv, pLp);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(0, V.dp(36), 1f);
        nLp.leftMargin = V.dp(8);
        npBtns.addView(nextBtn, nLp);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(0, V.dp(36), 1.4f);
        aLp.leftMargin = V.dp(8);
        npBtns.addView(npAppBtn, aLp);
        LinearLayout.LayoutParams nbp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        nbp.topMargin = V.dp(12);
        npCard.addView(npBtns, nbp);

        LinearLayout.LayoutParams ncp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        ncp.topMargin = V.dp(14);
        col.addView(npCard, ncp);

        // 2-Column Quick Tiles
        LinearLayout row1 = twoColRow();
        final TextView[] ramOut = new TextView[1];
        View recentsTile = tile(Tr.s(R.string.rec_title), ramSummary(), ramOut, () -> {
            hide();
            act.startActivity(new Intent(act, RecentsActivity.class));
        });
        ramSub = ramOut[0];
        View boostTile = tile(Tr.s(R.string.cc_boost), Tr.s(R.string.cc_boost_sub), null, this::quickBoost);
        addPair(col, row1, recentsTile, boostTile);

        LinearLayout row2 = twoColRow();
        final TextView[] sleepOut = new TextView[1];
        View sleepTile = tile(Tr.s(R.string.hm_sleep_timer), sleepSummary(), sleepOut, () -> {
            hide();
            host.openSleepMenu();
        });
        sleepSub = sleepOut[0];
        View ambientTile = tile(Tr.s(R.string.remote_job_ambient), Tr.s(R.string.cc_ambient_sub), null, () -> {
            hide();
            host.enterAmbient();
        });
        addPair(col, row2, sleepTile, ambientTile);

        LinearLayout row3 = twoColRow();
        final TextView[] eveOut = new TextView[1];
        View eveningTile = tile(Tr.s(R.string.set_layout_evening), eveningSummary(), eveOut, () -> {
            host.toggleEvening();
            if (eveningSub != null) eveningSub.setText(eveningSummary());
        });
        eveningSub = eveOut[0];
        View wifiTile = tile(Tr.s(R.string.hm_quick_wifi), Tr.s(R.string.cc_settings_sub), null, () -> {
            hide();
            Apps.start(act, new Intent(Settings.ACTION_WIFI_SETTINGS));
        });
        addPair(col, row3, eveningTile, wifiTile);

        LinearLayout row4 = twoColRow();
        View btTile = tile(Tr.s(R.string.cc_bluetooth), Tr.s(R.string.cc_settings_sub), null, () -> {
            hide();
            Apps.start(act, new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        });
        View tvTile = tile(Tr.s(R.string.remote_job_tv_settings), Tr.s(R.string.cc_settings_sub), null, () -> {
            hide();
            Apps.start(act, new Intent(Settings.ACTION_SETTINGS));
        });
        addPair(col, row4, btTile, tvTile);

        scroll.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
        sheet.addView(scroll, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(V.dp(400), U.MATCH, Gravity.END);
        sp.setMargins(0, V.dp(22), V.dp(24), V.dp(22));
        scrim.addView(sheet, sp);
        root.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        refreshNowPlaying();
        sheet.setTranslationX(V.dpf(60));
        scrim.animate().alpha(1f).setDuration(200).start();
        sheet.animate().translationX(0f).setDuration(220).setInterpolator(new DecelerateInterpolator()).start();
        recentsTile.post(recentsTile::requestFocus);
    }

    boolean handleBack() {
        if (!open) return false;
        hide();
        return true;
    }

    void hide() {
        if (!open) return;
        open = false;
        final FrameLayout s = scrim;
        scrim = null;
        sheet = null;
        if (s != null) {
            s.animate().alpha(0f).setDuration(160).withEndAction(() -> root.removeView(s)).start();
        }
        if (returnFocus != null) returnFocus.post(returnFocus::requestFocus);
        host.onControlCenterClosed();
    }

    private LinearLayout twoColRow() {
        LinearLayout r = U.row(act);
        r.setClipChildren(false);
        r.setClipToPadding(false);
        return r;
    }

    private void addPair(LinearLayout col, LinearLayout row, View a, View b) {
        row.addView(a, new LinearLayout.LayoutParams(0, V.dp(74), 1f));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, V.dp(74), 1f);
        bp.leftMargin = V.dp(10);
        row.addView(b, bp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        rp.topMargin = V.dp(10);
        col.addView(row, rp);
    }

    private TextView mediaBtn(String label, Runnable onClick) {
        TextView b = V.text(act, label, 12.5f, 700, V.TEXT);
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        b.setBackground(V.shape(0x20FFFFFF, 12, 0x26FFFFFF));
        b.setOnFocusChangeListener((v, has) -> {
            b.setBackground(V.shape(has ? 0x38FFFFFF : 0x20FFFFFF, 12, has ? 0x78FFFFFF : 0x26FFFFFF));
            b.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f).setDuration(V.FOCUS_MS).start();
        });
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    private View tile(String title, String sub, TextView[] subOut, Runnable onClick) {
        LinearLayout t = U.col(act);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setPadding(V.dp(14), V.dp(10), V.dp(14), V.dp(10));
        t.setBackground(V.shape(0x18FFFFFF, 16, 0x28FFFFFF));
        TextView tv = V.text(act, title, 13, 700, V.TEXT);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        TextView sv = V.text(act, sub, 11, 500, U.alpha(V.TEXT, 0.72f));
        sv.setMaxLines(1);
        sv.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(tv);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        sp.topMargin = V.dp(3);
        t.addView(sv, sp);
        if (subOut != null) subOut[0] = sv;
        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(V.shape(has ? 0x30FFFFFF : 0x18FFFFFF, 16, has ? 0x78FFFFFF : 0x28FFFFFF));
            t.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(V.FOCUS_MS).start();
        });
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    private void refreshNowPlaying() {
        activePkg = null;
        if (!NowPlaying.allowed(act)) {
            npTitle.setText(Tr.s(R.string.cc_nothing_playing));
            npSub.setText(Tr.s(R.string.cc_media_idle));
            npAppBtn.setAlpha(0.45f);
            return;
        }
        try {
            MediaSessionManager msm = (MediaSessionManager) act.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm == null) return;
            List<MediaController> list = msm.getActiveSessions(NowPlaying.listener(act));
            if (list == null || list.isEmpty()) return;
            MediaController pick = null;
            for (MediaController mc : list) {
                PlaybackState ps = mc.getPlaybackState();
                if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) { pick = mc; break; }
            }
            if (pick == null) pick = list.get(0);
            activePkg = pick.getPackageName();
            MediaMetadata md = pick.getMetadata();
            String title = md != null ? md.getString(MediaMetadata.METADATA_KEY_TITLE) : null;
            String artist = md != null ? md.getString(MediaMetadata.METADATA_KEY_ARTIST) : null;
            Bitmap art = md != null ? md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) : null;
            if (art == null && md != null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (!TextUtils.isEmpty(title)) npTitle.setText(title);
            if (!TextUtils.isEmpty(artist)) npSub.setText(artist);
            else if (!TextUtils.isEmpty(activePkg)) npSub.setText(U.playerLabel(act, activePkg));
            if (art != null) npArt.setImageBitmap(art);
            PlaybackState ps = pick.getPlaybackState();
            boolean playing = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
            npPlayBtn.setText(playing ? "\u23f8" : "\u25b6");
            npAppBtn.setAlpha(1f);
        } catch (Throwable ignored) {}
    }

    private void sendMediaKey(int keyCode) {
        try {
            AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
            }
            U.MAIN.postDelayed(this::refreshNowPlaying, 180L);
        } catch (Throwable ignored) {}
    }

    private String ramSummary() {
        ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return "--";
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        long total = Math.max(1L, mi.totalMem >> 20);
        long avail = Math.max(0L, mi.availMem >> 20);
        int pct = Math.round((total - avail) * 100f / total);
        return pct + "% · " + (avail >= 1024 ? String.format(Locale.US, "%.1f GB", avail / 1024f) : avail + " MB") + " free";
    }

    private String sleepSummary() {
        long at = U.prefs(act).getLong("sleep_at_ms", 0L);
        return at > System.currentTimeMillis() ? Tr.s(R.string.on) : Tr.s(R.string.off);
    }

    private String eveningSummary() {
        SharedPreferences p = U.prefs(act);
        return p.getBoolean("evening", true) ? Tr.s(R.string.on) : Tr.s(R.string.off);
    }

    private void quickBoost() {
        U.IO.execute(() -> {
            long freedKb = MemStats.freeUp(act.getApplicationContext());
            MemStats.trimCaches(act.getApplicationContext());
            U.MAIN.post(() -> {
                if (act.isFinishing() || act.isDestroyed()) return;
                if (ramSub != null) ramSub.setText(ramSummary());
                String msg = freedKb >= 1024 ? Tr.s(R.string.rec_freed, MemStats.mb(freedKb)) : Tr.s(R.string.rec_cleared);
                Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
            });
        });
    }
}
