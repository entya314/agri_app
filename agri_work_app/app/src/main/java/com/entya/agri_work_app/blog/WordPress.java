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
        request("/users/me", null, null).getLong("id");
    }

    @Override
    public JSONObject read(long id) throws Exception {
        return request("/posts/" + id + "?context=edit", null, null);
    }

    @Override
    public JSONObject post(long id, JSONObject body) throws Exception {
        return request("/posts" + (id == 0 ? "" : "/" + id) + "?context=edit", body, null);
    }

    @Override
    public JSONObject upload(Block b) throws Exception {
        return upload(Photos.file(context, b.content));
    }

    JSONObject upload(File image) throws Exception {
        File file = Photos.fit(context, image, MAX_UPLOAD);
        try {
            return request("/media", null, file);
        } finally {
            if (file != image) file.delete();
        }
    }

    // The slug of an upload comes from its file name. The envelope wraps the list in an object.
    boolean uploaded(File image) throws Exception {
        String slug = image.getName().replaceFirst("\\.[^.]+$", "");
        return request("/media?_envelope=1&_fields=id&slug=" + slug, null, null)
                        .getJSONArray("body")
                        .length()
                > 0;
    }

    @Override
    public boolean hasMedia(long id) throws Exception {
        try {
            request("/media/" + id + "?_fields=id", null, null);
            return true;
        } catch (Publisher.Gone deleted) {
            return false;
        }
    }

    @Override
    public long category(String name) throws Exception {
        String query = "?_envelope=1&_fields=id,name&per_page=100&search=";
        JSONArray found =
                request("/categories" + query + URLEncoder.encode(name, "UTF-8"), null, null)
                        .getJSONArray("body");
        for (int i = 0; i < found.length(); i++) {
            JSONObject category = found.getJSONObject(i);
            if (name.equals(category.getString("name"))) return category.getLong("id");
        }
        try {
            return request("/categories", new JSONObject().put("name", name), null).getLong("id");
        } catch (Publisher.Stop rejected) {
            // Authors may choose a category but not create one.
            throw new Publisher.Stop("WordPressの管理画面でカテゴリー「" + name + "」を追加してください");
        }
    }

    private JSONObject request(String path, JSONObject body, File file) throws Exception {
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
                    conn.setRequestProperty("Content-Type", "image/jpeg");
                    conn.setRequestProperty(
                            "Content-Disposition",
                            "attachment; filename=\"" + file.getName() + "\"");
                    conn.setFixedLengthStreamingMode(file.length());
                    try (InputStream in = new FileInputStream(file);
                            OutputStream out = conn.getOutputStream()) {
                        transfer(in, out);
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
                if (code == 404 && invalidId(conn)) throw new Publisher.Gone();
                throw new Publisher.Stop("WordPress エラー " + code + "。URLと権限を確認してください");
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

    // A wrong site URL also answers 404, but without this error code.
    private static boolean invalidId(HttpsURLConnection conn) throws IOException {
        try (InputStream in = conn.getErrorStream();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (in == null) return false;
            transfer(in, out);
            return "rest_post_invalid_id"
                    .equals(new JSONObject(out.toString("UTF-8")).optString("code"));
        } catch (JSONException e) {
            return false;
        }
    }

    private static void transfer(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[16384];
        int n;
        while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
    }
}
