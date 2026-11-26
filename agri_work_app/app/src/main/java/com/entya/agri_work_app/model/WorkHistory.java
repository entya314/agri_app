package com.entya.agri_work_app.model;

public class WorkHistory {
    public static final String STATUS_STARTED = "開始";
    public static final String STATUS_FINISHED = "終了";

    public final long id;
    public final String date;
    public final String job;
    public final String memo;
    public final String image_path;
    public final String status;

    public WorkHistory(long id, String date, String job, String memo, String image_path, String status) {
        this.id = id;
        this.date = date;
        this.job = job;
        this.memo = memo;
        this.image_path = image_path;
        this.status = status;
    }
}