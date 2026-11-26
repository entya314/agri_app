package com.entya.agri_work_app;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.entya.agri_work_app.activity.HistoryActivity;
import com.entya.agri_work_app.database.DBHelper;

import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withText;

@RunWith(AndroidJUnit4.class)
public class WorkHistoryImageTest {
    @Test
    public void historyDisplaysRecordWithNullImagePath() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String job = "写真なしの作業記録 " + System.nanoTime();

        try (DBHelper helper = new DBHelper(context)) {
            SQLiteDatabase db = helper.getWritableDatabase();
            ContentValues values = new ContentValues();
            values.put("job", job);
            values.putNull("image_path");
            long id = db.insertOrThrow("work_history", null, values);

            try (ActivityScenario<HistoryActivity> scenario = ActivityScenario.launch(HistoryActivity.class)) {
                onView(withText(job)).check(matches(isDisplayed()));
            } finally {
                db.delete("work_history", "id = ?", new String[]{String.valueOf(id)});
            }
        }
    }
}
