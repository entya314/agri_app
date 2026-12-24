package com.entya.agri_work_app.activity;

import static com.entya.agri_work_app.data.Journal.*;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.entya.agri_work_app.R;
import com.entya.agri_work_app.blog.Account;
import com.entya.agri_work_app.blog.SyncWorker;
import com.entya.agri_work_app.ui.Photos;
import com.entya.agri_work_app.ui.Screen;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

public class MainActivity extends Screen {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable saveText = () -> persist(0);
    private Work work;
    private Day diary;
    private boolean pending;
    private String capture;
    private int insertAt;
    private TextView status;
    private LinearLayout buttons;
    private boolean typing;
    private String shownToday;
    private final OnBackPressedCallback returnToDay =
            new OnBackPressedCallback(false) {
                @Override
                public void handleOnBackPressed() {
                    if (!task.running) load(day, 0);
                }
            };

    @Override
    protected void keyboardChanged(boolean visible) {
        typing = visible;
        top.setVisibility(visible ? View.GONE : View.VISIBLE);
        if (buttons != null) buttons.setVisibility(visible ? View.GONE : View.VISIBLE);
    }

    private ImportTask task;

    public static class ImportTask extends ViewModel {
        // Stored file names in order; an empty name is a photo that failed.
        final MutableLiveData<List<String>> photos = new MutableLiveData<>();
        boolean running;
    }

    private final ActivityResultLauncher<PickVisualMediaRequest> gallery =
            registerForActivityResult(
                    new ActivityResultContracts.PickMultipleVisualMedia(),
                    uris -> {
                        List<Uri> images = new ArrayList<>();
                        for (Uri uri : uris) if ("content".equals(uri.getScheme())) images.add(uri);
                        if (!images.isEmpty()) importPhotos(images);
                    });
    private final ActivityResultLauncher<Uri> camera =
            registerForActivityResult(
                    new ActivityResultContracts.TakePicture(),
                    ok -> {
                        if (capture == null) return;
                        File file = new File(capture);
                        if (ok) importPhotos(Collections.singletonList(Uri.fromFile(file)));
                        else file.delete();
                        capture = null;
                    });

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (day == null
                || (state != null
                        && state.getLong("id") == 0
                        && day.equals(state.getString("today")))) day = today();
        getOnBackPressedDispatcher().addCallback(this, returnToDay);
        task = new ViewModelProvider(this).get(ImportTask.class);
        if (state != null) {
            insertAt = state.getInt("index");
            capture = state.getString("capture");
        }
        load(day, state == null ? 0 : state.getLong("id"));
        task.photos.observe(
                this,
                names -> {
                    if (names == null) return;
                    task.photos.setValue(null);
                    task.running = false;
                    getWindow()
                            .clearFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
                    int failed = Collections.frequency(names, "");
                    if (failed > 0)
                        note(
                                names.size() == 1
                                        ? "画像を取り込めませんでした"
                                        : names.size() + "枚中" + failed + "枚の画像を取り込めませんでした");
                    if (failed == names.size()) {
                        render(null);
                        return;
                    }
                    int i = Math.min(work.blocks.size(), insertAt);
                    if (i > 0
                            && !work.blocks.get(i - 1).image
                            && work.blocks.get(i - 1).content.isEmpty()) i--;
                    for (String name : names) {
                        if (name.isEmpty()) continue;
                        Block photo = new Block();
                        photo.image = true;
                        photo.content = name;
                        work.blocks.add(i++, photo);
                    }
                    Block next = new Block();
                    if (i < work.blocks.size()
                            && !work.blocks.get(i).image
                            && work.blocks.get(i).content.isEmpty()) next = work.blocks.get(i);
                    else work.blocks.add(i, next);
                    persist(0);
                    render(next);
                });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        load(intent.getStringExtra("day"), 0);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        flush();
        state.putLong("id", work.id);
        state.putString("today", shownToday);
        state.putString("capture", capture);
        state.putInt("index", insertAt);
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onPause() {
        flush();
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Left open overnight: do not keep recording to yesterday under the "today" label.
        if (day.equals(shownToday) && !day.equals(today()) && !task.running) {
            if (work.id == 0) load(today(), 0);
            else render(null);
        }
        refresh.run();
    }

    private final Runnable refresh =
            new Runnable() {
                @Override
                public void run() {
                    if (status != null) status.setText(articleLabel(db.status(day)));
                    handler.postDelayed(this, 4000);
                }
            };

    private String articleLabel(String message) {
        if (!Account.configured(this) || message.isEmpty())
            return (day.equals(today()) ? "今日" : label(day)) + "の記事を確認";
        if (message.length() > 10) message = "要確認";
        return message + "  ·  記事を確認";
    }

    private void load(String date, long id) {
        flush();
        day = date;
        diary = db.read(day);
        work = new Work();
        for (Work w : diary.works) if (id == 0 ? !w.done : w.id == id) work = w;
        if (work.blocks.isEmpty()) work.blocks.add(new Block());
        render(null);
        scroll.scrollTo(0, 0);
    }

    private void changed() {
        if (work.id == 0) {
            persist(0);
            return;
        }
        pending = true;
        handler.removeCallbacks(saveText);
        handler.postDelayed(saveText, 280);
    }

    private void flush() {
        if (pending) persist(0);
    }

    private TextView hours;

    private void persist(long deleted) {
        handler.removeCallbacks(saveText);
        pending = false;
        if (work.id == 0) work.start = now();
        db.save(day, day, work, deleted);
        hours.setText(work.hours());
    }

    private void render(Block focus) {
        int y = scroll.getScrollY();
        shownToday = today();
        top.removeAllViews();
        body.removeAllViews();
        bottom.removeAllViews();
        status = null;
        returnToDay.setEnabled(work.done || task.running);
        if (work.done) headingEdit();
        else {
            LinearLayout bar = row(top);
            pad(bar, 15, 2);
            TextView title = stretch(text(bar, "畑の作業日誌", 19, INK, true));
            icon(title, R.drawable.ic_leaf);
            symbol(bar, R.drawable.ic_book, "作業履歴", () -> open(HistoryActivity.class));
            symbol(bar, R.drawable.ic_settings, "設定", () -> open(SettingsActivity.class));
            LinearLayout dates = row(top);
            pad(dates, 12, 0);
            symbol(dates, R.drawable.ic_back, "前日", () -> shift(-1));
            String date =
                    new SimpleDateFormat("M月d日（E）", Locale.JAPAN).format(calendar(day).getTime());
            String prefix = day.equals(today()) ? "今日  " : day.substring(0, 4) + "年";
            TextView center =
                    stretch(
                            button(
                                    dates,
                                    prefix + date,
                                    0,
                                    0,
                                    () -> chooseDate(day, d -> load(d, 0))));
            center.setTextSize(18);
            symbol(dates, R.drawable.ic_next, "翌日", () -> shift(1));
            rule(top);
            LinearLayout summary = row(body);
            stretch(text(summary, "完了  " + diary.completed().size() + "件", 14, MUTE, true));
            if (!day.equals(today())) button(summary, "今日に戻る", 0, 0, () -> load(today(), 0));
            else text(summary, duration(diary.minutes()), 14, MUTE, true);
            space(body, 10);
            for (Work w : diary.completed()) {
                LinearLayout c = card(body);
                LinearLayout r = row(c);
                icon(text(r, "", 14, GREEN, true), R.drawable.ic_check);
                LinearLayout info = stretch(column(r, 0));
                text(info, w.heading(), 17, INK, true);
                int count = 0;
                for (Block b : w.blocks) if (b.image) count++;
                text(
                        info,
                        w.hours()
                                + "    "
                                + duration(w.minutes())
                                + (count > 0 ? "    写真 " + count + "枚" : ""),
                        14,
                        MUTE,
                        false);
                icon(text(r, "", 15, MUTE, false), R.drawable.ic_next);
                c.setOnClickListener(v -> load(day, w.id));
            }
        }
        LinearLayout editor = card(body);
        LinearLayout header = row(editor);
        TextView tag =
                text(header, work.done ? "完了" : work.id == 0 ? "新しい作業" : "作業中", 13, GREEN, true);
        pad(tag, 9, 5);
        tag.setBackground(box(LIGHT, 8, 0));
        hours =
                stretch(
                        button(
                                header,
                                work.id == 0 ? "日時を指定" : work.hours(),
                                R.drawable.ic_clock,
                                0,
                                this::editDate));
        if (!work.done) symbol(header, R.drawable.ic_more, "作業メニュー", this::discard);
        TextView rest =
                button(
                        editor,
                        work.breaks.isEmpty() ? "休憩を登録" : "休憩  " + work.rests(),
                        0,
                        0,
                        this::editDate);
        rest.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        EditText name =
                input(
                        editor,
                        work.name,
                        "作業名を入力",
                        21,
                        false,
                        s -> {
                            work.name = s;
                            changed();
                            if (!work.done) tag.setText("作業中");
                        });
        name.setTypeface(Typeface.DEFAULT_BOLD);
        rule(editor);
        EditText target = null;
        for (Block block : work.blocks) {
            LinearLayout container = column(editor, 0);
            if (!block.visible) {
                container.setBackground(box(0xfffff3e7, 8, 0));
                pad(container, 6, 3);
                text(container, "ブログから除外", 13, WARN, true);
            }
            LinearLayout line = row(container);
            if (block.image) {
                stretch(text(line, "写真", 14, MUTE, true));
            } else {
                EditText e =
                        stretch(
                                input(
                                        line,
                                        block.content,
                                        "気づいたことを入力…",
                                        17,
                                        true,
                                        s -> {
                                            block.content = s;
                                            changed();
                                            if (!work.done) tag.setText("作業中");
                                        }));
                if (block == focus) target = e;
            }
            TextView menu = symbol(line, R.drawable.ic_more, "ブロックの操作", () -> {});
            menu.setOnClickListener(v -> options(v, block));
            if (block.image) {
                Photos.show(this, container, block.content, 220);
                space(container, 8);
            }
            if (block != work.blocks.get(work.blocks.size() - 1)) rule(editor);
        }
        if (!work.done && work.id == 0 && diary.completed().isEmpty())
            text(body, "文章や写真だけでも記録できます。入力すると自動で保存します。", 14, MUTE, false);
        rule(bottom);
        LinearLayout actions = row(bottom);
        pad(actions, 10, 2);
        stretch(button(actions, "文章", R.drawable.ic_text, 0, () -> insertText(work.blocks.size())));
        stretch(button(actions, "撮影", R.drawable.ic_camera, 0, this::takePhoto));
        stretch(button(actions, "画像", R.drawable.ic_photo, 0, () -> pick(work.blocks.size())));
        LinearLayout footer = column(bottom, 0);
        buttons = footer;
        keyboardChanged(typing);
        pad(footer, 16, 0);
        button(
                footer,
                task.running ? "写真を保存中…" : work.done ? "編集を完了" : "作業完了",
                R.drawable.ic_check,
                GREEN,
                this::finishWork);
        if (!work.done && !diary.completed().isEmpty()) {
            status =
                    button(
                            footer,
                            articleLabel(diary.status),
                            R.drawable.ic_book,
                            0,
                            () -> open(PreviewActivity.class));
        } else space(footer, 10);
        if (task.running)
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        if (target != null) {
            EditText field = target;
            field.requestFocus();
            field.post(
                    () -> {
                        field.requestRectangleOnScreen(
                                new android.graphics.Rect(
                                        0, 0, field.getWidth(), field.getHeight()));
                        if (work.blocks.contains(focus)
                                && (work.blocks.indexOf(focus) == 0
                                        || !work.blocks.get(work.blocks.indexOf(focus) - 1).image))
                            getSystemService(InputMethodManager.class).showSoftInput(field, 0);
                    });
        } else scroll.scrollTo(0, y);
    }

    private void headingEdit() {
        LinearLayout bar = row(top);
        symbol(bar, R.drawable.ic_back, "日誌に戻る", () -> load(day, 0));
        text(bar, label(day) + "の作業を編集", 18, INK, true);
    }

    private void insertText(int index) {
        Block b = new Block();
        if (index == work.blocks.size()
                && index > 0
                && work.blocks.get(index - 1).content.isEmpty()) b = work.blocks.get(index - 1);
        else {
            work.blocks.add(index, b);
            persist(0);
        }
        render(b);
    }

    private void options(View anchor, Block b) {
        int i = work.blocks.indexOf(b);
        PopupMenu menu = new PopupMenu(this, anchor);
        String[] labels = {
            "上に移動", "下に移動", "上に文章を追加", "上に画像を追加", b.visible ? "ブログから除外" : "ブログに掲載", "削除"
        };
        for (int k = 0; k < labels.length; k++) menu.getMenu().add(0, k, k, labels[k]);
        menu.getMenu().getItem(0).setEnabled(i > 0);
        menu.getMenu().getItem(1).setEnabled(i + 1 < work.blocks.size());
        menu.setOnMenuItemClickListener(
                item -> {
                    switch (item.getItemId()) {
                        case 0:
                        case 1:
                            java.util.Collections.swap(
                                    work.blocks, i, i + (item.getItemId() == 0 ? -1 : 1));
                            break;
                        case 2:
                            insertText(i);
                            return true;
                        case 3:
                            pick(i);
                            return true;
                        case 4:
                            b.visible = !b.visible;
                            break;
                        case 5:
                            new AlertDialog.Builder(this)
                                    .setMessage("このブロックを削除しますか？")
                                    .setNegativeButton("戻る", null)
                                    .setPositiveButton(
                                            "削除",
                                            (dialog, which) -> {
                                                work.blocks.remove(b);
                                                if (work.blocks.isEmpty())
                                                    work.blocks.add(new Block());
                                                persist(b.id);
                                                if (b.image) Photos.file(this, b.content).delete();
                                                render(null);
                                            })
                                    .show();
                            return true;
                    }
                    persist(0);
                    render(null);
                    return true;
                });
        menu.show();
    }

    private void discard() {
        new AlertDialog.Builder(this)
                .setMessage("入力中の作業を破棄しますか？")
                .setNegativeButton("戻る", null)
                .setPositiveButton(
                        "破棄",
                        (dialog, which) -> {
                            flush();
                            db.discard(work.id);
                            for (Block b : work.blocks)
                                if (b.image) Photos.file(this, b.content).delete();
                            load(day, 0);
                        })
                .show();
    }

    private void pick(int index) {
        insertAt = index;
        try {
            gallery.launch(
                    new PickVisualMediaRequest.Builder()
                            .setMediaType(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                            .setOrderedSelection(true)
                            .build());
        } catch (android.content.ActivityNotFoundException e) {
            note("画像を選択できません");
        }
    }

    private void takePhoto() {
        insertAt = work.blocks.size();
        try {
            File folder = new File(getCacheDir(), "capture");
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException();
            File file = File.createTempFile("camera-", ".jpg", folder);
            capture = file.getPath();
            camera.launch(FileProvider.getUriForFile(this, getPackageName() + ".camera", file));
        } catch (Exception e) {
            note("カメラを起動できません");
        }
    }

    private void importPhotos(List<Uri> uris) {
        task.running = true;
        render(null);
        Context context = getApplicationContext();
        ImportTask active = task;
        Photos.IO.execute(
                () -> {
                    List<String> names = new ArrayList<>();
                    for (Uri uri : uris) {
                        try {
                            names.add(Photos.store(context, uri, Account.size(context)));
                        } catch (Exception e) {
                            names.add("");
                        } finally {
                            if ("file".equals(uri.getScheme())
                                    && uri.getPath() != null
                                    && uri.getPath()
                                            .startsWith(
                                                    new File(context.getCacheDir(), "capture")
                                                                    .getPath()
                                                            + "/"))
                                new File(uri.getPath()).delete();
                        }
                    }
                    active.photos.postValue(names);
                });
    }

    private Calendar calendar(String date) {
        Calendar c = Calendar.getInstance();
        c.set(
                Integer.parseInt(date.substring(0, 4)),
                Integer.parseInt(date.substring(5, 7)) - 1,
                Integer.parseInt(date.substring(8)));
        return c;
    }

    private void shift(int offset) {
        Calendar c = calendar(day);
        c.add(Calendar.DAY_OF_MONTH, offset);
        load(new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime()), 0);
    }

    private void chooseDate(String date, Consumer<String> action) {
        Calendar c = calendar(date);
        new DatePickerDialog(
                        this,
                        (v, y, m, d) ->
                                action.accept(
                                        String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)),
                        c.get(Calendar.YEAR),
                        c.get(Calendar.MONTH),
                        c.get(Calendar.DAY_OF_MONTH))
                .show();
    }

    private void editDate() {
        LinearLayout fields = column(null, 20);
        ScrollView outer = new ScrollView(this);
        outer.addView(fields);
        String[] date = {day};
        int[] minutes = {work.id == 0 ? now() : work.start, work.end};
        TextView picker = button(fields, day, R.drawable.ic_calendar, LIGHT, () -> {});
        picker.setOnClickListener(
                v ->
                        chooseDate(
                                date[0],
                                s -> {
                                    date[0] = s;
                                    picker.setText(s);
                                }));
        for (int index = 0; index < 2; index++) {
            int i = index;
            String prefix = i == 0 ? "開始    " : "終了    ";
            TextView t =
                    button(
                            fields,
                            prefix + (minutes[i] < 0 ? "完了時に記録" : time(minutes[i])),
                            R.drawable.ic_clock,
                            0,
                            () -> {});
            t.setOnClickListener(
                    v ->
                            chooseTime(
                                    minutes[i] < 0 ? now() : minutes[i],
                                    m -> {
                                        minutes[i] = m;
                                        t.setText(
                                                getString(R.string.time_label, prefix, time(m)));
                                    }));
        }
        List<Break> breaks = new ArrayList<>();
        for (Break b : work.breaks) breaks.add(new Break(b.start, b.end));
        LinearLayout rests = column(fields, 0);
        showBreaks(rests, breaks);
        button(
                fields,
                "休憩を追加",
                R.drawable.ic_clock,
                LIGHT,
                () -> {
                    breaks.add(suggestBreak(minutes[0], minutes[1], breaks));
                    showBreaks(rests, breaks);
                });
        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setTitle("作業日時")
                        .setView(outer)
                        .setNegativeButton("戻る", null)
                        .setPositiveButton("保存", null)
                        .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            String error = timeError(minutes[0], minutes[1], breaks);
                            if (error != null) {
                                note(error);
                                return;
                            }
                            boolean move = !date[0].equals(day);
                            if (move && !work.done)
                                for (Work w : db.read(date[0]).works)
                                    if (!w.done) {
                                        note("移動先に作業中の記録があります");
                                        return;
                                    }
                            flush();
                            work.start = minutes[0];
                            work.end = minutes[1];
                            work.breaks.clear();
                            work.breaks.addAll(breaks);
                            db.save(day, date[0], work, 0);
                            if (move && work.done) note("移動元のWordPress記事は自動変更されません。確認してください");
                            dialog.dismiss();
                            load(date[0], work.id);
                        });
    }

    private void chooseTime(int minute, IntConsumer action) {
        new TimePickerDialog(
                        this,
                        (view, h, m) -> action.accept(h * 60 + m),
                        minute / 60,
                        minute % 60,
                        true)
                .show();
    }

    // Lunch if it fits, otherwise the hour before the end (or now while working).
    private Break suggestBreak(int start, int end, List<Break> breaks) {
        int limit = end >= 0 ? end : day.equals(today()) ? now() : 24 * 60 - 1;
        Break lunch = new Break(12 * 60, 13 * 60);
        List<Break> all = new ArrayList<>(breaks);
        all.add(lunch);
        if (timeError(start, limit, all) == null) return lunch;
        int last = Math.max(start, limit);
        return new Break(Math.max(start, last - 60), last);
    }

    private void showBreaks(LinearLayout list, List<Break> breaks) {
        list.removeAllViews();
        for (Break b : breaks) {
            LinearLayout r = row(list);
            text(r, "休憩", 14, MUTE, true);
            TextView from = stretch(button(r, time(b.start), 0, 0, () -> {}));
            from.setContentDescription("休憩の開始 " + time(b.start));
            from.setOnClickListener(
                    v ->
                            chooseTime(
                                    b.start,
                                    m -> {
                                        b.start = m;
                                        showBreaks(list, breaks);
                                    }));
            text(r, "〜", 14, MUTE, false);
            TextView to = stretch(button(r, time(b.end), 0, 0, () -> {}));
            to.setContentDescription("休憩の終了 " + time(b.end));
            to.setOnClickListener(
                    v ->
                            chooseTime(
                                    b.end,
                                    m -> {
                                        b.end = m;
                                        showBreaks(list, breaks);
                                    }));
            button(
                    r,
                    "削除",
                    0,
                    0,
                    () -> {
                        breaks.remove(b);
                        showBreaks(list, breaks);
                    });
        }
    }

    private void finishWork() {
        if (task.running) return;
        if (work.empty()) {
            note("作業名、文章、写真のいずれかを入れてください");
            return;
        }
        if (work.end < 0) {
            // The current time is only meaningful for work done today.
            if (!day.equals(today()) || now() < work.start) {
                note("終了時刻を指定してください");
                editDate();
                return;
            }
            String error = timeError(work.start, now(), work.breaks);
            if (error != null) {
                note(error);
                editDate();
                return;
            }
            work.end = now();
        }
        work.done = true;
        persist(0);
        SyncWorker.automatic(this, day);
        getSystemService(InputMethodManager.class)
                .hideSoftInputFromWindow(body.getWindowToken(), 0);
        load(day, 0);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }
}
