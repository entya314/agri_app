package com.entya.agri_work_app.blog;

import static com.entya.agri_work_app.data.Journal.duration;

import com.entya.agri_work_app.data.DiaryDb;
import com.entya.agri_work_app.data.Journal.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class Publisher {
    public interface Api {
        JSONObject read(long id) throws Exception;

        JSONObject post(long id, JSONObject body) throws Exception;

        JSONObject upload(Block image) throws Exception;

        boolean hasMedia(long id) throws Exception;

        long category(String name) throws Exception;
    }

    public static final String CONFLICT = "WordPress側に変更があります。上書きを停止しました";
    public static final String TRASHED = "WordPress側で記事がゴミ箱に入っています";
    public static final String DELETED = "WordPress側で記事が削除されています";
    public static final String CATEGORY = "作業日誌";

    public static class Stop extends Exception {
        final String code; // error code from WordPress, if any

        public Stop(String reason) {
            this(reason, "");
        }

        Stop(String reason, String code) {
            super(reason);
            this.code = code;
        }
    }

    // WordPress no longer has the requested article or image.
    public static final class Gone extends Stop {
        public Gone() {
            super(DELETED);
        }
    }

    private final DiaryDb db;
    private final Api api;
    private final String site;

    public Publisher(DiaryDb db, Api api, String site) {
        this.db = db;
        this.api = api;
        this.site = site;
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    public static String content(Day day) {
        StringBuilder html = new StringBuilder();
        for (Work w : day.completed()) {
            html.append("<!-- wp:heading -->\n<h2 class=\"wp-block-heading\">")
                    .append(escape(w.heading()))
                    .append("</h2>\n<!-- /wp:heading -->\n\n");
            paragraph(html, android.text.TextUtils.join("<br>", w.times()));
            for (Block b : w.blocks) {
                if (!b.visible || b.content.trim().isEmpty()) continue;
                if (b.image) {
                    html.append("<!-- wp:image {\"id\":")
                            .append(b.media)
                            .append(",\"sizeSlug\":\"large\",\"linkDestination\":\"none\"} -->\n")
                            .append("<figure class=\"wp-block-image size-large\"><img src=\"")
                            .append(escape(b.url))
                            .append("\" alt=\"\" class=\"wp-image-")
                            .append(b.media)
                            .append("\"/></figure>\n<!-- /wp:image -->\n\n");
                } else {
                    paragraph(html, escape(b.content).replace("\r", "").replace("\n", "<br>"));
                }
            }
        }
        paragraph(html, "<strong>総作業時間：" + duration(day.minutes()) + "</strong>");
        return html.toString().trim();
    }

    private static void paragraph(StringBuilder html, String content) {
        html.append("<!-- wp:paragraph -->\n<p>")
                .append(content)
                .append("</p>\n<!-- /wp:paragraph -->\n\n");
    }

    // Compare raw editor fields as WordPress timestamps only have second precision.
    private static String version(JSONObject post) throws Exception {
        return hash(
                post.getString("modified_gmt"),
                post.getJSONObject("title").getString("raw"),
                post.getJSONObject("content").getString("raw"),
                post.optLong("featured_media"));
    }

    private static String hash(Object... fields) throws Exception {
        byte[] data =
                android.text.TextUtils.join("\n", fields).getBytes(StandardCharsets.UTF_8);
        return android.util.Base64.encodeToString(
                MessageDigest.getInstance("SHA-256").digest(data), android.util.Base64.NO_WRAP);
    }

    private static String label(String status) {
        switch (status) {
            case "private":
                return "非公開";
            case "pending":
                return "レビュー待ち";
            case "future":
                return "予約投稿";
            default:
                return status;
        }
    }

    private void checkRemote(Day d, boolean overwrite) throws Exception {
        if (d.post == 0) return;
        JSONObject remote = api.read(d.post);
        String status = remote.getString("status");
        boolean live = "publish".equals(status);
        if ("trash".equals(status)) throw new Stop(TRASHED);
        if (!live && !"draft".equals(status))
            throw new Stop("WordPress側で「" + label(status) + "」になっています。管理画面で下書きか公開に戻してください");
        String version = version(remote);
        if (d.published == live && d.version.equals(version)) return;
        // Our own last update may have arrived even though its response was lost.
        boolean ours =
                d.sent.equals(
                        hash(
                                status,
                                remote.getJSONObject("title").getString("raw"),
                                remote.getJSONObject("content").getString("raw"),
                                remote.optLong("featured_media")));
        if (!ours && !overwrite) throw new Stop(CONFLICT);
        d.published = live;
        d.version = version;
        d.link = remote.optString("link", d.link);
        db.remote(d);
    }

    public void send(Day d, boolean publish) throws Exception {
        send(d, publish, false);
    }

    // Replaces edits made in WordPress, but never changes whether the article is public.
    public void overwrite(Day d) throws Exception {
        send(d, false, true);
    }

    // Starts a new draft, but only while the old article is still in the trash or deleted.
    public void recreate(Day d) throws Exception {
        checkSite(d);
        if (d.post != 0) {
            try {
                if (!"trash".equals(api.read(d.post).getString("status")))
                    throw new Stop("WordPress側に記事が戻っています。もう一度保存してください");
            } catch (Gone expected) {
                // Nothing is left to replace.
            }
            d.post = 0;
            d.published = false;
            d.version = d.sent = d.link = "";
            db.remote(d);
        }
        send(d, false);
    }

    private void checkSite(Day d) throws Stop {
        if (!d.site.isEmpty() && !site.equals(d.site)) throw new Stop("連携先が以前と異なります");
    }

    private void send(Day d, boolean publish, boolean overwrite) throws Exception {
        if (d.completed().isEmpty()) throw new Stop("完了した作業がありません");
        checkSite(d);
        if (d.creating) throw new Stop("作成結果が不明です。WordPressを確認してください");
        checkRemote(d, overwrite);
        if (overwrite) publish = d.published;
        long category = d.post == 0 ? api.category(CATEGORY) : 0;
        boolean uploaded = false;
        for (Block b : d.photos()) {
            // Images may have been deleted together with the article that is being recreated.
            if (b.media != 0 && site.equals(b.site) && (d.post != 0 || api.hasMedia(b.media)))
                continue;
            if (db.read(d.date).revision != d.revision) throw new Stop("変更あり");
            JSONObject result = api.upload(b);
            b.url = result.getString("source_url");
            b.media = result.getLong("id");
            b.site = site;
            db.media(b);
            uploaded = true;
        }
        Block cover = d.featured();
        JSONObject body =
                new JSONObject()
                        .put("title", d.headline())
                        .put("content", content(d))
                        .put("featured_media", cover == null ? 0 : cover.media)
                        .put("status", publish ? "publish" : "draft");
        if (uploaded) checkRemote(d, false);
        if (d.published && !publish) throw new Stop("公開済みです。更新には確認が必要です");
        if (db.read(d.date).revision != d.revision) throw new Stop("変更あり");
        if (d.post == 0) {
            // Never blindly repeat a create after a lost response.
            d.creating = true;
            d.site = site;
            // Only a new article gets the category, so later changes in WordPress are kept.
            body.put("categories", new JSONArray().put(category));
        }
        d.sent =
                hash(
                        body.getString("status"),
                        body.getString("title"),
                        body.getString("content"),
                        body.getLong("featured_media"));
        db.remote(d);
        JSONObject response;
        try {
            response = api.post(d.post, body);
        } catch (Stop rejected) {
            d.creating = false;
            db.remote(d);
            throw rejected;
        }
        d.post = response.getLong("id");
        d.creating = false;
        d.published = "publish".equals(response.getString("status"));
        d.link = response.optString("link", "");
        db.remote(d);
        d.version = version(response);
        db.remote(d);
        if (publish != d.published) throw new Stop("WordPressで公開状態を確認してください");
        db.status(d, d.published ? "公開済み" : "下書き保存済み");
    }
}
