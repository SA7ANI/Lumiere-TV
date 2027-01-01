package com.lumiere.tv;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Account sign-in and encrypted token storage for connected services (e.g. Nuvio Connect).
 * Tokens stay in {@code noBackupFilesDir} encrypted with a per-TV AndroidKeyStore AES-GCM key.
 */
final class SignIn {
    private static final int MOST = 8 << 20;

    private SignIn() {}

    static final class Answer {
        final int code;
        final String body;
        long rest;
        int left = -1;

        Answer(int code, String body) {
            this.code = code;
            this.body = body;
        }

        IOException bad() { return new IOException(); }

        JSONArray list() throws IOException {
            try {
                return new JSONArray(body);
            } catch (JSONException e) {
                throw new IOException();
            }
        }

        JSONObject object() throws IOException {
            try {
                return new JSONObject(body);
            } catch (JSONException e) {
                throw new IOException();
            }
        }
    }

    static Answer send(String url, String body, String... headers) throws IOException {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(url).openConnection();
            con.setInstanceFollowRedirects(false);
            con.setConnectTimeout(8000);
            con.setReadTimeout(12000);
            con.setRequestProperty("User-Agent", "LumiereTV/1.6 (Android TV)");
            for (int i = 0; i < headers.length; i += 2) {
                if (headers[i + 1] != null) con.setRequestProperty(headers[i], headers[i + 1]);
            }
            if (body != null) {
                con.setRequestMethod("POST");
                con.setDoOutput(true);
                try (OutputStream out = con.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = con.getResponseCode();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = code >= 400 ? con.getErrorStream() : con.getInputStream()) {
                byte[] buf = new byte[8192];
                for (int n; in != null && (n = in.read(buf)) > 0; ) {
                    b.write(buf, 0, n);
                    if (b.size() > MOST) throw new IOException();
                }
            }
            Answer a = new Answer(code, b.toString("UTF-8"));
            a.rest = rest(code, con.getHeaderField("Retry-After"), con.getHeaderFieldDate("Retry-After", 0) - System.currentTimeMillis());
            a.left = con.getHeaderFieldInt("X-RateLimit-Remaining", -1);
            return a;
        } catch (IOException | RuntimeException e) {
            throw new IOException();
        } finally {
            if (con != null) con.disconnect();
        }
    }

    static long rest(int code, String said, long until) {
        if (code != 429 && (code != 503 || said == null)) return 0;
        long ms = said != null && said.trim().matches("\\d{1,9}") ? Long.parseLong(said.trim()) * 1000 : until > 0 ? until : 60_000;
        return Math.max(1000, Math.min(ms, 24 * 60 * 60_000));
    }

    private static AtomicFile file(Context c, String name) {
        return new AtomicFile(new File(c.getNoBackupFilesDir(), name));
    }

    static JSONObject read(Context c, String name) throws Exception {
        return new JSONObject(new String(open(name, file(c, name).readFully()), StandardCharsets.UTF_8));
    }

    static void write(Context c, String name, JSONObject o) throws Exception {
        AtomicFile f = file(c, name);
        FileOutputStream out = null;
        try {
            byte[] shut = shut(name, o.toString().getBytes(StandardCharsets.UTF_8));
            out = f.startWrite();
            out.write(shut);
            f.finishWrite(out);
        } catch (Exception e) {
            if (out != null) f.failWrite(out);
            throw e;
        }
    }

    static void delete(Context c, String name) {
        file(c, name).delete();
        try { keys().deleteEntry(name); } catch (Exception ignored) {}
    }

    private static KeyStore keys() throws Exception {
        KeyStore k = KeyStore.getInstance("AndroidKeyStore");
        k.load(null);
        return k;
    }

    private static byte[] shut(String name, byte[] text) throws Exception {
        Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
        try {
            x.init(Cipher.ENCRYPT_MODE, key(name));
        } catch (Exception e) {
            keys().deleteEntry(name);
            x.init(Cipher.ENCRYPT_MODE, key(name));
        }
        byte[] iv = x.getIV(), body = x.doFinal(text), all = Arrays.copyOf(iv, iv.length + body.length);
        if (iv.length != 12) throw new IOException();
        System.arraycopy(body, 0, all, iv.length, body.length);
        return all;
    }

    private static byte[] open(String name, byte[] all) throws Exception {
        Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
        x.init(Cipher.DECRYPT_MODE, keys().getKey(name, null), new GCMParameterSpec(128, all, 0, 12));
        return x.doFinal(all, 12, all.length - 12);
    }

    private static SecretKey key(String name) throws Exception {
        Key k = keys().getKey(name, null);
        if (k instanceof SecretKey) return (SecretKey) k;
        KeyGenerator g = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
}
