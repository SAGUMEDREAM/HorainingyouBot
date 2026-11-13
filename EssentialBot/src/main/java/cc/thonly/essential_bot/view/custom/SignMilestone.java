package cc.thonly.essential_bot.view.custom;

import org.jspecify.annotations.Nullable;

/**
 * 连续签到里程碑奖励。
 *
 * <p>连续天数「恰好等于」里程碑时触发一次；断签后重新累计到同一天数会再次触发。</p>
 */
public enum SignMilestone {

    DAY_7(7, 888, "坚持一周"),
    DAY_30(30, 3000, "月度全勤"),
    DAY_100(100, 10000, "百日之约"),
    DAY_365(365, 50000, "全年无休");

    private final int days;
    private final int reward;
    private final String label;

    SignMilestone(int days, int reward, String label) {
        this.days = days;
        this.reward = reward;
        this.label = label;
    }

    public int days() {
        return this.days;
    }

    public int reward() {
        return this.reward;
    }

    public String label() {
        return this.label;
    }

    public String description() {
        return "连续签到 %d 天（%s）奖励 %d 円".formatted(this.days, this.label, this.reward);
    }

    @Nullable
    public static SignMilestone at(int streak) {
        for (SignMilestone milestone : values()) {
            if (milestone.days == streak) {
                return milestone;
            }
        }
        return null;
    }

    /** 下一个待达成的里程碑，已全部达成返回 null。 */
    @Nullable
    public static SignMilestone next(int streak) {
        for (SignMilestone milestone : values()) {
            if (streak < milestone.days) {
                return milestone;
            }
        }
        return null;
    }
}
