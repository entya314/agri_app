package com.entya.agri_work_app.activity;

import android.content.Intent;
import android.database.sqlite.SQLiteException;
import android.os.Bundle;
import android.widget.Button;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.entya.agri_work_app.R;
import com.entya.agri_work_app.adapter.WorkHistoryAdapter;
import com.entya.agri_work_app.database.DBHelper;

public class HistoryActivity extends AppCompatActivity {
    private DBHelper dbHelper;
    private WorkHistoryAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_second);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        Button button = findViewById(R.id.button_se);
        button.setOnClickListener(v -> {
            Intent intent = new Intent(HistoryActivity.this, MainActivity.class);
            startActivity(intent);
        });

        dbHelper = new DBHelper(this);
        RecyclerView recyclerView = findViewById(R.id.table_id);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        adapter = new WorkHistoryAdapter(Glide.with(this), this::openEditor, this::confirmDelete);
        recyclerView.setAdapter(adapter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshHistory();
    }

    @Override
    protected void onDestroy() {
        dbHelper.close();
        super.onDestroy();
    }

    private void refreshHistory() {
        adapter.submitList(dbHelper.getWorkHistory());
    }

    private void openEditor(long id) {
        Intent intent = new Intent(this, EditHistoryActivity.class);
        intent.putExtra(EditHistoryActivity.EXTRA_HISTORY_ID, id);
        startActivity(intent);
    }

    private void confirmDelete(long id) {
        new AlertDialog.Builder(this)
                .setMessage(R.string.confirm_delete_work_history)
                .setNegativeButton(R.string.answer_no, null)
                .setPositiveButton(R.string.answer_yes, (dialog, which) -> deleteRecord(id))
                .show();
    }

    private void deleteRecord(long id) {
        try {
            dbHelper.deleteWorkHistory(id);
        } catch (SQLiteException e) {
            Toast.makeText(this, R.string.delete_work_history_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        refreshHistory();
    }
}