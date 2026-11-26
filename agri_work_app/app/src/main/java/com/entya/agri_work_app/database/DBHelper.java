package com.entya.agri_work_app.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.entya.agri_work_app.model.WorkHistory;

import java.util.ArrayList;
import java.util.List;

public class DBHelper extends SQLiteOpenHelper {
    private static final String TABLE = "work_history";
    private static final String WHERE_ID = "id = ?";

    public DBHelper(Context context) {
        super(context, "agri.db", null, 1);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE work_history (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                        "date TEXT," +
                        "job TEXT," +
                        "memo TEXT," +
                        "image_path TEXT," +
                        "state TEXT)"
        );

    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {

    }

    public List<WorkHistory> getWorkHistory() {
        List<WorkHistory> history = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query(
                TABLE, null, null, null, null, null, "id DESC")) {
            while (cursor.moveToNext()) {
                history.add(readRecord(cursor));
            }
        }
        return history;
    }

    public WorkHistory getWorkHistory(long id) {
        try (Cursor cursor = getReadableDatabase().query(
                TABLE, null, WHERE_ID, new String[]{Long.toString(id)}, null, null, null)) {
            return cursor.moveToFirst() ? readRecord(cursor) : null;
        }
    }

    public boolean updateWorkHistory(WorkHistory record) {
        ContentValues values = new ContentValues();
        values.put("date", record.date);
        values.put("job", record.job);
        values.put("memo", record.memo);
        values.put("image_path", record.image_path);
        values.put("state", record.status);

        return getWritableDatabase().update(
                TABLE, values, WHERE_ID, new String[]{Long.toString(record.id)}) == 1;
    }

    public void deleteWorkHistory(long id) {
        getWritableDatabase().delete(TABLE, WHERE_ID, new String[]{Long.toString(id)});
    }

    private static WorkHistory readRecord(Cursor cursor) {
        return new WorkHistory(
                cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                cursor.getString(cursor.getColumnIndexOrThrow("date")),
                cursor.getString(cursor.getColumnIndexOrThrow("job")),
                cursor.getString(cursor.getColumnIndexOrThrow("memo")),
                cursor.getString(cursor.getColumnIndexOrThrow("image_path")),
                cursor.getString(cursor.getColumnIndexOrThrow("state"))
        );
    }
}