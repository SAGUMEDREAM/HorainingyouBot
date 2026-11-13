package cc.thonly.horainingyoubot.data.achievement;

import java.util.function.Predicate;

/**
 * 成就定义。
 *
 * @param id       唯一 id，也是用户成就表里的外键
 * @param name     展示名称，同时可作为称号
 * @param description 解锁条件说明
 * @param reward   解锁奖励（円）
 * @param stars    展示用星级（1-3）
 * @param condition 解锁条件
 */
public enum Achievement {

    FIRST_SIGN("first_sign", "初次签到", "完成第一次签到", 200, 1,
            ctx -> ctx.signStreak() >= 1),
    STREAK_7("streak_7", "七日不断", "连续签到 7 天", 500, 2,
            ctx -> ctx.signStreak() >= 7),
    STREAK_30("streak_30", "月度全勤", "连续签到 30 天", 2000, 3,
            ctx -> ctx.signStreak() >= 30),
    STREAK_100("streak_100", "百日之约", "连续签到 100 天", 8000, 3,
            ctx -> ctx.signStreak() >= 100),
    RICH_1K("rich_1k", "小有积蓄", "余额达到 1000 円", 100, 1,
            ctx -> ctx.balance() >= 1000),
    RICH_10K("rich_10k", "富甲一方", "余额达到 10000 円", 500, 2,
            ctx -> ctx.balance() >= 10000),
    RICH_100K("rich_100k", "家财万贯", "余额达到 100000 円", 3000, 3,
            ctx -> ctx.balance() >= 100000),
    FAITH_5("faith_5", "虔诚参拜者", "信仰等级达到 5 级", 500, 2,
            ctx -> ctx.faithLevel() >= 5),
    GACHA_10("gacha_10", "图鉴新手", "累计东方抽卡 10 次", 300, 2,
            ctx -> ctx.gachaTotal() >= 10),
    COLLECT_10("collect_10", "收藏家", "东方图鉴收集 10 位角色", 600, 3,
            ctx -> ctx.collectionSize() >= 10),
    COLLECT_30("collect_30", "幻想乡常客", "东方图鉴收集 30 位角色", 2000, 3,
            ctx -> ctx.collectionSize() >= 30),
    IDIOM_10("idiom_10", "成语大师", "成语接龙累计获胜 10 次", 800, 3,
            ctx -> ctx.idiomWins() >= 10);

    private final String id;
    private final String name;
    private final String description;
    private final int reward;
    private final int stars;
    private final Predicate<AchievementContext> condition;

    Achievement(String id, String name, String description, int reward, int stars,
                Predicate<AchievementContext> condition) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.reward = reward;
        this.stars = stars;
        this.condition = condition;
    }

    public String id() {
        return this.id;
    }

    public String displayName() {
        return this.name;
    }

    public String description() {
        return this.description;
    }

    public int reward() {
        return this.reward;
    }

    public int stars() {
        return this.stars;
    }

    public boolean matches(AchievementContext context) {
        return this.condition.test(context);
    }

    public static Achievement byKeyOrName(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        String value = input.trim();
        for (Achievement achievement : values()) {
            if (achievement.id.equalsIgnoreCase(value)
                    || achievement.name().equalsIgnoreCase(value)
                    || achievement.name.equals(value)) {
                return achievement;
            }
        }
        return null;
    }
}
