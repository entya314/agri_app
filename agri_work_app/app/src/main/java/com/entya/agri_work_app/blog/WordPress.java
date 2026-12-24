package com.entya.agri_work_app.blog;

import android.content.Context;
import android.util.Base64;

import com.entya.agri_work_app.data.Journal.Block;
import com.entya.agri_work_app.ui.Photos;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import javax.net.ssl.HttpsURLConnection;

public final class WordPress implements Publisher.Api {
    // 1 MB by either definition.
    static final int MAX_UPLOAD = 1_000_000;
    private final Account account;
    private final Context context;

    public WordPress(Context context, Account account) {
        this.context = context.getApplicationContext();
        this.account = account;
    }

    public void verify() throws Exception {
        request("接続の確認", "/users/me", null, null).getLong("id");
    }

    @Override
    public JSONObject read(long id) throws Exception {
        return request("記事の確認", "/posts/" + id + "?context=edit", null, null);
    }

    @Override
    public JSONObject post(long id, JSONObject body) throws Exception {
        return request(
                id == 0 ? "記事の作成" : "記事の更新",
                "/posts" + (id == 0 ? "" : "/" + id) + "?context=edit",
                body,
                null);
    }

    @Override
    public JSONObject upload(Block b) throws Exception {
        return upload(Photos.file(context, b.content));
    }

    JSONObject upload(File image) throws Exception {
        File file = Photos.fit(context, image, MAX_UPLOAD);
        try {
            return request("写真の送信", "/media", null, file);
        } finally {
            if (file != image) file.delete();
        }
    }

    // The slug of an upload comes from its file name. The envelope wraps the list in an object.
    boolean uploaded(File image) throws Exception {
        String slug = image.getName().replaceFirst("\\.[^.]+$", "");
        String path = "/media?_envelope=1&_fields=id&slug=" + slug;
        return request("写真の確認", path, null, null).getJSONArray("body").length() > 0;
    }

    @Override
    public boolean hasMedia(long id) throws Exception {
        try {
            request("写真の確認", "/media/" + id + "?_fields=id", null, null);
            return true;
        } catch (Publisher.Gone deleted) {
            return false;
        }
    }

    @Override
    public long category(String name) throws Exception {
        String path =
                "/categories?_envelope=1&_fields=id,name&per_page=100&search="
                        + URLEncoder.encode(name, "UTF-8");
        JSONArray found = request("カテゴリーの確認", path, null, null).getJSONArray("body");
        for (int i = 0; i < found.length(); i++) {
            JSONObject category = found.getJSONObject(i);
            if (name.equals(category.getString("name"))) return category.getLong("id");
        }
        try {
            return request("カテゴリーの作成", "/categories", new JSONObject().put("name", name), null)
                    .getLong("id");
        } catch (Publisher.Stop rejected) {
            if (!rejected.code.equals("rest_cannot_create")) throw rejected;
            // Authors may choose a category but not create one.
            throw new Publisher.Stop("WordPressの管理画面でカテゴリー「" + name + "」を追加してください");
        }
    }

    private JSONObject request(String step, String path, JSONObject body, File file)
            throws Exception {
        HttpsURLConnection conn =
                (HttpsURLConnection)
                        new URL(account.site + "/wp-json/wp/v2" + path).openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(15000);
        // WordPress creates thumbnails before it answers an upload.
        conn.setReadTimeout(file != null ? 60000 : 30000);
        conn.setUseCaches(false);
        byte[] credentials =
                (account.user + ":" + account.password).getBytes(StandardCharsets.UTF_8);
        conn.setRequestProperty(
                "Authorization", "Basic " + Base64.encodeToString(credentials, Base64.NO_WRAP));
        conn.setRequestProperty("Accept", "application/json");
        try {
            if (file != null || body != null) {
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                if (file != null) {
                    // Server firewalls often refuse a bare image body, so send a normal form.
                    String boundary = "farm-" + UUID.randomUUID();
                    byte[] head =
                            ("--"
                                            + boundary
                                            + "\r\nContent-Disposition: form-data; name=\"file\";"
                                            + " filename=\""
                                            + file.getName()
                                            + "\"\r\nContent-Type: image/jpeg\r\n\r\n")
                                    .getBytes(StandardCharsets.UTF_8);
                    byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
                    conn.setRequestProperty(
                            "Content-Type", "multipart/form-data; boundary=" + boundary);
                    conn.setFixedLengthStreamingMode(head.length + file.length() + tail.length);
                    try (InputStream in = new FileInputStream(file);
                            OutputStream out = conn.getOutputStream()) {
                        out.write(head);
                        transfer(in, out);
                        out.write(tail);
                    }
                } else {
                    byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    conn.setFixedLengthStreamingMode(bytes.length);
                    try (OutputStream out = conn.getOutputStream()) {
                        out.write(bytes);
                    }
                }
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                if (code == 429 || code >= 500) throw new IOException();
                throw rejected(step, code, errorBody(conn));
            }
            try (InputStream in = conn.getInputStream();
                    ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                transfer(in, out);
                return new JSONObject(out.toString("UTF-8"));
            }
        } finally {
            conn.disconnect();
        }
    }

    private static String errorBody(HttpsURLConnection conn) throws IOException {
        try (InputStream in = conn.getErrorStream();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (in == null) return "";
            transfer(in, out);
            return out.toString("UTF-8");
        }
    }

    // WordPress explains a refusal in JSON. Anything else comes from the server in front of it.
    static Publisher.Stop rejected(String step, int status, String answer) {
        String code = "", message = "";
        try {
            JSONObject error = new JSONObject(answer);
            code = error.optString("code");
            message = error.optString("message").replaceAll("<[^>]*>", "").trim();
        } catch (JSONException ignored) {
            // The message below covers answers that are not from WordPress.
        }
        // A wrong site URL also answers 404, but without this error code.
        if (status == 404 && code.equals("rest_post_invalid_id")) return new Publisher.Gone();
        String failed = step + "に失敗しました（" + status + "）";
        if (!code.isEmpty()) {
            if (message.length() > 120) message = message.substring(0, 120) + "…";
            return new Publisher.Stop(failed + "\n" + message + "\n[" + code + "]", code);
        }
        return new Publisher.Stop(
                failed
                        + (status == 403
                                ? "\nサーバーのWAFやセキュリティ設定に止められた可能性があります"
                                : "\nサイトURLとサーバーの設定を確認してください"));
    }

    private static void transfer(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[16384];
        int n;
        while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
    }
}
