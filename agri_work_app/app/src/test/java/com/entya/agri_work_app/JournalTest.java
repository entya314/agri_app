package com.entya.agri_work_app;

import static com.entya.agri_work_app.data.Journal.timeError;
import static com.entya.agri_work_app.data.Journal.today;

import static org.junit.Assert.*;

import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.entya.agri_work_app.activity.HistoryActivity;
import com.entya.agri_work_app.activity.MainActivity;
import com.entya.agri_work_app.activity.PreviewActivity;
import com.entya.agri_work_app.activity.SettingsActivity;
import com.entya.agri_work_app.blog.Account;
import com.entya.agri_work_app.blog.Publisher;
import com.entya.agri_work_app.data.DiaryDb;
import com.entya.agri_work_app.data.Journal.*;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.io.StringWriter;
import java.util.Collections;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class JournalTest {
    private DiaryDb db;
    private static final String DAY = "2026-06-15";
    private static final String SITE = "https://example.test";

    @Before
    public void prepare() {
        db = DiaryDb.get(RuntimeEnvironment.getApplication());
        db.getWritableDatabase().delete("works", null, null);
        db.getWritableDatabase().delete("days", null, null);
    }

    private Block block(String text, boolean image, boolean visible) {
        Block b = new Block();
        b.content = text;
        b.visible = visible;
        b.image = image;
        return b;
    }

    private Work create(int start, String name, boolean done) {
        Work w = new Work();
        w.name = name;
        w.start = start;
        w.end = done ? start + 10 : -1;
        w.done = done;
        db.save(DAY, DAY, w, 0);
        return w;
    }

    @Test
    public void orderEditAndCsv() throws Exception {
        Work w = create(620, "草刈り", true);
        w.blocks.add(block("x,\"y\"\nz", false, true));
        w.blocks.add(block("2.jpg", true, true));
        db.save(DAY, DAY, w, 0);
        Collections.swap(w.blocks, 0, 1);
        db.save(DAY, DAY, w, 0);
        create(500, "収穫", true);
        assertEquals("収穫", db.read(DAY).works.get(0).name);
        assertEquals("2.jpg", db.read(DAY).works.get(1).blocks.get(0).content);
        StringWriter out = new StringWriter();
        db.csv(out);
        assertTrue(out.toString().contains("\"x,\"\"y\"\"\nz\""));
        w.start = 150;
        db.save(DAY, "2026-06-14", w, w.blocks.remove(0).id);
        assertEquals(1, db.read(DAY).works.size());
        assertEquals(150, db.read("2026-06-14").works.get(0).start);
        assertEquals(1, db.read("2026-06-14").works.get(0).blocks.size());
    }

    static class Fake implements Publisher.Api {
        JSONObject remote;
        int creates, updates, uploads;
        boolean timeout, mediaDeleted;
        JSONObject body;

        @Override
        public boolean hasMedia(long id) {
            return !mediaDeleted;
        }

        @Override
        public JSONObject read(long id) throws Exception {
            assertEquals(43, id);
            if (remote == null) throw new Publisher.Gone();
            return remote;
        }

        @Override
        public long category(String name) {
            assertEquals("作業日誌", name);
            return 8;
        }

        @Override
        public JSONObject post(long id, JSONObject body) throws Exception {
            this.body = body;
            if (id == 0) creates++;
            else {
                assertEquals(43, id);
                updates++;
            }
            remote =
                    new JSONObject()
                            .put("id", 43)
                            .put("status", body.getString("status"))
                            .put("title", new JSONObject().put("raw", body.getString("title")))
                            .put("content", new JSONObject().put("raw", body.getString("content")))
                            .put("modified_gmt", "2026-06-15T00:00:0" + updates)
                            .put("featured_media", body.getLong("featured_media"));
            if (timeout) throw new IOException();
            return remote;
        }

        @Override
        public JSONObject upload(Block b) throws Exception {
            assertTrue(b.visible);
            uploads++;
            return new JSONObject().put("id", 57).put("source_url", SITE + "/a.jpg");
        }
    }

    @Test
    public void oneArticleExclusionsAndManualPublish() throws Exception {
        Work w = create(400, "畑 <A>", true);
        w.blocks.add(block("1 & 2", false, true));
        w.blocks.add(block("secret", false, false));
        w.blocks.add(block("local.jpg", true, false));
        w.blocks.add(block("photo.jpg", true, true));
        db.save(DAY, DAY, w, 0);
        create(900, "未完了", false);
        Fake api = new Fake();
        Publisher publisher = new Publisher(db, api, SITE);
        publisher.send(db.read(DAY), false);
        String html = api.remote.getJSONObject("content").getString("raw");
        assertTrue(html.contains("畑 &lt;A&gt;"));
        assertTrue(html.contains("1 &amp; 2"));
        assertFalse(html.contains("secret"));
        assertFalse(html.contains("未完了"));
        assertTrue(html.indexOf("wp:paragraph") < html.indexOf("wp:image"));
        assertEquals(57, api.remote.getLong("featured_media"));
        create(600, "追肥", true);
        publisher.send(db.read(DAY), false);
        assertTrue(api.remote.toString().contains("追肥"));
        assertEquals("draft", api.remote.getString("status"));
        publisher.send(db.read(DAY), true);
        assertTrue(db.read(DAY).published);
        assertThrows(Publisher.Stop.class, () -> publisher.send(db.read(DAY), false));
        assertEquals(1, api.creates);
        assertEquals(2, api.updates);
        assertEquals(1, api.uploads);
    }

    @Test
    public void refusesExternalEditAndWrongSite() throws Exception {
        create(20, "作業", true);
        Fake api = new Fake();
        Publisher publisher = new Publisher(db, api, SITE);
        publisher.send(db.read(DAY), false);
        api.remote.getJSONObject("title").put("raw", "edited");
        assertThrows(Publisher.Stop.class, () -> publisher.send(db.read(DAY), false));
        assertThrows(
                Publisher.Stop.class,
                () -> new Publisher(db, api, SITE + "/other").send(db.read(DAY), false));
        assertEquals(0, api.updates);
        assertThrows(
                IllegalArgumentException.class, () -> new Account("http://example.test", "u", "p"));
    }

    @Test
    public void overwriteReplacesExternalEditAndKeepsItPublic() throws Exception {
        create(20, "作業", true);
        Fake api = new Fake();
        Publisher publisher = new Publisher(db, api, SITE);
        publisher.send(db.read(DAY), false);
        api.remote.getJSONObject("title").put("raw", "edited");
        publisher.overwrite(db.read(DAY));
        assertEquals("draft", api.remote.getString("status"));
        assertEquals(
                db.read(DAY).headline(), api.remote.getJSONObject("title").getString("raw"));
        // Published and edited in WordPress while the app still knows a draft.
        api.remote.put("status", "publish").getJSONObject("content").put("raw", "edited");
        Publisher.Stop stop =
                assertThrows(Publisher.Stop.class, () -> publisher.send(db.read(DAY), false));
        assertEquals(Publisher.CONFLICT, stop.getMessage());
        publisher.overwrite(db.read(DAY));
        assertEquals("publish", api.remote.getString("status"));
        assertNotEquals("edited", api.remote.getJSONObject("content").getString("raw"));
        assertTrue(db.read(DAY).published);
        publisher.send(db.read(DAY), true);
        api.remote.put("status", "trash");
        assertThrows(Publisher.Stop.class, () -> publisher.overwrite(db.read(DAY)));
        assertEquals("trash", api.remote.getString("status"));
        assertEquals(1, api.creates);
        assertEquals(3, api.updates);
    }

    @Test
    public void lostUpdateResponseIsNotAnExternalEdit() throws Exception {
        create(20, "作業", true);
        Fake api = new Fake();
        Publisher publisher = new Publisher(db, api, SITE);
        publisher.send(db.read(DAY), false);
        create(100, "追肥", true);
        api.timeout = true;
        assertThrows(IOException.class, () -> publisher.send(db.read(DAY), false));
        create(200, "収穫", true);
        api.timeout = false;
        publisher.send(db.read(DAY), false);
        assertTrue(api.remote.toString().contains("収穫"));
        api.timeout = true;
        assertThrows(IOException.class, () -> publisher.send(db.read(DAY), true));
        api.timeout = false;
        // The article is public now, so a draft save must not hide it again.
        assertThrows(Publisher.Stop.class, () -> publisher.send(db.read(DAY), false));
        assertEquals("publish", api.remote.getString("status"));
        assertTrue(db.read(DAY).published);
        api.timeout = true;
        assertThrows(IOException.class, () -> publisher.send(db.read(DAY), true));
        api.timeout = false;
        api.remote.getJSONObject("title").put("raw", "edited");
        assertThrows(Publisher.Stop.class, () -> publisher.send(db.read(DAY), true));
    }

    private String stopReason(org.junit.function.ThrowingRunnable action) {
        return assertThrows(Publisher.Stop.class, action).getMessage();
    }

    @Test
    public void trashedOrDeletedArticleCanBeRecreated() throws Exception {
        Work w = create(20, "作業", true);
        w.blocks.add(block("photo.jpg", true, true));
        db.save(DAY, DAY, w, 0);
        Fake api = new Fake();
        Publisher publisher = new Publisher(db, api, SITE);
        publisher.send(db.read(DAY), true);

        api.remote.put("status", "private");
        assertTrue(stopReason(() -> publisher.send(db.read(DAY), true)).contains("非公開"));
        assertThrows(Publisher.Stop.class, () -> publisher.recreate(db.read(DAY)));
        api.remote.put("status", "trash");
        assertEquals(Publisher.TRASHED, stopReason(() -> publisher.send(db.read(DAY), true)));
        assertThrows(
                Publisher.Stop.class,
                () -> new Publisher(db, api, SITE + "/other").recreate(db.read(DAY)));
        assertEquals(43, db.read(DAY).post);
        assertEquals(1, api.creates);

        publisher.recreate(db.read(DAY));
        assertEquals(2, api.creates);
        assertEquals(1, api.uploads);
        assertEquals("draft", api.remote.getString("status"));
        assertTrue(api.body.has("categories"));
        assertFalse(db.read(DAY).published);
        publisher.send(db.read(DAY), false);

        api.remote = null;
        api.mediaDeleted = true;
        assertEquals(Publisher.DELETED, stopReason(() -> publisher.send(db.read(DAY), false)));
        publisher.recreate(db.read(DAY));
        assertEquals(3, api.creates);
        assertEquals(2, api.uploads);
        assertEquals(43, db.read(DAY).post);
    }

    @Test
    public void onlyNewArticlesGetTheCategory() throws Exception {
        create(20, "作業", true);
        Fake api = new Fake();
        Publisher publisher = new Publisher(db, api, SITE);
        publisher.send(db.read(DAY), false);
        assertEquals("[8]", api.body.getJSONArray("categories").toString());
        publisher.send(db.read(DAY), true);
        assertFalse(api.body.has("categories"));
    }

    @Test
    public void repairButtonsAppearOnlyWhenNeeded() {
        android.content.Context c = RuntimeEnvironment.getApplication();
        create(20, "作業", true);
        Account.prefs(c).edit().putString("site", SITE).putString("token", "x").commit();
        try (var screen =
                Robolectric.buildActivity(
                                PreviewActivity.class,
                                new android.content.Intent().putExtra("day", DAY))
                        .setup()) {
            View button = find(screen.get().getWindow().getDecorView(), "WordPress側を上書き");
            assertEquals(View.GONE, button.getVisibility());
            db.status(db.read(DAY), Publisher.CONFLICT);
            screen.pause().resume();
            assertEquals(View.VISIBLE, button.getVisibility());
            button.performClick();
            assertNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog());
            View recreate = find(screen.get().getWindow().getDecorView(), "新しい記事として作り直す");
            assertEquals(View.GONE, recreate.getVisibility());
            for (String gone : new String[] {Publisher.TRASHED, Publisher.DELETED}) {
                db.status(db.read(DAY), gone);
                screen.pause().resume();
                assertEquals(View.VISIBLE, recreate.getVisibility());
                assertEquals(View.GONE, button.getVisibility());
            }
            db.article(DAY, "新しい題", 0);
            screen.pause().resume();
            assertEquals(View.GONE, button.getVisibility());
            assertEquals(View.GONE, recreate.getVisibility());
        } finally {
            Account.prefs(c).edit().clear().commit();
        }
    }

    @Test
    public void ambiguousCreationIsNotRepeated() {
        create(20, "作業", true);
        Fake api = new Fake();
        api.timeout = true;
        Publisher publisher = new Publisher(db, api, SITE);
        assertThrows(IOException.class, () -> publisher.send(db.read(DAY), false));
        assertThrows(Publisher.Stop.class, () -> publisher.send(db.read(DAY), false));
        assertEquals(1, api.creates);
    }

    private static TextView find(View v, String text) {
        if (v instanceof TextView
                && (text.contentEquals(((TextView) v).getText())
                        || text.equals(String.valueOf(((TextView) v).getHint()))))
            return (TextView) v;
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView view = find(group.getChildAt(i), text);
                if (view != null) return view;
            }
        }
        return null;
    }

    @Test
    public void recordReopenAndFinish() {
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            View root = screen.get().getWindow().getDecorView();
            ((EditText) find(root, "作業名を入力")).setText("収穫");
            ((EditText) find(root, "気づいたことを入力…")).setText("トマト");
            screen.recreate();
            root = screen.get().getWindow().getDecorView();
            assertNotNull(find(root, "トマト"));
            find(root, "作業完了").performClick();
            assertEquals(1, db.read(today()).completed().size());
            assertEquals("収穫", db.read(today()).headline().split("｜")[1]);
        }
        try (var history = Robolectric.buildActivity(HistoryActivity.class).setup();
                var settings = Robolectric.buildActivity(SettingsActivity.class).setup();
                var preview =
                        Robolectric.buildActivity(
                                        PreviewActivity.class,
                                        new android.content.Intent().putExtra("day", today()))
                                .setup()) {
            assertNotNull(find(preview.get().getWindow().getDecorView(), "トマト"));
            assertNotNull(find(history.get().getWindow().getDecorView(), "収穫"));
            assertNotNull(find(settings.get().getWindow().getDecorView(), "接続を確認して保存"));
        }
    }

    @Test
    public void correctedTimesSurviveMoreTypingAndRotation() {
        String date = today();
        Work w = new Work();
        w.name = "追肥";
        w.start = 430;
        w.end = 485;
        w.blocks.add(new Block());
        db.save(date, date, w, 0);
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            View root = screen.get().getWindow().getDecorView();
            ((EditText) find(root, "気づいたことを入力…")).setText("二回目");
            screen.recreate();
            root = screen.get().getWindow().getDecorView();
            find(root, "作業完了").performClick();
            Work saved = db.read(date).completed().get(0);
            assertEquals(430, saved.start);
            assertEquals(485, saved.end);
            assertEquals("二回目", saved.blocks.get(0).content);
        }
    }

    @Test
    public void staleDraftCannotSendOrReplaceNewerStatus() throws Exception {
        Work work = create(550, "作業", true);
        Day first = db.read(DAY);
        work.name = "修正";
        db.save(DAY, DAY, work, 0);
        db.status(first, "古い結果");
        assertEquals("変更あり", db.status(DAY));
        Fake api = new Fake();
        assertThrows(Publisher.Stop.class, () -> new Publisher(db, api, SITE).send(first, false));
        assertEquals(0, api.creates);
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    public void privatePhotoCopyRotatesAndDropsGps() throws Exception {
        android.content.Context c = RuntimeEnvironment.getApplication();
        java.io.File original = new java.io.File(c.getCacheDir(), "field.jpg");
        android.graphics.Bitmap b =
                android.graphics.Bitmap.createBitmap(
                        800, 400, android.graphics.Bitmap.Config.ARGB_8888);
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(original)) {
            assertTrue(b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, out));
        }
        androidx.exifinterface.media.ExifInterface exif =
                new androidx.exifinterface.media.ExifInterface(original);
        exif.setLatLong(35.0, 135.0);
        exif.setAttribute(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, "6");
        exif.saveAttributes();
        String name =
                com.entya.agri_work_app.ui.Photos.store(c, android.net.Uri.fromFile(original), 320);
        assertTrue(original.delete());
        java.io.File photo = com.entya.agri_work_app.ui.Photos.file(c, name);
        assertTrue(photo.exists());
        assertNull(new androidx.exifinterface.media.ExifInterface(photo).getLatLong());
        android.graphics.Bitmap image = android.graphics.BitmapFactory.decodeFile(photo.getPath());
        assertEquals(320, image.getHeight());
        assertEquals(160, image.getWidth());
    }

    @Test
    public void breaksReachArticleAndCsv() throws Exception {
        Work w = create(480, "草刈り", true);
        w.end = 1020;
        w.breaks.add(new Break(900, 915));
        w.breaks.add(new Break(720, 780));
        w.blocks.add(block("メモ", false, true));
        db.save(DAY, DAY, w, 0);
        create(1030, "片付け", true);
        create(1100, "未完了", false);
        Work saved = db.read(DAY).works.get(0);
        assertEquals("12:00〜13:00、15:00〜15:15", saved.rests());
        assertEquals(465, saved.minutes());
        String html = Publisher.content(db.read(DAY));
        assertTrue(
                html.contains(
                        "<p>開始時刻：08:00<br>終了時刻：17:00<br>休憩時刻：12:00〜13:00、15:00〜15:15"
                                + "<br>作業時間：7時間45分</p>"));
        assertTrue(html.contains("休憩時刻：なし<br>作業時間：10分"));
        assertTrue(html.contains("総作業時間：7時間55分"));
        StringWriter out = new StringWriter();
        db.csv(out);
        assertTrue(out.toString().contains("\"12:00〜13:00、15:00〜15:15\",\"465\""));
        saved.breaks.remove(0);
        db.save(DAY, DAY, saved, 0);
        assertEquals(1, db.read(DAY).works.get(0).breaks.size());
    }

    @Test
    public void rejectsImpossibleBreaks() {
        java.util.List<Break> rests = new java.util.ArrayList<>();
        rests.add(new Break(720, 780));
        assertNull(timeError(480, 1020, rests));
        assertNull(timeError(480, -1, rests));
        assertNull(timeError(720, 780, rests));
        assertNotNull(timeError(730, 1020, rests));
        assertNotNull(timeError(480, 770, rests));
        assertNotNull(timeError(480, 470, new java.util.ArrayList<>()));
        rests.add(new Break(770, 790));
        assertNotNull(timeError(480, 1020, rests));
        rests.set(1, new Break(800, 800));
        assertNotNull(timeError(480, 1020, rests));
    }

    @Test
    public void pastDayAsksForEndInsteadOfUsingNow() {
        create(0, "昨日の作業", false);
        try (var screen =
                Robolectric.buildActivity(
                                MainActivity.class,
                                new android.content.Intent().putExtra("day", DAY))
                        .setup()) {
            find(screen.get().getWindow().getDecorView(), "作業完了").performClick();
            assertTrue(db.read(DAY).completed().isEmpty());
            assertEquals(-1, db.read(DAY).works.get(0).end);
            assertNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog());
        }
    }

    @Test
    public void openOvernightMovesToTheNewDay() {
        java.util.TimeZone original = java.util.TimeZone.getDefault();
        // These zones are 26 hours apart, so switching always changes the date.
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("GMT-12:00"));
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            String before = today();
            screen.pause();
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("GMT+14:00"));
            assertNotEquals(before, today());
            screen.resume();
            ((EditText) find(screen.get().getWindow().getDecorView(), "作業名を入力")).setText("朝の作業");
            assertEquals(0, db.read(before).works.size());
            assertEquals(1, db.read(today()).works.size());
        } finally {
            java.util.TimeZone.setDefault(original);
        }
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    public void severalPhotosKeepOrderAndSkipBrokenOnes() throws Exception {
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = screen.get();
            var resolver = org.robolectric.Shadows.shadowOf(activity.getContentResolver());
            android.content.ClipData clip = null;
            for (int i = 1; i <= 3; i++) {
                android.net.Uri uri = android.net.Uri.parse("content://media/photo/" + i);
                java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                if (i != 2)
                    android.graphics.Bitmap.createBitmap(
                                    i * 100, 50, android.graphics.Bitmap.Config.ARGB_8888)
                            .compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, bytes);
                resolver.registerInputStream(
                        uri, new java.io.ByteArrayInputStream(bytes.toByteArray()));
                if (clip == null) clip = android.content.ClipData.newRawUri("", uri);
                else clip.addItem(new android.content.ClipData.Item(uri));
            }
            find(activity.getWindow().getDecorView(), "画像").performClick();
            var shadow = org.robolectric.Shadows.shadowOf(activity);
            android.content.Intent result = new android.content.Intent();
            result.setClipData(clip);
            shadow.receiveResult(
                    shadow.getNextStartedActivityForResult().intent,
                    android.app.Activity.RESULT_OK,
                    result);
            com.entya.agri_work_app.ui.Photos.IO.submit(() -> {}).get();
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
            java.util.List<Block> blocks = db.read(today()).works.get(0).blocks;
            assertEquals(3, blocks.size());
            int[] widths = {100, 300};
            for (int i = 0; i < 2; i++) {
                assertTrue(blocks.get(i).image);
                assertEquals(
                        widths[i],
                        android.graphics.BitmapFactory.decodeFile(
                                        com.entya.agri_work_app.ui.Photos.file(
                                                        activity, blocks.get(i).content)
                                                .getPath())
                                .getWidth());
            }
            assertFalse(blocks.get(2).image);
        }
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    public void uploadCopyFitsOneMegabyte() throws Exception {
        android.content.Context c = RuntimeEnvironment.getApplication();
        // Noise is the worst case for JPEG, so this needs lower quality and fewer pixels.
        int width = 2400, height = 1800;
        int[] pixels = new int[width * height];
        java.util.Random random = new java.util.Random(1);
        for (int i = 0; i < pixels.length; i++) pixels[i] = 0xff000000 | random.nextInt(0x1000000);
        java.io.File large = new java.io.File(c.getCacheDir(), "farm-large.jpg");
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(large)) {
            android.graphics.Bitmap.createBitmap(
                            pixels, width, height, android.graphics.Bitmap.Config.ARGB_8888)
                    .compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out);
        }
        long original = large.length();
        assertTrue(original > 1_000_000);
        java.io.File copy = com.entya.agri_work_app.ui.Photos.fit(c, large, 1_000_000);
        assertNotEquals(large, copy);
        assertEquals(large.getName(), copy.getName());
        assertTrue(copy.length() > 0 && copy.length() <= 1_000_000);
        assertEquals(original, large.length());
        android.graphics.Bitmap image = android.graphics.BitmapFactory.decodeFile(copy.getPath());
        assertEquals(4f / 3, (float) image.getWidth() / image.getHeight(), 0.01f);
        assertSame(copy, com.entya.agri_work_app.ui.Photos.fit(c, copy, 1_000_000));
    }
}
