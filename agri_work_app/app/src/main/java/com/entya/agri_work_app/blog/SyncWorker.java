package com.entya.agri_work_app.blog;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.entya.agri_work_app.data.DiaryDb;
import com.entya.agri_work_app.data.Journal.Day;

import java.io.IOException;

public final class SyncWorker extends Worker {
    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    public static void automatic(Context c, String date) {
        Day d = DiaryDb.get(c).read(date);
        if (Account.configured(c) && Account.automatic(c) && !d.published)
            enqueue(c, d, false, true, "");
    }

    public static void send(Context c, Day d, boolean publish) {
        enqueue(c, d, publish, false, "");
    }

    public static void overwrite(Context c, Day d) {
        enqueue(c, d, false, false, "overwrite");
    }

    public static void recreate(Context c, Day d) {
        enqueue(c, d, false, false, "recreate");
    }

    private static void enqueue(
            Context c, Day d, boolean publish, boolean auto, String repair) {
        Data input =
                new Data.Builder()
                        .putString("day", d.date)
                        .putLong("revision", d.revision)
                        .putString("site", Account.prefs(c).getString("site", ""))
                        .putBoolean("publish", publish)
                        .putBoolean("auto", auto)
                        .putString("repair", repair)
                        .build();
        OneTimeWorkRequest.Builder job =
                new OneTimeWorkRequest.Builder(SyncWorker.class).setInputData(input);
        if (!publish && repair.isEmpty())
            job.setConstraints(
                    new Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build());
        DiaryDb.get(c)
                .status(d, publish ? "公開処理中" : repair.isEmpty() ? "同期待ち" : "送信処理中");
        WorkManager.getInstance(c)
                .enqueueUniqueWork(
                        "article-" + d.date, ExistingWorkPolicy.APPEND_OR_REPLACE, job.build());
    }

    @NonNull
    @Override
    public Result doWork() {
        Context c = getApplicationContext();
        DiaryDb db = DiaryDb.get(c);
        Data data = getInputData();
        Day d = db.read(data.getString("day"));
        if (d.revision != data.getLong("revision", -1)) return Result.success();
        boolean publish = data.getBoolean("publish", false);
        String repair = data.getString("repair") == null ? "" : data.getString("repair");
        if (!Account.configured(c) || (data.getBoolean("auto", false) && !Account.automatic(c))) {
            db.status(d, "未送信");
            return Result.success();
        }
        if (d.published && !publish && repair.isEmpty()) return Result.success();
        db.status(d, "同期中");
        try {
            Account account = Account.load(c);
            if (!account.site.equals(data.getString("site")))
                throw new Publisher.Stop("接続先が変更されました");
            Publisher publisher = new Publisher(db, new WordPress(c, account), account.site);
            if (repair.equals("overwrite")) publisher.overwrite(d);
            else if (repair.equals("recreate")) publisher.recreate(d);
            else publisher.send(d, publish);
        } catch (Publisher.Stop e) {
            db.status(d, e.getMessage());
        } catch (IOException e) {
            if (d.creating) db.status(d, "作成結果を確認してください");
            else if (!publish && repair.isEmpty() && getRunAttemptCount() < 4) {
                db.status(d, "通信待ち");
                return Result.retry();
            } else db.status(d, "通信失敗。記事を確認してください");
        } catch (Exception e) {
            db.status(d, "同期失敗。設定と投稿を確認してください");
        }
        return Result.success();
    }
}
