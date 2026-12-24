package com.entya.agri_work_app.activity;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.entya.agri_work_app.R;
import com.entya.agri_work_app.blog.Account;
import com.entya.agri_work_app.blog.Publisher;
import com.entya.agri_work_app.blog.SyncWorker;
import com.entya.agri_work_app.data.Journal;
import com.entya.agri_work_app.data.Journal.*;
import com.entya.agri_work_app.ui.Photos;
import com.entya.agri_work_app.ui.Screen;

import java.util.List;
import java.util.function.BiConsumer;

public class PreviewActivity extends Screen {
    private final Handler timer = new Handler(Looper.getMainLooper());
    private Day diary;
    private TextView status, overwrite, recreate;
    private boolean configured;
    private final Runnable refresh =
            new Runnable() {
                @Override
                public void run() {
                    Day latest = db.read(day);
                    if (configured != Account.configured(PreviewActivity.this)
                            || latest.published != diary.published
                            || latest.creating != diary.creating
                            || latest.post != diary.post
                            || (latest.creating && !latest.status.equals(diary.status))) render();
                    if (status != null) showStatus(latest.status);
                    timer.postDelayed(this, 1800);
                }
            };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        heading("記事プレビュー");
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh.run();
    }

    @Override
    protected void onPause() {
        timer.removeCallbacks(refresh);
        super.onPause();
    }

    private void render() {
        diary = db.read(day);
        configured = Account.configured(this);
        body.removeAllViews();
        bottom.removeAllViews();
        overwrite = recreate = null;
        pad(bottom, 14, 8);
        status = text(bottom, diary.status, 14, MUTE, false);
        status.setGravity(android.view.Gravity.CENTER);
        space(bottom, 6);
        text(
                body,
                day.replace('-', '/') + "    完了した作業 " + diary.completed().size() + "件",
                14,
                MUTE,
                true);
        space(body, 8);
        LinearLayout c = card(body);
        EditText title =
                input(
                        c,
                        diary.title.isEmpty() ? diary.headline() : diary.title,
                        "自動タイトル",
                        22,
                        true,
                        s -> {
                            diary.title = s;
                            db.article(day, s, diary.cover);
                        });
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        rule(c);
        Block selected = diary.featured();
        button(c, "アイキャッチを選択", R.drawable.ic_photo, 0, this::chooseCover);
        if (selected != null) Photos.show(this, c, selected.content, 120);
        else text(c, "アイキャッチなし", 14, MUTE, false);
        space(body, 4);
        text(body, "記事本文", 14, GREEN, true);
        space(body, 8);
        LinearLayout article = card(body);
        for (Work w : diary.completed()) {
            text(article, w.heading(), 21, INK, true);
            space(article, 10);
            text(article, android.text.TextUtils.join("\n", w.times()), 17, INK, false);
            space(article, 14);
            for (Block b : w.blocks) {
                if (!b.visible || b.content.trim().isEmpty()) continue;
                if (b.image) Photos.show(this, article, b.content, 220);
                else text(article, b.content, 17, INK, false);
                space(article, 14);
            }
        }
        text(article, "総作業時間：" + Journal.duration(diary.minutes()), 17, INK, true);
        text(body, "作業中の記録と除外したブロックは含まれません。作業名は見出しに使います。", 14, MUTE, false);
        if (!configured) {
            button(
                    bottom,
                    "WordPressを設定",
                    R.drawable.ic_settings,
                    GREEN,
                    () -> open(SettingsActivity.class));
        } else if (diary.creating && !diary.status.equals("同期中")) {
            button(bottom, "作成結果を確認", 0, LIGHT, this::uncertain);
        } else {
            overwrite =
                    repair(
                            "WordPress側を上書き",
                            "WordPress側で編集したタイトル・本文・アイキャッチは消え、このアプリの内容に置き換わります。"
                                    + "公開中の記事は公開のまま、下書きは下書きのまま更新します。",
                            "上書きする",
                            SyncWorker::overwrite);
            recreate =
                    repair(
                            "新しい記事として作り直す",
                            "このアプリの内容で新しい下書きを作ります。URLは変わり、公開するには「公開する」を押します。\n\n"
                                    + "ゴミ箱の記事はそのまま残ります。あとで復元しても、アプリからは更新できません。",
                            "作り直す",
                            SyncWorker::recreate);
            showStatus(diary.status);
            LinearLayout actions = row(bottom);
            if (!diary.published) {
                stretch(button(actions, "下書き保存", 0, LIGHT, () -> send(false)));
                space(actions, 10);
            }
            stretch(
                    button(
                            actions,
                            diary.published ? "公開記事を更新" : "公開する",
                            0,
                            GREEN,
                            () -> {
                                String action = diary.published ? "更新" : "公開";
                                new AlertDialog.Builder(this)
                                        .setTitle("記事を" + action + "しますか？")
                                        .setMessage(
                                                db.read(day).headline()
                                                        + "\n\n"
                                                        + Account.prefs(this).getString("site", "")
                                                        + " に掲載されます。")
                                        .setNegativeButton("戻る", null)
                                        .setPositiveButton(action, (dialog, i) -> send(true))
                                        .show();
                            }));
        }
    }

    // Toggled in place, because a full render would interrupt typing in the title.
    private void showStatus(String message) {
        status.setText(message);
        if (overwrite == null) return;
        show(overwrite, Publisher.CONFLICT.equals(message));
        show(recreate, Publisher.TRASHED.equals(message) || Publisher.DELETED.equals(message));
    }

    private static void show(View v, boolean visible) {
        v.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private TextView repair(
            String label, String message, String action, BiConsumer<Context, Day> job) {
        TextView b = button(bottom, label, 0, LIGHT, () -> confirm(label, message, action, job));
        ((LinearLayout.LayoutParams) b.getLayoutParams()).bottomMargin = dp(8);
        return b;
    }

    private void confirm(
            String title, String message, String action, BiConsumer<Context, Day> job) {
        String expected = db.status(day);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("戻る", null)
                .setPositiveButton(
                        action,
                        (dialog, i) -> {
                            Day d = db.read(day);
                            if (!d.status.equals(expected)) {
                                note("状態が変わりました。内容を確認してください");
                                return;
                            }
                            job.accept(this, d);
                            showStatus("送信待ち");
                        })
                .show();
    }

    private void send(boolean publish) {
        Day d = db.read(day);
        if (d.post != diary.post || d.published != diary.published || d.creating) {
            render();
            note("投稿状態が変わりました。内容を確認してください");
            return;
        }
        SyncWorker.send(this, d, publish);
        showStatus("送信待ち");
    }

    private void uncertain() {
        new AlertDialog.Builder(this)
                .setTitle("WordPressの投稿一覧を確認")
                .setMessage("通信中断などで記事の作成結果を確認できません。重複を防ぐため、新しい投稿がないことを確認した場合のみ再作成を許可してください。")
                .setNegativeButton("戻る", null)
                .setPositiveButton(
                        "未作成を確認済み",
                        (dialog, i) -> {
                            Day d = db.read(day);
                            if (d.creating && d.post == 0) {
                                d.creating = false;
                                db.remote(d);
                                db.status(d, "未送信");
                            }
                            render();
                        })
                .show();
    }

    private void chooseCover() {
        List<Block> images = diary.photos();
        LinearLayout list = column(null, 16);
        android.widget.ScrollView outer = new android.widget.ScrollView(this);
        outer.addView(list);
        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setTitle("アイキャッチ")
                        .setView(outer)
                        .setNegativeButton("戻る", null)
                        .create();
        button(list, "なし", 0, LIGHT, () -> setCover(dialog, -1));
        button(list, "最初の写真を自動選択", 0, 0, () -> setCover(dialog, 0));
        for (Block b : images) {
            LinearLayout row = card(list);
            Photos.show(this, row, b.content, 112);
            row.setOnClickListener(v -> setCover(dialog, b.id));
        }
        dialog.show();
    }

    private void setCover(AlertDialog dialog, long id) {
        db.article(day, diary.title, id);
        dialog.dismiss();
        render();
    }
}
