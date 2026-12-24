package com.entya.agri_work_app.data;

import static com.entya.agri_work_app.data.Journal.*;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;

public final class DiaryDb extends SQLiteOpenHelper {
    private static DiaryDb instance;

    public static synchronized DiaryDb get(Context context) {
        if (instance == null) instance = new DiaryDb(context.getApplicationContext());
        return instance;
    }

    DiaryDb(Context context) {
        super(context, "diary.db", null, 3);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE days(day TEXT PRIMARY KEY, title TEXT DEFAULT '', cover INTEGER"
                    + " DEFAULT 0, revision INTEGER DEFAULT 0, post INTEGER DEFAULT 0, site TEXT"
                    + " DEFAULT '', version TEXT DEFAULT '', published INTEGER DEFAULT 0, creating"
                    + " INTEGER DEFAULT 0, link TEXT DEFAULT '', status TEXT DEFAULT '', sent"
                    + " TEXT DEFAULT '')");
        db.execSQL(
                "CREATE TABLE works(id INTEGER PRIMARY KEY AUTOINCREMENT, day TEXT NOT NULL"
                    + " REFERENCES days(day), name TEXT, start INTEGER, end INTEGER, done"
                    + " INTEGER)");
        db.execSQL("CREATE INDEX work_order ON works(day,start)");
        db.execSQL("CREATE UNIQUE INDEX active ON works(day) WHERE done=0");
        db.execSQL(
                "CREATE TABLE blocks(id INTEGER PRIMARY KEY AUTOINCREMENT, work INTEGER REFERENCES"
                    + " works(id) ON DELETE CASCADE, pos INTEGER, image INTEGER, content TEXT,"
                    + " visible INTEGER, media INTEGER DEFAULT 0, url TEXT DEFAULT '', site TEXT"
                    + " DEFAULT '')");
        db.execSQL("CREATE INDEX block_order ON blocks(work,pos)");
        createBreaks(db);
    }

    private static void createBreaks(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE breaks(id INTEGER PRIMARY KEY AUTOINCREMENT, work INTEGER NOT NULL"
                    + " REFERENCES works(id) ON DELETE CASCADE, start INTEGER NOT NULL, end INTEGER"
                    + " NOT NULL)");
        db.execSQL("CREATE INDEX break_order ON breaks(work,start)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) createBreaks(db);
        if (oldVersion < 3) db.execSQL("ALTER TABLE days ADD COLUMN sent TEXT DEFAULT ''");
    }

    private void transaction(Runnable action) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            action.run();
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private Cursor query(String sql, String... args) {
        return getReadableDatabase().rawQuery(sql, args);
    }

    public Day read(String date) {
        Day day = new Day(date);
        transaction(
                () -> {
                    try (Cursor c =
                            query(
                                    "SELECT"
                                        + " title,cover,revision,post,site,version,published,creating,link,status,sent"
                                        + " FROM days WHERE day=?",
                                    date)) {
                        if (!c.moveToFirst()) return;
                        day.title = c.getString(0);
                        day.cover = c.getLong(1);
                        day.revision = c.getLong(2);
                        day.post = c.getLong(3);
                        day.site = c.getString(4);
                        day.version = c.getString(5);
                        day.published = c.getInt(6) != 0;
                        day.creating = c.getInt(7) != 0;
                        day.link = c.getString(8);
                        day.status = c.getString(9);
                        day.sent = c.getString(10);
                    }
                    try (Cursor c =
                            query(
                                    "SELECT id,name,start,end,done FROM works WHERE day=? ORDER BY"
                                        + " start,id",
                                    date)) {
                        while (c.moveToNext()) {
                            Work w = new Work();
                            w.id = c.getLong(0);
                            w.name = c.getString(1);
                            w.start = c.getInt(2);
                            w.end = c.getInt(3);
                            w.done = c.getInt(4) != 0;
                            day.works.add(w);
                            try (Cursor b =
                                    query(
                                            "SELECT start,end FROM breaks WHERE work=? ORDER BY"
                                                + " start,id",
                                            "" + w.id)) {
                                while (b.moveToNext())
                                    w.breaks.add(new Break(b.getInt(0), b.getInt(1)));
                            }
                            try (Cursor b =
                                    query(
                                            "SELECT id,image,content,visible,media,url,site FROM"
                                                + " blocks WHERE work=? ORDER BY pos,id",
                                            "" + w.id)) {
                                while (b.moveToNext()) {
                                    Block block = new Block();
                                    block.id = b.getLong(0);
                                    block.image = b.getInt(1) != 0;
                                    block.content = b.getString(2);
                                    block.visible = b.getInt(3) != 0;
                                    block.media = b.getLong(4);
                                    block.url = b.getString(5);
                                    block.site = b.getString(6);
                                    w.blocks.add(block);
                                }
                            }
                        }
                    }
                });
        return day;
    }

    public List<String[]> history() {
        List<String[]> rows = new ArrayList<>();
        try (Cursor c =
                query(
                        "SELECT day,group_concat(COALESCE(NULLIF(name,''),'作業記録'),' ・"
                            + " '),count(*),sum(done) FROM (SELECT * FROM works ORDER BY day"
                            + " DESC,start,id) GROUP BY day ORDER BY day DESC")) {
            while (c.moveToNext())
                rows.add(
                        new String[] {
                            c.getString(0), c.getString(1), c.getString(2), c.getString(3)
                        });
        }
        return rows;
    }

    private void ensureDay(String day) {
        getWritableDatabase()
                .execSQL("INSERT OR IGNORE INTO days(day) VALUES(?)", new Object[] {day});
    }

    private void dirty(String day) {
        getWritableDatabase()
                .execSQL(
                        "UPDATE days SET revision=revision+1,status='変更あり' WHERE day=?",
                        new Object[] {day});
    }

    // One transaction updates the order and text without replacing uploaded media IDs.
    public void save(String oldDay, String day, Work w, long deletedBlock) {
        transaction(
                () -> {
                    SQLiteDatabase db = getWritableDatabase();
                    ensureDay(day);
                    ContentValues row = new ContentValues();
                    row.put("day", day);
                    row.put("name", w.name);
                    row.put("start", w.start);
                    row.put("end", w.end);
                    row.put("done", w.done);
                    if (w.id == 0) w.id = db.insertOrThrow("works", null, row);
                    else db.update("works", row, "id=?", new String[] {"" + w.id});
                    db.delete("breaks", "work=?", new String[] {"" + w.id});
                    for (Break b : w.breaks) {
                        ContentValues rest = new ContentValues();
                        rest.put("work", w.id);
                        rest.put("start", b.start);
                        rest.put("end", b.end);
                        db.insertOrThrow("breaks", null, rest);
                    }
                    if (deletedBlock != 0)
                        db.delete("blocks", "id=?", new String[] {"" + deletedBlock});
                    int pos = 0;
                    for (Block b : w.blocks) {
                        ContentValues block = new ContentValues();
                        block.put("work", w.id);
                        block.put("pos", pos++);
                        block.put("image", b.image);
                        block.put("content", b.content);
                        block.put("visible", b.visible);
                        if (b.id == 0) b.id = db.insertOrThrow("blocks", null, block);
                        else db.update("blocks", block, "id=?", new String[] {"" + b.id});
                    }
                    if (w.done) {
                        dirty(day);
                        if (!oldDay.equals(day)) dirty(oldDay);
                    }
                });
    }

    public void discard(long id) {
        getWritableDatabase().delete("works", "id=? AND done=0", new String[] {"" + id});
    }

    public void article(String date, String title, long cover) {
        transaction(
                () -> {
                    getWritableDatabase()
                            .execSQL(
                                    "UPDATE days SET title=?,cover=? WHERE day=?",
                                    new Object[] {title, cover, date});
                    dirty(date);
                });
    }

    public String status(String day) {
        try (Cursor c = query("SELECT status FROM days WHERE day=?", day)) {
            return c.moveToFirst() ? c.getString(0) : "";
        }
    }

    public void status(Day d, String message) {
        getWritableDatabase()
                .execSQL(
                        "UPDATE days SET status=? WHERE day=? AND revision=?",
                        new Object[] {message, d.date, d.revision});
    }

    public void media(Block b) {
        getWritableDatabase()
                .execSQL(
                        "UPDATE blocks SET media=?,url=?,site=? WHERE id=?",
                        new Object[] {b.media, b.url, b.site, b.id});
    }

    public void remote(Day d) {
        getWritableDatabase()
                .execSQL(
                        "UPDATE days SET post=?,site=?,version=?,published=?,creating=?,link=?,"
                            + "sent=? WHERE day=?",
                        new Object[] {
                            d.post,
                            d.site,
                            d.version,
                            d.published ? 1 : 0,
                            d.creating ? 1 : 0,
                            d.link,
                            d.sent,
                            d.date
                        });
    }

    public void csv(Writer out) throws IOException {
        out.write("\ufeff日付,作業名,開始,終了,状態,順番,種類,内容,ブログ掲載,休憩,作業時間（分）\r\n");
        try (Cursor c =
                query(
                        "SELECT day,name,start,end,done,pos,image,content,visible,"
                            + " (SELECT group_concat(printf('%02d:%02d〜%02d:%02d',"
                            + " s/60,s%60,e/60,e%60),'、') FROM (SELECT b.start s,b.end e FROM"
                            + " breaks b WHERE b.work=works.id ORDER BY b.start)),"
                            + " end-start-(SELECT COALESCE(sum(b.end-b.start),0) FROM breaks b"
                            + " WHERE b.work=works.id) FROM works LEFT"
                            + " JOIN blocks ON work=works.id AND content<>'' ORDER BY"
                            + " day,start,works.id,pos")) {
            while (c.moveToNext()) {
                String[] values = {
                    c.getString(0),
                    c.getString(1),
                    time(c.getInt(2)),
                    c.getInt(3) < 0 ? "" : time(c.getInt(3)),
                    c.getInt(4) == 1 ? "完了" : "作業中",
                    c.isNull(5) ? "" : "" + (c.getInt(5) + 1),
                    c.isNull(6) ? "" : c.getInt(6) == 1 ? "画像" : "文章",
                    c.isNull(7) ? "" : c.getString(7),
                    c.isNull(8) ? "" : c.getInt(8) == 1 ? "対象" : "除外",
                    c.isNull(9) ? "" : c.getString(9),
                    c.getInt(3) < 0 ? "" : c.getString(10)
                };
                for (int i = 0; i < values.length; i++) {
                    String s = values[i];
                    if (s.matches("(?s)^\\s*[=+@-].*")) s = "'" + s;
                    out.write((i == 0 ? "" : ",") + "\"" + s.replace("\"", "\"\"") + "\"");
                }
                out.write("\r\n");
            }
        }
    }
}
