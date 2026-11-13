package cc.thonly.essential_bot.view.custom;

import cc.thonly.horainingyoubot.data.PlayerDataKeys;
import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.util.TimeUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class SignView {

    public static final String KEY_TIMESTAMP = "sign_system.timestamp";
    public static final String KEY_STREAK = PlayerDataKeys.SIGN_STREAK;
    /** 最近签到日期，格式 yyyy-MM-dd，用于月历。 */
    public static final String KEY_HISTORY = "sign_system.history";

    private static final int HISTORY_KEEP_DAYS = 62;

    private final User user;
    private final CustomData data;


    public SignView(User user, CustomData customData) {
        this.user = user;
        this.data = customData;
        this.initData();
    }

    /**
     * 初始化数据
     */
    private void initData() {
        if (!this.data.has(KEY_TIMESTAMP)) {
            this.data.put(KEY_TIMESTAMP, 0L); // 从未签到
        }
        this.seedHistoryFromTimestamp();
    }

    /** 老用户只有最后签到时间，回填一条历史，保证月历能显示最近一次。 */
    private void seedHistoryFromTimestamp() {
        long timestamp = getTimestamp();
        if (timestamp <= 0 || !this.historyStrings().isEmpty()) {
            return;
        }
        LocalDate lastDate = Instant.ofEpochMilli(timestamp)
                .atZone(TimeUtils.zone())
                .toLocalDate();
        List<String> history = new ArrayList<>();
        history.add(lastDate.toString());
        this.data.put(KEY_HISTORY, history);
    }

    /**
     * 执行签到
     */
    public SignResult sign() {

        long lastTimestamp = getTimestamp();

        LocalDate today = TimeUtils.today();
        LocalDate lastDate = Instant.ofEpochMilli(lastTimestamp)
                .atZone(TimeUtils.zone())
                .toLocalDate();

        if (today.equals(lastDate)) {
            return SignResult.alreadySigned();
        }

        // 连续签到：昨天签过则 +1，否则从 1 重新开始
        int streak = lastDate.plusDays(1).equals(today) ? getStreak() + 1 : 1;

        long now = System.currentTimeMillis();
        this.data.put(KEY_TIMESTAMP, now);
        this.data.put(KEY_STREAK, streak);
        this.recordHistory(today);

        int base = ThreadLocalRandom.current().nextInt(200, 301);

        double critical = ThreadLocalRandom.current().nextDouble(0.9, 1.9);
        critical = Math.round(critical * 100.0) / 100.0;

        int finalReward = (int) Math.floor(base * critical);

        // 余额变更统一交给 EconomyService，在同一个写事务内完成并记流水
        return SignResult.success(base, critical, finalReward, streak);
    }

    /** 记录今天并清理两个月以前的历史。 */
    private void recordHistory(LocalDate today) {
        List<String> history = this.historyStrings();
        String key = today.toString();
        if (!history.contains(key)) {
            history.add(key);
        }
        LocalDate cutoff = TimeUtils.today().minusDays(HISTORY_KEEP_DAYS);
        history.removeIf(text -> {
            try {
                return LocalDate.parse(text).isBefore(cutoff);
            } catch (Exception e) {
                return true;
            }
        });
        this.data.put(KEY_HISTORY, history);
    }

    /** 手动补签指定日期（不改变连续签到与最后签到时间）。 */
    public boolean addManualDate(LocalDate date) {
        if (date == null || this.signedDateSet().contains(date)) {
            return false;
        }
        this.recordHistory(date);
        return true;
    }

    /** 已签到日期集合（用于月历渲染）。 */
    public Set<LocalDate> signedDateSet() {
        return new HashSet<>(this.signedDates());
    }

    public List<LocalDate> signedDates() {
        List<LocalDate> dates = new ArrayList<>();
        for (String text : this.historyStrings()) {
            try {
                dates.add(LocalDate.parse(text));
            } catch (Exception ignored) {
                // 忽略非法历史数据
            }
        }
        return dates;
    }

    public int monthSignedCount(YearMonth month) {
        int count = 0;
        for (LocalDate date : this.signedDates()) {
            if (YearMonth.from(date).equals(month)) {
                count++;
            }
        }
        return count;
    }

    public int streak() {
        return getStreak();
    }

    private List<String> historyStrings() {
        Object value = this.data.getAny(KEY_HISTORY);
        List<String> result = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String text && !text.isBlank()) {
                    result.add(text.trim());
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

    private int getStreak() {
        Integer streak = this.data.get(KEY_STREAK, Integer.class);
        return streak == null ? 0 : streak;
    }

    private long getTimestamp() {
        Long ts = this.data.get(KEY_TIMESTAMP, Long.class);
        return ts == null ? 0L : ts;
    }

}
