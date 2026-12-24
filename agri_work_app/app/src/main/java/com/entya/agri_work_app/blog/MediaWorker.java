package com.entya.agri_work_app.blog;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.entya.agri_work_app.ui.Photos;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

// Sends images to the WordPress media library without an article. The folder is the queue.
public final class MediaWorker extends Worker {
    public interface Api {
        boolean uploaded(File image) throws Exception;

        void upload(File image) throws Exception;
    }

    public MediaWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("media", Context.MODE_PRIVATE);
    }

    public static String status(Context c) {
        return prefs(c).getString("status", "");
    }

    public static void status(Context c, String message) {
        prefs(c).edit().putString("status", message).apply();
    }

    public static File[] waiting(Context c) {
        File[] files = new File(c.getFilesDir(), "outbox").listFiles();
        if (files == null) return new File[0];
        Arrays.sort(files);
        return files;
    }

    public static void clear(Context c) {
        for (File f : waiting(c)) f.delete();
        status(c, "取り消しました");
    }

    // Copies first, as access to the picked images may end with the screen.
    public static void add(Context c, List<Uri> uris) {
        int failed = copy(c, uris);
        prefs(c).edit().putInt("failed", failed).apply();
        if (failed == uris.size()) status(c, "画像を読み込めませんでした");
        else enqueue(c);
    }

    static int copy(Context c, List<Uri> uris) {
        File folder = new File(c.getFilesDir(), "outbox");
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        int index = 0, failed = 0;
        for (Uri uri : uris) {
            status(c, "画像を準備中 " + ++index + " / " + uris.size());
            try {
                if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException();
                File image = Photos.file(c, Photos.store(c, uri, Account.size(c)));
                String name = String.format(Locale.US, "farm-%s-%03d.jpg", stamp, index);
                if (!image.renameTo(new File(folder, name))) {
                    image.delete();
                    throw new IOException();
                }
            } catch (Exception e) {
                failed++;
            }
        }
        return failed;
    }

    public static void enqueue(Context c) {
        status(c, "送信待ち");
        WorkManager.getInstance(c)
                .enqueueUniqueWork(
                        "media",
                        ExistingWorkPolicy.APPEND_OR_REPLACE,
                        new OneTimeWorkRequest.Builder(MediaWorker.class)
                                .setInputData(
                                        new Data.Builder()
                                                .putString(
                                                        "site",
                                                        Account.prefs(c).getString("site", ""))
                                                .build())
                                .setConstraints(
                                        new Constraints.Builder()
                                                .setRequiredNetworkType(NetworkType.CONNECTED)
                                                .build())
                                .build());
    }

    // An upload may succeed although its answer is lost, so check that image before repeating it.
    // The name must be on disk before the upload starts, hence commit().
    @SuppressLint("ApplySharedPref")
    static void drain(Context c, Api api, BooleanSupplier stopped) throws Exception {
        File[] files;
        while ((files = waiting(c)).length > 0 && !stopped.getAsBoolean()) {
            File image = files[0];
            status(c, "送信中");
            boolean tried = image.getName().equals(prefs(c).getString("tried", ""));
            if (!tried || !api.uploaded(image)) {
                prefs(c).edit().putString("tried", image.getName()).commit();
                api.upload(image);
            }
            if (!image.delete() && image.exists()) throw new Publisher.Stop("端末の画像を整理できません");
        }
    }

    @NonNull
    @Override
    public Result doWork() {
        Context c = getApplicationContext();
        if (waiting(c).length == 0) return Result.success();
        if (!Account.configured(c)) {
            status(c, "未送信");
            return Result.success();
        }
        try {
            Account account = Account.load(c);
            if (!account.site.equals(getInputData().getString("site")))
                throw new Publisher.Stop("接続先が変更されました");
            WordPress wordpress = new WordPress(c, account);
            drain(
                    c,
                    new Api() {
                        @Override
                        public boolean uploaded(File image) throws Exception {
                            return wordpress.uploaded(image);
                        }

                        @Override
                        public void upload(File image) throws Exception {
                            wordpress.upload(image);
                        }
                    },
                    this::isStopped);
            if (isStopped()) return Result.retry();
            int failed = prefs(c).getInt("failed", 0);
            status(c, "すべて送信しました" + (failed > 0 ? "（" + failed + "枚は読み込めませんでした）" : ""));
        } catch (Publisher.Stop e) {
            status(c, e.getMessage());
        } catch (IOException e) {
            if (getRunAttemptCount() < 4) {
                status(c, "通信待ち");
                return Result.retry();
            }
            status(c, "通信失敗。再送信してください");
        } catch (Exception e) {
            status(c, "送信失敗。設定を確認してください");
        }
        return Result.success();
    }
}
