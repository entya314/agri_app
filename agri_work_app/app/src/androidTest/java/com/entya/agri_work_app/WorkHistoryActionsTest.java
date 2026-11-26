package com.entya.agri_work_app;

import android.content.ContentValues;
import android.view.View;
import android.widget.DatePicker;
import android.widget.TimePicker;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.UiController;
import androidx.test.espresso.ViewAction;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.entya.agri_work_app.activity.HistoryActivity;
import com.entya.agri_work_app.database.DBHelper;
import com.entya.agri_work_app.model.WorkHistory;

import org.hamcrest.Matcher;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.function.Consumer;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.hasSibling;
import static androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom;
import static androidx.test.espresso.matcher.ViewMatchers.isChecked;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

@RunWith(AndroidJUnit4.class)
public class WorkHistoryActionsTest {
    @Test
    public void saveEditsExistingRecordAndReturnsToList() {
        String job = "Edit " + System.nanoTime();
        String editedJob = "Updated " + System.nanoTime();
        String originalDate = "2026-11-26 08:15:00";

        try (DBHelper helper = openDatabase()) {
            long id = addWorkHistory(helper, job, originalDate, "file:///missing-photo.jpg");
            try (ActivityScenario<HistoryActivity> scenario = ActivityScenario.launch(HistoryActivity.class)) {
                onView(rowAction(R.id.edit_work_history, job)).perform(click());
                onView(withText(R.string.edit_history_title)).check(matches(isDisplayed()));
                onView(withId(R.id.edit_history_job)).check(matches(withText(job)));
                onView(withId(R.id.edit_history_memo)).check(matches(withText("Original memo")));
                onView(withId(R.id.edit_history_started)).check(matches(isChecked()));
                onView(withId(R.id.edit_history_date)).check(matches(withText("2026-11-26")));
                onView(withId(R.id.edit_history_time)).check(matches(withText("08:15")));

                onView(withId(R.id.edit_history_date)).perform(click());
                onView(isAssignableFrom(DatePicker.class))
                        .perform(changePicker(DatePicker.class, picker -> picker.updateDate(2026, 10, 27)));
                onView(withId(android.R.id.button1)).perform(click());
                onView(withId(R.id.edit_history_time)).perform(click());
                onView(isAssignableFrom(TimePicker.class)).perform(changePicker(TimePicker.class, picker -> {
                    picker.setHour(16);
                    picker.setMinute(45);
                }));
                onView(withId(android.R.id.button1)).perform(click());
                onView(withId(R.id.edit_history_job)).perform(scrollTo(), replaceText(editedJob));
                onView(withId(R.id.edit_history_memo))
                        .perform(scrollTo(), replaceText("Updated memo"), closeSoftKeyboard());
                onView(withId(R.id.edit_history_finished)).perform(scrollTo(), click());
                onView(withId(R.id.remove_history_photo)).perform(scrollTo(), click());

                assertEquals(job, helper.getWorkHistory(id).job);
                onView(withId(R.id.save_work_history)).perform(scrollTo(), click());

                WorkHistory updated = helper.getWorkHistory(id);
                assertEquals("2026-11-27 16:45:00", updated.date);
                assertEquals(editedJob, updated.job);
                assertEquals("Updated memo", updated.memo);
                assertEquals(WorkHistory.STATUS_FINISHED, updated.status);
                assertEquals("", updated.image_path);
                assertEquals(Lifecycle.State.RESUMED, scenario.getState());
                onView(withText(editedJob)).check(matches(isDisplayed()));
            } finally {
                helper.deleteWorkHistory(id);
            }
        }
    }

    @Test
    public void deleteRequiresConfirmationAndRemovesOnlyTheSelectedRecord() {
        String sameJob = "Delete " + System.nanoTime();
        String otherDate = "2026-11-25 09:00:00";
        String targetDate = "2026-11-25 10:00:00";

        try (DBHelper helper = openDatabase()) {
            long otherId = addWorkHistory(helper, sameJob, otherDate, "");
            long targetId = addWorkHistory(helper, sameJob, targetDate, "");
            try (ActivityScenario<HistoryActivity> scenario = ActivityScenario.launch(HistoryActivity.class)) {
                onView(rowAction(R.id.delete_work_history, targetDate)).perform(click());
                onView(withText(R.string.confirm_delete_work_history)).check(matches(isDisplayed()));
                onView(withText(R.string.answer_no)).perform(click());
                assertEquals(targetDate, helper.getWorkHistory(targetId).date);

                onView(rowAction(R.id.delete_work_history, targetDate)).perform(click());
                onView(withText(R.string.answer_yes)).perform(click());
                assertNull(helper.getWorkHistory(targetId));
                assertEquals(otherDate, helper.getWorkHistory(otherId).date);
                onView(withText(otherDate)).check(matches(isDisplayed()));
                onView(withText(targetDate)).check(doesNotExist());
            } finally {
                helper.deleteWorkHistory(targetId);
                helper.deleteWorkHistory(otherId);
            }
        }
    }

    private static DBHelper openDatabase() {
        return new DBHelper(InstrumentationRegistry.getInstrumentation().getTargetContext());
    }

    private static long addWorkHistory(DBHelper helper, String job, String date, String photo) {
        ContentValues values = new ContentValues();
        values.put("date", date);
        values.put("job", job);
        values.put("memo", "Original memo");
        values.put("image_path", photo);
        values.put("state", WorkHistory.STATUS_STARTED);
        return helper.getWritableDatabase().insertOrThrow("work_history", null, values);
    }

    private static Matcher<View> rowAction(int buttonId, String rowText) {
        return allOf(withId(buttonId), hasSibling(withText(rowText)));
    }

    private static <T extends View> ViewAction changePicker(Class<T> type, Consumer<T> select) {
        return new ViewAction() {
            @Override
            public Matcher<View> getConstraints() {
                return isAssignableFrom(type);
            }

            @Override
            public String getDescription() {
                return "set the " + type.getSimpleName() + " value";
            }

            @Override
            public void perform(UiController uiController, View view) {
                select.accept(type.cast(view));
            }
        };
    }
}
