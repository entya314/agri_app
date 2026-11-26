package com.entya.agri_work_app.activity;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.database.sqlite.SQLiteException;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestManager;
import com.entya.agri_work_app.R;
import com.entya.agri_work_app.database.DBHelper;
import com.entya.agri_work_app.model.WorkHistory;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public class EditHistoryActivity extends AppCompatActivity {
    static final String EXTRA_HISTORY_ID = "history_id";
    private static final String STATE_TIMESTAMP = "timestamp";
    private static final String STATE_IMAGE_PATH = "image_path";
    private static final String STATE_STATUS_BUTTON = "status_button";

    private final SimpleDateFormat timestampFormat =
            new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
    private final PhotoPicker photoPicker = new PhotoPicker(this, uri -> showPhoto(uri.toString()));

    private DBHelper dbHelper;
    private WorkHistory record;
    private String timestamp;
    private String imagePath;
    private Button dateButton;
    private Button timeButton;
    private EditText job;
    private EditText memo;
    private RadioGroup status;
    private ImageView photo;
    private Button removePhoto;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_edit);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.edit_history_root), (view, insets) -> {
            Insets padding = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.ime());
            view.setPadding(padding.left, padding.top, padding.right, padding.bottom);
            return insets;
        });

        dateButton = findViewById(R.id.edit_history_date);
        timeButton = findViewById(R.id.edit_history_time);
        job = findViewById(R.id.edit_history_job);
        memo = findViewById(R.id.edit_history_memo);
        status = findViewById(R.id.edit_history_status);
        photo = findViewById(R.id.edit_history_photo);
        removePhoto = findViewById(R.id.remove_history_photo);

        dbHelper = new DBHelper(this);
        long id = getIntent().getLongExtra(EXTRA_HISTORY_ID, -1);
        record = dbHelper.getWorkHistory(id);
        if (record == null) {
            Toast.makeText(this, R.string.work_history_not_found, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        timestampFormat.setLenient(false);
        timestamp = savedInstanceState == null ? record.date : savedInstanceState.getString(STATE_TIMESTAMP);
        showDateTime();
        job.setText(record.job);
        memo.setText(record.memo);
        if (savedInstanceState != null) {
            status.check(savedInstanceState.getInt(STATE_STATUS_BUTTON, View.NO_ID));
        } else if (WorkHistory.STATUS_STARTED.equals(record.status)) {
            status.check(R.id.edit_history_started);
        } else if (WorkHistory.STATUS_FINISHED.equals(record.status)) {
            status.check(R.id.edit_history_finished);
        }
        showPhoto(savedInstanceState == null ? record.image_path : savedInstanceState.getString(STATE_IMAGE_PATH));

        dateButton.setOnClickListener(v -> chooseDate());
        timeButton.setOnClickListener(v -> chooseTime());
        findViewById(R.id.choose_history_photo).setOnClickListener(v -> photoPicker.launch());
        removePhoto.setOnClickListener(v -> showPhoto(""));
        findViewById(R.id.save_work_history).setOnClickListener(v -> save());
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putString(STATE_TIMESTAMP, timestamp);
        outState.putString(STATE_IMAGE_PATH, imagePath);
        outState.putInt(STATE_STATUS_BUTTON, status.getCheckedRadioButtonId());
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        dbHelper.close();
        super.onDestroy();
    }

    private void chooseDate() {
        Calendar selected = dateTimeForPicker();
        new DatePickerDialog(this, (view, year, month, day) -> {
            selected.set(year, month, day);
            timestamp = timestampFormat.format(selected.getTime());
            showDateTime();
        }, selected.get(Calendar.YEAR), selected.get(Calendar.MONTH),
                selected.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void chooseTime() {
        Calendar selected = dateTimeForPicker();
        new TimePickerDialog(this, (view, hour, minute) -> {
            selected.set(Calendar.HOUR_OF_DAY, hour);
            selected.set(Calendar.MINUTE, minute);
            selected.set(Calendar.SECOND, 0);
            timestamp = timestampFormat.format(selected.getTime());
            showDateTime();
        }, selected.get(Calendar.HOUR_OF_DAY), selected.get(Calendar.MINUTE), true).show();
    }

    private Calendar dateTimeForPicker() {
        Calendar selected = Calendar.getInstance();
        Date parsed = parseTimestamp();
        if (parsed != null) {
            selected.setTime(parsed);
        } else {
            selected.set(Calendar.SECOND, 0);
        }
        return selected;
    }

    private Date parseTimestamp() {
        if (TextUtils.isEmpty(timestamp)) {
            return null;
        }
        ParsePosition position = new ParsePosition(0);
        Date parsed = timestampFormat.parse(timestamp, position);
        return position.getIndex() == timestamp.length() ? parsed : null;
    }

    private void showDateTime() {
        Date parsed = parseTimestamp();
        if (parsed == null) {
            dateButton.setText(R.string.choose_work_date);
            timeButton.setText(R.string.choose_work_time);
        } else {
            dateButton.setText(new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(parsed));
            timeButton.setText(new SimpleDateFormat("HH:mm", Locale.ROOT).format(parsed));
        }
    }

    private void showPhoto(String path) {
        imagePath = path;
        RequestManager images = Glide.with(this);
        boolean hasPhoto = !TextUtils.isEmpty(path);
        removePhoto.setEnabled(hasPhoto);
        photo.setVisibility(hasPhoto ? View.VISIBLE : View.GONE);
        if (hasPhoto) {
            images.asBitmap().load(path).into(photo);
        } else {
            images.clear(photo);
        }
    }

    private String selectedStatus() {
        int selected = status.getCheckedRadioButtonId();
        if (selected == R.id.edit_history_started) {
            return WorkHistory.STATUS_STARTED;
        }
        if (selected == R.id.edit_history_finished) {
            return WorkHistory.STATUS_FINISHED;
        }
        return record.status;
    }

    private void save() {
        WorkHistory updated = new WorkHistory(record.id, timestamp, job.getText().toString(),
                memo.getText().toString(), imagePath, selectedStatus());
        try {
            if (dbHelper.updateWorkHistory(updated)) {
                finish();
            } else {
                Toast.makeText(this, R.string.work_history_not_found, Toast.LENGTH_SHORT).show();
            }
        } catch (SQLiteException e) {
            Toast.makeText(this, R.string.save_work_history_failed, Toast.LENGTH_SHORT).show();
        }
    }
}
