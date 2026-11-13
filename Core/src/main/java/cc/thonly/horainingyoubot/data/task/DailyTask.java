package cc.thonly.horainingyoubot.data.task;

/**
 * 每日任务定义。
 */
public enum DailyTask {

    SIGN("sign", "签到", 50),
    DRAW_WIFE("draw_wife", "抽老婆", 50),
    WORSHIP("worship", "参拜神社", 50);

    private final String key;
    private final String displayName;
    private final int reward;

    DailyTask(String key, String displayName, int reward) {
        this.key = key;
        this.displayName = displayName;
        this.reward = reward;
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
