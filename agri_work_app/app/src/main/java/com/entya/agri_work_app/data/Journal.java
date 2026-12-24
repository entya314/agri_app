package com.entya.agri_work_app.data;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class Journal {
    private Journal() {}

    public static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    public static int now() {
        java.util.Calendar clock = java.util.Calendar.getInstance();
        return clock.get(java.util.Calendar.HOUR_OF_DAY) * 60
                + clock.get(java.util.Calendar.MINUTE);
    }

    public static String time(int minute) {
        return String.format(Locale.US, "%02d:%02d", minute / 60, minute % 60);
    }

    public static String duration(int minutes) {
        int h = minutes / 60, m = minutes % 60;
        return (h > 0 ? h + "時間" : "") + (m > 0 || h == 0 ? m + "分" : "");
    }

    // Returns null when valid. An unfinished work has end < 0.
    public static String timeError(int start, int end, List<Break> breaks) {
        if (end >= 0 && end < start) return "終了を開始以降にしてください";
        List<Break> sorted = new ArrayList<>(breaks);
        sorted.sort((a, b) -> Integer.compare(a.start, b.start));
        int free = start;
        for (Break b : sorted) {
            if (b.end <= b.start) return "休憩の終了を開始より後にしてください";
            if (b.start < start || (end >= 0 && b.end > end)) return "休憩を作業時間の中に収めてください";
            if (b.start < free) return "休憩の時間が重なっています";
            free = b.end;
        }
        return null;
    }

    public static String label(String date) {
        return Integer.parseInt(date.substring(5, 7))
                + "月"
                + Integer.parseInt(date.substring(8))
                + "日";
    }

    public static final class Day {
        public final String date;
        public final List<Work> works = new ArrayList<>();
        public String title = "", status = "", site = "", version = "", sent = "", link = "";
        public long revision, post, cover; // 0 = first available image, -1 = none
        public boolean published, creating;

        public Day(String date) {
            this.date = date;
        }

        public List<Work> completed() {
            List<Work> result = new ArrayList<>();
            for (Work w : works) if (w.done) result.add(w);
            return result;
        }

        public int minutes() {
            int total = 0;
            for (Work w : completed()) total += w.minutes();
            return total;
        }

        public String headline() {
            if (!title.trim().isEmpty()) return title.trim();
            List<String> names = new ArrayList<>();
            for (Work w : completed()) {
                if (!w.name.trim().isEmpty() && !names.contains(w.name.trim()))
                    names.add(w.name.trim());
            }
            return label(date)
                    + "の農作業"
                    + (names.isEmpty() ? "" : "｜" + android.text.TextUtils.join("・", names));
        }

        public List<Block> photos() {
            List<Block> result = new ArrayList<>();
            for (Work w : completed())
                for (Block b : w.blocks) if (b.visible && b.image) result.add(b);
            return result;
        }

        public Block featured() {
            for (Block b : photos()) if (cover == 0 || cover == b.id) return b;
            return null;
        }
    }

    public static final class Work {
        public long id;
        public String name = "";
        public int start, end = -1;
        public boolean done;
        public final List<Block> blocks = new ArrayList<>();
        public final List<Break> breaks = new ArrayList<>();

        public String heading() {
            return name.trim().isEmpty() ? "作業記録" : name.trim();
        }

        public String hours() {
            return time(start) + " 〜 " + (end < 0 ? "" : time(end));
        }

        public String rests() {
            List<String> result = new ArrayList<>();
            for (Break b : breaks) result.add(time(b.start) + "〜" + time(b.end));
            return android.text.TextUtils.join("、", result);
        }

        // Working time without breaks.
        public int minutes() {
            if (end < 0) return 0;
            int total = end - start;
            for (Break b : breaks) total -= b.end - b.start;
            return Math.max(0, total);
        }

        // Shared by the article and its preview.
        public List<String> times() {
            List<String> result = new ArrayList<>();
            result.add("開始時刻：" + time(start));
            result.add("終了時刻：" + (end < 0 ? "" : time(end)));
            result.add("休憩時刻：" + (breaks.isEmpty() ? "なし" : rests()));
            result.add("作業時間：" + duration(minutes()));
            return result;
        }

        public boolean empty() {
            if (!name.trim().isEmpty()) return false;
            for (Block b : blocks) if (!b.content.trim().isEmpty()) return false;
            return true;
        }
    }

    public static final class Break {
        public int start, end;

        public Break(int start, int end) {
            this.start = start;
            this.end = end;
        }
    }

    public static final class Block {
        public long id, media;
        public boolean image, visible = true;
        public String content = "", url = "", site = "";
    }
}
