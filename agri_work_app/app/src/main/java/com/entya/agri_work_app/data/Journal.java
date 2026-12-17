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

    public static String label(String date) {
        return Integer.parseInt(date.substring(5, 7))
                + "月"
                + Integer.parseInt(date.substring(8))
                + "日";
    }

    public static final class Day {
        public final String date;
        public final List<Work> works = new ArrayList<>();
        public String title = "", status = "", site = "", version = "", link = "";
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

        public String heading() {
            return name.trim().isEmpty() ? "作業記録" : name.trim();
        }

        public String hours() {
            return time(start) + " 〜 " + (end < 0 ? "" : time(end));
        }

        public boolean empty() {
            if (!name.trim().isEmpty()) return false;
            for (Block b : blocks) if (!b.content.trim().isEmpty()) return false;
            return true;
        }
    }

    public static final class Block {
        public long id, media;
        public boolean image, visible = true;
        public String content = "", url = "", site = "";
    }
}
