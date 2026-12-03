package cc.thonly.horainingyoubot.data;

/**
 * 由 txt 迁移到数据库的文本列表分类。
 *
 * <p>统一在这里维护 key 与展示名，Dashboard 直接读取枚举生成页面。</p>
 */
public enum TextListCategory {

    INTELLIGENCE_KEYWORD("intelligence.keyword", "宣发采集关键词",
            "消息包含这些关键词时会被采集并跨群转发"),
    INTELLIGENCE_TARGET_GROUP("intelligence.target-group", "宣发目标群",
            "采集到的消息转发到这些群，每行一个群号"),
    INTELLIGENCE_BLACKLIST_GROUP("intelligence.blacklist-group", "宣发黑名单群",
            "这些群不会收到转发"),
    REQUEST_BLACKLIST_KEYWORD("essential.request-blacklist", "入群请求黑名单",
            "入群申请附带的验证消息包含这些关键词时自动拒绝");

    private final String key;
    private final String label;
    private final String description;

    TextListCategory(String key, String label, String description) {
        this.key = key;
        this.label = label;
        this.description = description;
    }

    public String key() {
        return this.key;
    }

    public String label() {
        return this.label;
    }

    public String description() {
        return this.description;
    }

    public static TextListCategory fromKey(String key) {
        if (key != null) {
            for (TextListCategory category : values()) {
                if (category.key.equalsIgnoreCase(key.trim())) {
                    return category;
                }
            }
        }
        throw new IllegalArgumentException("未知的文本列表分类：" + key);
    }
}
