package cc.thonly.touhou_bot.view.custom;

import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.util.TimeUtils;

import java.time.LocalDate;

/**
 * 信仰值 / 等级 / 参拜次数的视图。
 *
 * <p>修复了三个会导致数据损坏的问题：</p>
 * <ol>
 *   <li>{@code init()} 的条件写反了（{@code has} 而不是 {@code !has}），
 *       导致<b>每次构造视图都会把信仰值和等级清零</b>；</li>
 *   <li>{@code setLevel} 写到了 {@code KEY_FAITH_VALUE} 而不是 {@code KEY_FAITH_LEVEL}，
 *       等级与数值互相覆盖；</li>
 *   <li>{@code getCount/getValue/getLevel} 直接拆箱可能为 {@code null} 的包装类型，
 *       首次访问会抛 NPE。</li>
 * </ol>
 */
public class FaithView {
    public static final String KEY_FAITH_LEVEL = "faith.faith_level";
    public static final String KEY_FAITH_VALUE = "faith.faith_value";
    public static final String KEY_FAITH_COUNT = "faith.faith_count";
    public static final String KEY_DAILY_DATE = "faith.daily_date";
    public static final String KEY_DAILY_COUNT = "faith.daily_count";
    public static final String KEY_WORSHIP_STREAK = "faith.worship_streak";
    public static final String KEY_LAST_WORSHIP = "faith.last_worship_date";

    /** 每日参拜上限。 */
    public static final int DAILY_LIMIT = 10;

    private final User user;
    private final CustomData data;

    public FaithView(User user, CustomData customData) {
        this.user = user;
        this.data = customData;
        this.init();
    }

    /** 仅在字段缺失时写入默认值，绝不覆盖已有数据。 */
    public void init() {
        if (!this.data.has(KEY_FAITH_LEVEL)) {
            this.data.put(KEY_FAITH_LEVEL, 0);
        }
        if (!this.data.has(KEY_FAITH_VALUE)) {
            this.data.put(KEY_FAITH_VALUE, 0);
        }
        if (!this.data.has(KEY_FAITH_COUNT)) {
            this.data.put(KEY_FAITH_COUNT, 0);
        }
        if (!this.data.has(KEY_DAILY_COUNT)) {
            this.data.put(KEY_DAILY_COUNT, 0);
        }
        if (!this.data.has(KEY_WORSHIP_STREAK)) {
            this.data.put(KEY_WORSHIP_STREAK, 0);
        }
    }

    public void setCount(int value) {
        this.data.set(KEY_FAITH_COUNT, value);
    }

    public int getCount() {
        Integer value = this.data.get(KEY_FAITH_COUNT, Integer.class);
        return value == null ? 0 : value;
    }

    public void setValue(int value) {
        this.data.set(KEY_FAITH_VALUE, value);
    }

    public int getValue() {
        Integer value = this.data.get(KEY_FAITH_VALUE, Integer.class);
        return value == null ? 0 : value;
    }

    public void setLevel(int value) {
        this.data.set(KEY_FAITH_LEVEL, value);
    }

    public int getLevel() {
        Integer value = this.data.get(KEY_FAITH_LEVEL, Integer.class);
        return value == null ? 0 : value;
    }

    /** 跨天重置每日参拜次数。 */
    public void ensureToday() {
        String today = TimeUtils.today().toString();
        if (!today.equals(this.data.get(KEY_DAILY_DATE, String.class))) {
            this.data.put(KEY_DAILY_DATE, today);
            this.data.put(KEY_DAILY_COUNT, 0);
        }
    }

    public int getDailyCount() {
        this.ensureToday();
        Integer value = this.data.get(KEY_DAILY_COUNT, Integer.class);
        return value == null ? 0 : value;
    }

    public int dailyRemaining() {
        return Math.max(0, DAILY_LIMIT - this.getDailyCount());
    }

    public int getWorshipStreak() {
        return intValue(KEY_WORSHIP_STREAK);
    }

    /** 今天是否已经参拜过（用于判断连续天数是否需要 +1）。 */
    public boolean isWorshippedToday() {
        return TimeUtils.today().toString().equals(this.data.get(KEY_LAST_WORSHIP, String.class));
    }

    /**
     * 记录一次成功参拜：累加每日次数，并更新连续参拜天数。
     *
     * @return 更新后的连续参拜天数
     */
    public int recordWorship() {
        this.ensureToday();
        LocalDate today = TimeUtils.today();
        LocalDate last = parseDate(this.data.get(KEY_LAST_WORSHIP, String.class));

        int streak;
        if (today.equals(last)) {
            streak = Math.max(1, this.getWorshipStreak());
        } else if (today.minusDays(1).equals(last)) {
            streak = this.getWorshipStreak() + 1;
        } else {
            streak = 1;
        }

        this.data.put(KEY_LAST_WORSHIP, today.toString());
        this.data.put(KEY_WORSHIP_STREAK, streak);
        this.data.put(KEY_DAILY_COUNT, this.getDailyCount() + 1);
        return streak;
    }

    private int intValue(String key) {
        Integer value = this.data.get(key, Integer.class);
        return value == null ? 0 : value;
    }

    private static LocalDate parseDate(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(text);
        } catch (Exception e) {
            return null;
        }
    }
}
