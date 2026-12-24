package com.entya.agri_work_app.data;

import static org.junit.Assert.*;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class DiaryDbTest {
    @Test
    public void version20RecordsSurviveUpgrade() {
        Context c = RuntimeEnvironment.getApplication();
        c.deleteDatabase("diary.db");
        try (DiaryDb current = new DiaryDb(c)) {
            SQLiteDatabase db = current.getWritableDatabase();
            db.execSQL("DROP TABLE breaks");
            db.execSQL("ALTER TABLE days DROP COLUMN sent");
            db.execSQL("INSERT INTO days(day) VALUES('2026-06-15')");
            db.execSQL(
                    "INSERT INTO works(day,name,start,end,done) VALUES('2026-06-15','収穫',480,600,1)");
            db.setVersion(1);
        }
        try (DiaryDb upgraded = new DiaryDb(c)) {
            Journal.Work w = upgraded.read("2026-06-15").works.get(0);
            assertEquals("収穫", w.name);
            assertEquals("", upgraded.read("2026-06-15").sent);
            assertEquals(120, w.minutes());
            w.breaks.add(new Journal.Break(500, 510));
            upgraded.save("2026-06-15", "2026-06-15", w, 0);
            assertEquals(110, upgraded.read("2026-06-15").minutes());
        }
    }
}
