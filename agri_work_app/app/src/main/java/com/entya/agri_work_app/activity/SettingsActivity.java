package com.entya.agri_work_app.activity;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;

import com.entya.agri_work_app.R;
import com.entya.agri_work_app.blog.Account;
import com.entya.agri_work_app.blog.MediaWorker;
import com.entya.agri_work_app.blog.Publisher;
import com.entya.agri_work_app.blog.WordPress;
import com.entya.agri_work_app.ui.Screen;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SettingsActivity extends Screen {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Handler timer = new Handler(Looper.getMainLooper());
    private TextView mediaStatus;
    private LinearLayout mediaActions;
    private final Runnable refresh =
            new Runnable() {
                @Override
                public void run() {
                    if (mediaStatus == null) return;
                    int waiting = MediaWorker.waiting(SettingsActivity.this).length;
                    String message = MediaWorker.status(SettingsActivity.this);
                    mediaStatus.setText(waiting == 0 ? message : "未送信 " + waiting + "枚  " + message);
                    mediaActions.setVisibility(waiting == 0 ? View.GONE : View.VISIBLE);
                    timer.postDelayed(this, 1500);
                }
            };
    private final ActivityResultLauncher<PickVisualMediaRequest> picker =
            registerForActivityResult(
                    new ActivityResultContracts.PickMultipleVisualMedia(),
                    uris -> {
                        if (uris.isEmpty()) return;
                        Context context = getApplicationContext();
                        MediaWorker.status(context, "画像を準備中");
                        IO.execute(() -> MediaWorker.add(context, uris));
                    });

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

    private void mediaCard() {
        LinearLayout c = card(body);
        text(c, "WordPressの画像フォルダ", 19, INK, true);
        space(c, 8);
        text(
                c,
                "選んだ画像をまとめてメディアライブラリへ送ります。日誌や記事には追加しません。1MBを超える画像は自動で1MB以下にして送ります。送った画像はURLを知る人が閲覧できます。",
                14,
                MUTE,
                false);
        space(c, 12);
        button(
                c,
                "画像を選んでまとめて送る",
                R.drawable.ic_photo,
                LIGHT,
                () -> {
                    try {
                        picker.launch(
                                new PickVisualMediaRequest.Builder()
                                        .setMediaType(
                                                ActivityResultContracts.PickVisualMedia.ImageOnly
                                                        .INSTANCE)
                                        .setOrderedSelection(true)
                                        .build());
                    } catch (android.content.ActivityNotFoundException e) {
                        note("画像を選択できません");
                    }
                });
        space(c, 6);
        mediaStatus = text(c, "", 14, MUTE, false);
        mediaActions = row(c);
        stretch(button(mediaActions, "再送信", 0, 0, () -> MediaWorker.enqueue(this)));
        stretch(
                button(
                        mediaActions,
                        "未送信を取り消す",
                        0,
                        0,
                        () ->
                                new AlertDialog.Builder(this)
                                        .setMessage("未送信の画像を取り消しますか？端末の元の画像は消えません。")
                                        .setNegativeButton("戻る", null)
                                        .setPositiveButton(
                                                "取り消す", (dialog, i) -> MediaWorker.clear(this))
                                        .show()));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        heading("設定");
        SharedPreferences p = Account.prefs(this);
        LinearLayout c = card(body);
        text(c, "WordPress  " + (Account.configured(this) ? "連携済み" : "未設定"), 19, INK, true);
        space(c, 8);
        text(c, "サイトのURLと、WordPressのプロフィールで発行したアプリケーションパスワードを入力してください。", 14, MUTE, false);
        space(c, 12);
        text(c, "サイトURL", 14, GREEN, true);
        EditText site =
                input(c, p.getString("site", ""), "https://example.com", 16, false, s -> {});
        site.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        rule(c);
        space(c, 10);
        text(c, "ユーザー名", 14, GREEN, true);
        EditText user = input(c, p.getString("user", ""), "ログイン名", 16, false, s -> {});
        rule(c);
        space(c, 10);
        text(c, "アプリケーションパスワード", 14, GREEN, true);
        EditText pass = input(c, "", "連携用のパスワード", 16, false, s -> {});
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        rule(c);
        space(c, 14);
        TextView connect = button(c, "接続を確認して保存", R.drawable.ic_check, GREEN, () -> {});
        connect.setOnClickListener(
                v -> {
                    Account a;
                    try {
                        a =
                                new Account(
                                        site.getText().toString(),
                                        user.getText().toString(),
                                        pass.getText().toString());
                    } catch (Exception e) {
                        note("HTTPSのURL・ユーザー名・パスワードを確認してください");
                        return;
                    }
                    connect.setEnabled(false);
                    connect.setText("確認中…");
                    IO.execute(
                            () -> {
                                try {
                                    new WordPress(this, a).verify();
                                    a.save(this);
                                    runOnUiThread(
                                            () -> {
                                                note("WordPressに接続しました");
                                                finish();
                                            });
                                } catch (Exception e) {
                                    runOnUiThread(
                                            () -> {
                                                connect.setEnabled(true);
                                                connect.setText("接続を確認して保存");
                                                note(
                                                        e instanceof Publisher.Stop
                                                                ? e.getMessage()
                                                                : "保存できません。接続先と認証情報を確認してください");
                                            });
                                }
                            });
                });
        if (Account.configured(this))
            button(
                    c,
                    "連携を解除",
                    0,
                    0,
                    () -> {
                        p.edit().remove("token").remove("iv").remove("site").remove("user").apply();
                        recreate();
                    });
        if (Account.configured(this)) mediaCard();
        LinearLayout options = card(body);
        CheckBox automatic = add(options, new CheckBox(this));
        automatic.setText("作業完了時に下書きを自動保存");
        automatic.setTextSize(16);
        automatic.setChecked(Account.automatic(this));
        automatic.setOnCheckedChangeListener((v, on) -> p.edit().putBoolean("auto", on).apply());
        text(
                options,
                "連携後、完了した作業名・作業時刻（休憩を含む）と掲載対象の文章・写真（1枚1MB以下に自動圧縮）を送ります。画像は下書きでもURLを知る人が閲覧できる場合があります。公開は手動です。",
                14,
                MUTE,
                false);
        space(options, 12);
        rule(options);
        int[] sizes = {1024, 1600, 2400};
        button(
                options,
                "取り込む写真の長辺    " + Account.size(this) + " px",
                R.drawable.ic_photo,
                0,
                () ->
                        new AlertDialog.Builder(this)
                                .setTitle("新しく取り込む写真の長辺")
                                .setItems(
                                        new String[] {"1024 px", "1600 px", "2400 px"},
                                        (dialog, i) -> {
                                            p.edit().putInt("size", sizes[i]).apply();
                                            recreate();
                                        })
                                .show());
        button(body, "作業履歴・CSV出力", R.drawable.ic_book, LIGHT, () -> open(HistoryActivity.class));
    }
}
