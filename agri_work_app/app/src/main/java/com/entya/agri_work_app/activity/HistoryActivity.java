package com.entya.agri_work_app.activity;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.entya.agri_work_app.R;
import com.entya.agri_work_app.ui.Photos;
import com.entya.agri_work_app.ui.Screen;

import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

public class HistoryActivity extends Screen {
    private final ActivityResultLauncher<String> export =
            registerForActivityResult(
                    new ActivityResultContracts.CreateDocument("text/csv"),
                    uri -> {
                        if (uri == null) return;
                        Photos.IO.execute(
                                () -> {
                                    try (OutputStreamWriter out =
                                            new OutputStreamWriter(
                                                    getContentResolver().openOutputStream(uri),
                                                    StandardCharsets.UTF_8)) {
                                        db.csv(out);
                                    } catch (Exception e) {
                                        runOnUiThread(() -> note("CSVを保存できませんでした"));
                                        return;
                                    }
                                    runOnUiThread(() -> note("CSVを保存しました"));
                                });
                    });

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        heading("作業履歴");
        pad(bottom, 16, 10);
        button(
                bottom,
                "全期間のCSVを出力",
                R.drawable.ic_book,
                LIGHT,
                () -> export.launch("farm-diary.csv"));
    }

    @Override
    protected void onResume() {
        super.onResume();
        body.removeAllViews();
        for (String[] item : db.history()) {
            LinearLayout c = card(body);
            LinearLayout line = row(c);
            stretch(text(line, item[0].replace('-', '/'), 17, INK, true));
            text(
                    line,
                    item[2] + "件" + (item[2].equals(item[3]) ? "" : "  •  作業中"),
                    14,
                    GREEN,
                    true);
            space(c, 6);
            text(c, item[1], 16, MUTE, false);
            c.setOnClickListener(
                    v -> {
                        startActivity(
                                new Intent(this, MainActivity.class)
                                        .putExtra("day", item[0])
                                        .addFlags(
                                                Intent.FLAG_ACTIVITY_CLEAR_TOP
                                                        | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                        finish();
                    });
        }
        if (body.getChildCount() == 0) text(body, "作業を記録すると、ここに日付順に並びます。", 16, MUTE, false);
    }
}
