package com.entya.agri_work_app.blog;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class Account {
    public final String site, user;
    final String password;
    private static final String KEY = "farm.wp.v1";

    public Account(String site, String user, String password) {
        URI url = URI.create(site.trim());
        if (!"https".equalsIgnoreCase(url.getScheme())
                || url.getHost() == null
                || url.getUserInfo() != null
                || url.getQuery() != null
                || url.getFragment() != null
                || user.trim().isEmpty()
                || user.contains(":")
                || password.trim().isEmpty()) throw new IllegalArgumentException();
        this.site = url.toASCIIString().replaceAll("/+$", "");
        this.user = user.trim();
        this.password = password.replace(" ", "");
    }

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("wordpress", Context.MODE_PRIVATE);
    }

    public static boolean configured(Context c) {
        return prefs(c).contains("token");
    }

    public static boolean automatic(Context c) {
        return prefs(c).getBoolean("auto", true);
    }

    public static int size(Context c) {
        return prefs(c).getInt("size", 1600);
    }

    private static synchronized SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY)) return (SecretKey) ks.getKey(KEY, null);
        KeyGenerator gen = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        gen.init(
                new KeyGenParameterSpec.Builder(
                                KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build());
        return gen.generateKey();
    }

    public void save(Context c) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        cipher.updateAAD((site + "\n" + user).getBytes(StandardCharsets.UTF_8));
        byte[] secret = cipher.doFinal(password.getBytes(StandardCharsets.UTF_8));
        if (!prefs(c).edit()
                .putString("site", site)
                .putString("user", user)
                .putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                .putString("token", Base64.encodeToString(secret, Base64.NO_WRAP))
                .commit()) throw new GeneralSecurityException();
    }

    public static Account load(Context c) throws Exception {
        SharedPreferences p = prefs(c);
        String site = p.getString("site", ""), user = p.getString("user", "");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(
                Cipher.DECRYPT_MODE,
                key(),
                new GCMParameterSpec(128, Base64.decode(p.getString("iv", ""), 0)));
        cipher.updateAAD((site + "\n" + user).getBytes(StandardCharsets.UTF_8));
        return new Account(
                site,
                user,
                new String(
                        cipher.doFinal(Base64.decode(p.getString("token", ""), 0)),
                        StandardCharsets.UTF_8));
    }
}
