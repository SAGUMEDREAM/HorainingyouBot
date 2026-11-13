package cc.thonly.essential_bot.view.custom;

public class SignResult {

    public final boolean success;
    public final boolean alreadySigned;

    public final int baseReward;
    public final double criticalRate;
    public final int finalReward;
    /** 连续签到天数。 */
    public final int streak;

    private SignResult(boolean success,
                       boolean alreadySigned,
                       int baseReward,
                       double criticalRate,
                       int finalReward,
                       int streak) {

        this.success = success;
        this.alreadySigned = alreadySigned;
        this.baseReward = baseReward;
        this.criticalRate = criticalRate;
        this.finalReward = finalReward;
        this.streak = streak;
    }

    public static SignResult success(int base, double critical, int finalReward, int streak) {
        return new SignResult(true, false, base, critical, finalReward, streak);
    }

    public static SignResult alreadySigned() {
        return new SignResult(false, true, 0, 0, 0, 0);
    }

    /** 复制一份并替换最终奖励（双倍签到卡使用）。 */
    public SignResult withFinalReward(int reward) {
        return new SignResult(this.success, this.alreadySigned,
                this.baseReward, this.criticalRate, reward, this.streak);
    }
}
