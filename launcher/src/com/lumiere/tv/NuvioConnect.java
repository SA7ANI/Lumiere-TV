package com.lumiere.tv;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Nuvio Connect coordinator: phone QR sign-in to {@link NuvioAccount}, per-profile linking, and manual/background sync.
 */
final class NuvioConnect {
    private static final String PREF_PLACE_PREFIX = "nuvio_connect_place_";
    private static final String PREF_NAME_PREFIX = "nuvio_connect_name_";
    static final String PREF_CACHE_PREFIX = "nuvio_connect_cache_";
    private static final long REST_MS = 5 * 60_000L;
    static final long REST = REST_MS;
    static final java.util.concurrent.ExecutorService ONE = Tracker.ONE;
    private static final long DAYS_90 = 90L * 24 * 60 * 60 * 1000;
    private static final java.util.Map<String, Long> LAST_LOOK = new java.util.concurrent.ConcurrentHashMap<>();

    static android.content.SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("nuvio_connect_sync", Context.MODE_PRIVATE);
    }

    static int linkedPlace(Context c, String person) {
        return U.prefs(c).getInt(PREF_PLACE_PREFIX + person, 0);
    }

    private NuvioConnect() {}

    static String statusLabel(Context c) {
        NuvioAccount.Pass p = NuvioAccount.pass(c);
        if (p == null || !p.works()) return "Not connected";
        String id = Profiles.activeId(c);
        String name = U.prefs(c).getString(PREF_NAME_PREFIX + id, "");
        if (!name.isEmpty()) return p.email + " \u00b7 " + name;
        return p.email.isEmpty() ? "Connected" : p.email;
    }

    static int linkedPlace(Context c) {
        return U.prefs(c).getInt(PREF_PLACE_PREFIX + Profiles.activeId(c), 0);
    }

    static void setLinked(Context c, NuvioAccount.Person person) {
        String id = Profiles.activeId(c);
        LAST_LOOK.remove(id);
        if (person == null) {
            OneList.stop(c, id);
            U.prefs(c).edit().remove(PREF_PLACE_PREFIX + id).remove(PREF_NAME_PREFIX + id).remove(PREF_CACHE_PREFIX + id).apply();
        } else {
            int was = linkedPlace(c, id);
            if (was != person.place) OneList.stop(c, id);
            U.prefs(c).edit().putInt(PREF_PLACE_PREFIX + id, person.place).putString(PREF_NAME_PREFIX + id, person.name).apply();
        }
        U.MAIN.post(HomeActivity::continueChanged);
    }

    static void openMenu(final Activity act, final GlassMenu menu, final Runnable onChanged) {
        final NuvioAccount.Pass p = NuvioAccount.pass(act);
        if (p == null || !p.works()) {
            startQrSignIn(act, onChanged);
            return;
        }
        final String me = Profiles.activeId(act);
        final int place = linkedPlace(act);
        String linkedName = U.prefs(act).getString(PREF_NAME_PREFIX + me, "");
        String linkLbl = place > 0 && !linkedName.isEmpty()
                ? "Linked Nuvio profile: " + linkedName
                : "Link Nuvio profile";
        List<String> opts = new ArrayList<>();
        opts.add(linkLbl);
        if (place > 0) {
            opts.add(OneList.on(act, me) ? "Turn off Nuvio Watchlist sync" : "Sync Watchlist with Nuvio");
        }
        opts.add("Check Nuvio watch progress");
        opts.add("Sign out of Nuvio");
        menu.show("Nuvio Connect", p.email, opts.toArray(new String[0]), -1, which -> {
            int idx = 0;
            if (which == idx++) {
                pickProfile(act, menu, onChanged);
                return;
            }
            if (place > 0 && which == idx++) {
                if (OneList.on(act, me)) {
                    OneList.stop(act, me);
                    HomeActivity.savedChanged();
                    Say.show(act, "Nuvio Watchlist sync turned off", Toast.LENGTH_SHORT);
                } else {
                    OneList.start(act, me);
                    OneList.look(act.getApplicationContext(), true);
                    Say.show(act, "Syncing Watchlist with Nuvio\u2026", Toast.LENGTH_SHORT);
                }
                if (onChanged != null) onChanged.run();
                return;
            }
            if (which == idx++) {
                checkProgress(act);
            } else if (which == idx) {
                OneList.stop(act, me);
                NuvioAccount.keep(act, null);
                setLinked(act, null);
                HomeActivity.savedChanged();
                Say.show(act, "Signed out of Nuvio", Toast.LENGTH_SHORT);
                if (onChanged != null) onChanged.run();
            }
        });
    }

    private static void pickProfile(final Activity act, final GlassMenu menu, final Runnable onChanged) {
        Say.show(act, "Loading Nuvio profiles\u2026", Toast.LENGTH_SHORT);
        U.IO.execute(() -> {
            try {
                final List<NuvioAccount.Person> people = NuvioAccount.people(act);
                U.MAIN.post(() -> {
                    if (act.isFinishing() || act.isDestroyed()) return;
                    List<NuvioAccount.Person> usable = new ArrayList<>();
                    List<String> labels = new ArrayList<>();
                    for (NuvioAccount.Person pr : people) {
                        if (pr.pin) continue;
                        usable.add(pr);
                        labels.add(pr.name.isEmpty() ? ("Profile " + pr.place) : pr.name);
                    }
                    if (usable.isEmpty()) {
                        Say.show(act, "No PIN-free Nuvio profiles found", Toast.LENGTH_SHORT);
                        return;
                    }
                    menu.show("Link Nuvio profile", "Choose which Nuvio profile syncs with this TV profile",
                            labels.toArray(new String[0]), -1, idx -> {
                                NuvioAccount.Person chosen = usable.get(idx);
                                setLinked(act, chosen);
                                Say.show(act, "Linked to " + labels.get(idx), Toast.LENGTH_SHORT);
                                if (onChanged != null) onChanged.run();
                            });
                });
            } catch (Exception e) {
                U.MAIN.post(() -> Say.show(act, "Couldn't load Nuvio profiles", Toast.LENGTH_SHORT));
            }
        });
    }

    private static void checkProgress(final Activity act) {
        final int place = linkedPlace(act);
        if (place <= 0) {
            Say.show(act, "Link a Nuvio profile first", Toast.LENGTH_SHORT);
            return;
        }
        U.IO.execute(() -> {
            try {
                List<NuvioAccount.Entry> entries = NuvioAccount.progress(act, place, 0L);
                U.prefs(act).edit().putString(PREF_CACHE_PREFIX + Profiles.activeId(act), Tracker.encodeEntries(entries)).apply();
                int active = 0;
                for (NuvioAccount.Entry e : entries) if (!e.done) active++;
                final int count = active;
                U.MAIN.post(() -> Say.show(act,
                        "Nuvio Connect: " + count + " active item(s) in Nuvio", Toast.LENGTH_SHORT));
            } catch (Exception e) {
                U.MAIN.post(() -> Say.show(act, "Nuvio sync check failed", Toast.LENGTH_SHORT));
            }
        });
    }

    static void into(Context c, Nuvio.Result r) {
        if (c == null || r == null) return;
        final String me = Profiles.activeId(c);
        if (Tracker.of(c, me) != null) return;
        final int place = linkedPlace(c);
        if (place <= 0) return;
        NuvioAccount.Pass pass = NuvioAccount.pass(c);
        if (pass == null || !pass.works()) return;
        OneList.look(c.getApplicationContext(), false);

        long now = android.os.SystemClock.elapsedRealtime();
        Long last = LAST_LOOK.get(me);
        if (last == null || now - last >= REST_MS) {
            LAST_LOOK.put(me, now);
            final Context app = c.getApplicationContext();
            final String prevCache = U.prefs(app).getString(PREF_CACHE_PREFIX + me, "");
            Tracker.ONE.execute(() -> {
                try {
                    List<NuvioAccount.Entry> fresh = NuvioAccount.progress(app, place, 0L);
                    String encoded = Tracker.encodeEntries(fresh);
                    U.prefs(app).edit().putString(PREF_CACHE_PREFIX + me, encoded).apply();
                    if (!encoded.equals(prevCache)) U.MAIN.post(HomeActivity::continueChanged);
                } catch (Exception ignored) {}
            });
        }

        List<NuvioAccount.Entry> entries = Tracker.newestByTitle(
                Tracker.decodeEntries(U.prefs(c).getString(PREF_CACHE_PREFIX + me, null)));
        if (entries.isEmpty()) return;
        long cutoff = System.currentTimeMillis() - DAYS_90;
        List<Nuvio.Item> synced = new ArrayList<>();
        for (NuvioAccount.Entry e : entries) {
            if (synced.size() >= 20) break;
            if (e.at < cutoff || e.done) continue;
            Nuvio.Item it = Tracker.toItem(c, e);
            if (it != null) synced.add(it);
        }
        if (synced.isEmpty()) return;
        java.util.Set<String> seen = new java.util.HashSet<>();
        List<Nuvio.Item> merged = new ArrayList<>(synced);
        for (Nuvio.Item it : synced) seen.add(it.key());
        for (Nuvio.Item it : r.continueWatching) {
            if (seen.add(it.key())) merged.add(it);
        }
        r.continueWatching.clear();
        r.continueWatching.addAll(merged);
    }

    static void startQrSignIn(final Activity act, final Runnable onChanged) {
        final String ip = PhoneSetup.localIpv4();
        if (ip == null) {
            Say.show(act, "Connect TV to Wi-Fi or Ethernet first", Toast.LENGTH_SHORT);
            return;
        }
        final Context app = act.getApplicationContext();
        final ServerSocket[] ssRef = new ServerSocket[1];
        final boolean[] alive = {true};
        final Dialog dlg = new Dialog(act, android.R.style.Theme_Translucent_NoTitleBar);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(0xB805080F));

        byte[] rnd = new byte[4];
        new SecureRandom().nextBytes(rnd);
        StringBuilder tb = new StringBuilder(8);
        for (byte b : rnd) tb.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
        final String token = tb.toString();

        try {
            ServerSocket ss;
            try { ss = new ServerSocket(8769); } catch (Throwable busy) { ss = new ServerSocket(0); }
            ssRef[0] = ss;
            final String url = "http://" + ip + ":" + ss.getLocalPort() + "/" + token;

            LinearLayout card = U.col(act);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(V.dp(26), V.dp(22), V.dp(26), V.dp(20));
            V.round(card, 22f);
            card.setBackground(Finish.panel(card, U.f(22f),
                    new Glass.Panel(card, 22f, 0xE6101420, 240)));

            TextView ey = V.caps(act, "NUVIO CONNECT", 9.5f, V.accent());
            ey.setLetterSpacing(0.22f);
            card.addView(ey);

            TextView title = V.text(act, "Sign in with your phone", 18f, 800, V.TEXT);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
            tp.topMargin = V.dp(4);
            card.addView(title, tp);

            TextView sub = V.text(act, "Scan the QR code on the same Wi-Fi to sign in to Nuvio.\nYour password is sent only to Nuvio and never saved.", 10.5f, 400, U.alpha(V.TEXT, 0.72f));
            sub.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(V.dp(340), U.WRAP);
            sp.topMargin = V.dp(6);
            card.addView(sub, sp);

            Bitmap qrBmp = QrCode.toBitmap(url, V.dp(170));
            ImageView qrView = new ImageView(act);
            qrView.setImageBitmap(qrBmp);
            qrView.setBackground(V.shape(0xFFFFFFFF, 14, 0));
            qrView.setPadding(V.dp(8), V.dp(8), V.dp(8), V.dp(8));
            LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(V.dp(180), V.dp(180));
            qp.topMargin = V.dp(14);
            card.addView(qrView, qp);

            TextView urlTv = V.text(act, url, 9f, 500, U.alpha(V.TEXT, 0.55f));
            LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
            up.topMargin = V.dp(8);
            card.addView(urlTv, up);

            TextView cancel = V.text(act, Tr.s(R.string.cancel), 11.5f, 700, V.TEXT);
            cancel.setGravity(Gravity.CENTER);
            cancel.setFocusable(true);
            cancel.setFocusableInTouchMode(true);
            V.round(cancel, 18f);
            cancel.setBackground(Finish.onPicture(cancel, V.dpf(18), true, V.cinemaSurface(true, 18)));
            cancel.setOnClickListener(v -> dlg.dismiss());
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(V.dp(140), V.dp(36));
            cp.topMargin = V.dp(14);
            card.addView(cancel, cp);

            FrameLayout root = new FrameLayout(act);
            root.addView(card, new FrameLayout.LayoutParams(U.WRAP, U.WRAP, Gravity.CENTER));
            dlg.setContentView(root);
            dlg.setOnDismissListener(d -> {
                alive[0] = false;
                try { if (ssRef[0] != null) ssRef[0].close(); } catch (Throwable ignored) {}
            });
            dlg.show();
            cancel.post(cancel::requestFocus);

            Thread srv = new Thread(() -> {
                while (alive[0]) {
                    try {
                        final Socket sock = ssRef[0].accept();
                        U.IO.execute(() -> handleReq(app, act, dlg, ssRef[0], alive, token, sock, onChanged));
                    } catch (Throwable ignored) {
                        break;
                    }
                }
            }, "lumiere-nuvio-signin");
            srv.setDaemon(true);
            srv.start();
        } catch (Throwable t) {
            Say.show(act, "Could not start QR sign-in", Toast.LENGTH_SHORT);
        }
    }

    private static void handleReq(Context app, Activity act, Dialog dlg, ServerSocket ss, boolean[] alive,
                                  String token, Socket sock, Runnable onChanged) {
        try (Socket s = sock) {
            s.setSoTimeout(10000);
            BufferedInputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();
            ByteArrayOutputStream hb = new ByteArrayOutputStream();
            int prev = 0, cur, len = 0;
            while ((cur = in.read()) != -1 && hb.size() < 8192) {
                hb.write(cur);
                if (prev == '\r' && cur == '\n') {
                    String str = hb.toString("UTF-8");
                    if (str.endsWith("\r\n\r\n")) break;
                }
                prev = cur;
            }
            String head = hb.toString("UTF-8");
            String[] lines = head.split("\r\n");
            if (lines.length == 0) return;
            String[] req = lines[0].split(" ");
            if (req.length < 2) return;
            String method = req[0], path = req[1];
            for (String l : lines) {
                if (l.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
                    try { len = Integer.parseInt(l.substring(15).trim()); } catch (Throwable ignored) {}
                }
            }
            String prefix = "/" + token;
            if (!path.startsWith(prefix)) {
                sendResp(out, 404, "text/plain", "Not found");
                return;
            }
            String sub = path.substring(prefix.length());
            if ("GET".equals(method) && (sub.isEmpty() || "/".equals(sub))) {
                sendResp(out, 200, "text/html; charset=utf-8", htmlForm(prefix));
                return;
            }
            if ("POST".equals(method) && "/signin".equals(sub)) {
                if (len <= 0 || len > 16384) {
                    sendResp(out, 400, "application/json", "{\"error\":\"Invalid request\"}");
                    return;
                }
                byte[] buf = new byte[len];
                int got = 0;
                while (got < len) {
                    int n = in.read(buf, got, len - got);
                    if (n <= 0) break;
                    got += n;
                }
                JSONObject j = new JSONObject(new String(buf, 0, got, StandardCharsets.UTF_8));
                String email = j.optString("email", "").trim();
                String pass = j.optString("password", "");
                if (email.isEmpty() || pass.isEmpty()) {
                    sendResp(out, 400, "application/json", "{\"error\":\"Enter email and password\"}");
                    return;
                }
                try {
                    NuvioAccount.Pass p = NuvioAccount.signIn(email, pass);
                    NuvioAccount.keep(app, p);
                    try {
                        List<NuvioAccount.Person> people = NuvioAccount.people(p);
                        List<NuvioAccount.Person> free = new ArrayList<>();
                        for (NuvioAccount.Person pr : people) if (!pr.pin) free.add(pr);
                        if (free.size() == 1) setLinked(app, free.get(0));
                    } catch (Throwable ignored) {}
                    sendResp(out, 200, "application/json", "{\"ok\":true}");
                    alive[0] = false;
                    try { ss.close(); } catch (Throwable ignored) {}
                    U.MAIN.post(() -> {
                        if (dlg.isShowing()) dlg.dismiss();
                        Say.show(act, "Connected to Nuvio", Toast.LENGTH_SHORT);
                        if (onChanged != null) onChanged.run();
                    });
                } catch (NuvioAccount.Refused r) {
                    sendResp(out, 401, "application/json", "{\"error\":\"Wrong email or password\"}");
                } catch (Throwable t) {
                    sendResp(out, 502, "application/json", "{\"error\":\"Could not reach Nuvio\"}");
                }
                return;
            }
            sendResp(out, 404, "text/plain", "Not found");
        } catch (Throwable ignored) {}
    }

    private static void sendResp(OutputStream out, int code, String ct, String body) throws Exception {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        String hdr = "HTTP/1.1 " + code + " OK\r\nContent-Type: " + ct
                + "\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n";
        out.write(hdr.getBytes(StandardCharsets.US_ASCII));
        out.write(b);
        out.flush();
    }

    private static String htmlForm(String prefix) {
        return "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>Lumiere · Nuvio Connect</title><style>"
                + "body{margin:0;background:#0b0e16;color:#f4f5f8;font-family:-apple-system,system-ui,sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;padding:20px;box-sizing:border-box}"
                + ".card{width:100%;max-width:360px;background:rgba(255,255,255,.06);border:1px solid rgba(255,255,255,.14);border-radius:20px;padding:24px}"
                + "h2{margin:0 0 6px;font-size:20px}p{margin:0 0 18px;font-size:13px;color:rgba(255,255,255,.68)}"
                + "input{width:100%;box-sizing:border-box;padding:12px 14px;margin-bottom:12px;border-radius:12px;border:1px solid rgba(255,255,255,.18);background:rgba(0,0,0,.35);color:#fff;font-size:15px}"
                + "button{width:100%;padding:13px;border:0;border-radius:12px;background:#ffa45c;color:#111;font-weight:700;font-size:15px;cursor:pointer}"
                + "#msg{margin-top:12px;font-size:13px;color:#ff8080;min-height:18px}"
                + "</style></head><body><div class='card'><h2>Nuvio Connect</h2>"
                + "<p>Sign in with your Nuvio account to link it to Lumiere TV.</p>"
                + "<input id='e' type='email' placeholder='Email' autocomplete='email'>"
                + "<input id='p' type='password' placeholder='Password' autocomplete='current-password'>"
                + "<button onclick='go()'>Sign in to Nuvio</button><div id='msg'></div></div>"
                + "<script>async function go(){var m=document.getElementById('msg');m.textContent='Signing in...';"
                + "var r=await fetch('" + prefix + "/signin',{method:'POST',headers:{'Content-Type':'application/json'},"
                + "body:JSON.stringify({email:e.value,password:p.value})});var j=await r.json();"
                + "if(j.ok){m.style.color='#34d399';m.textContent='Signed in! Look at your TV.';}else{m.style.color='#ff8080';m.textContent=j.error||'Failed';}}</script>"
                + "</body></html>";
    }
}
