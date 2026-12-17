package com.entya.agri_work_app;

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
        boolean timeout;

        @Override
        public JSONObject read(long id) {
            assertEquals(43, id);
            return remote;
        }

        @Override
        public JSONObject post(long id, JSONObject body) throws Exception {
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
                            .put("modified_gmt", "2026-06-15T00:00:00")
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
}
