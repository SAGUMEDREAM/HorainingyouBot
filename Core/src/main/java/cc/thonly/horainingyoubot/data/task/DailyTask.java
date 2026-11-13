package cc.thonly.horainingyoubot.data.task;

/**
 * 每日任务定义。
 *
 * <p>{@code target} 表示完成任务所需的进度次数，{@code reward} 为可领取的円。</p>
 */
public enum DailyTask {

    SIGN("sign", "签到", 50, 1),
    DRAW_WIFE("draw_wife", "抽老婆", 50, 1),
    WORSHIP("worship", "参拜神社", 50, 1),
    SPEAK("speak", "群内发言", 60, 3),
    SHOP("shop", "购买商品", 80, 1),
    USE_ITEM("use_item", "使用道具", 60, 1),
    TRANSFER("transfer", "转账给好友", 80, 1),
    RANK("rank", "查看排行榜", 30, 1),
    GACHA("gacha", "东方角色抽卡", 60, 1),
    IDIOM("idiom", "参与成语接龙", 60, 1);

    private final String key;
    private final String displayName;
    private final int reward;
    private final int target;

    DailyTask(String key, String displayName, int reward, int target) {
        this.key = key;
        this.displayName = displayName;
        this.reward = reward;
        this.target = target;
    }

    public String key() {
        return this.key;
    }

    public String displayName() {
        return this.displayName;
    }

    public int reward() {
        return this.reward;
    }

    /** 完成所需进度。 */
    public int target() {
        return this.target;
    }

    public static DailyTask byKeyOrName(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        String value = input.trim();
        for (DailyTask task : values()) {
            if (task.key.equalsIgnoreCase(value)
                    || task.name().equalsIgnoreCase(value)
                    || task.displayName.equals(value)) {
                return task;
            }
        }
        return null;
    }
}
