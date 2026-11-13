package cc.thonly.horainingyoubot.data.task;

import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.util.TimeUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 每日任务进度视图，全部存放在 {@code User.customData}。
 */
public class DailyTaskView {

    public static final String KEY_DATE = "tasks.date";
    public static final String KEY_CLAIMED = "tasks.claimed";
    private static final String PROGRESS_PREFIX = "tasks.progress.";

    private final User user;
    private final CustomData data;

    public DailyTaskView(User user, CustomData data) {
        this.user = user;
        this.data = data;
        this.ensureToday();
    }

    /** 跨天时重置进度与已领取状态。 */
    public void ensureToday() {
        String today = TimeUtils.today().toString();
        Object stored = this.data.getAny(KEY_DATE);
        if (Objects.equals(today, stored)) {
            return;
        }
        this.data.put(KEY_DATE, today);
        for (DailyTask task : DailyTask.values()) {
            this.data.put(progressKey(task), 0);
        }
        this.data.remove(KEY_CLAIMED);
    }

    public int progress(DailyTask task) {
        Object value = this.data.getAny(progressKey(task));
        return value instanceof Number number ? Math.max(0, number.intValue()) : 0;
    }

    public void increment(DailyTask task) {
        this.ensureToday();
        this.data.put(progressKey(task), this.progress(task) + 1);
    }

    public boolean isComplete(DailyTask task) {
        return this.progress(task) >= Math.max(1, task.target());
    }

    public boolean isClaimed(DailyTask task) {
        return this.claimed().contains(task.key());
    }

    /** 标记领取；已经领取过返回 false。 */
    public boolean markClaimed(DailyTask task) {
        List<String> claimed = this.claimed();
        if (claimed.contains(task.key())) {
            return false;
        }
        claimed.add(task.key());
        this.data.put(KEY_CLAIMED, claimed);
        return true;
    }

    public List<String> claimed() {
        Object value = this.data.getAny(KEY_CLAIMED);
        List<String> result = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String text && !text.isBlank()) {
                    result.add(text);
                }
            }
        } else if (value instanceof String text && !text.isBlank()) {
            for (String part : text.split(",")) {
                if (!part.isBlank()) {
                    result.add(part.trim());
                }
            }
        }
        return result;
    }

    public User user() {
        return this.user;
    }

    private static String progressKey(DailyTask task) {
        return PROGRESS_PREFIX + task.key();
    }
}
