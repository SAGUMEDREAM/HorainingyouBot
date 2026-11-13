package cc.thonly.horainingyoubot.data.feature;

import org.jspecify.annotations.Nullable;

/**
 * 群级功能开关。
 *
 * <p>命令通过 {@code withFeature} 绑定到某个功能；群管理员可用 {@code /群功能}
 * 单独关闭不需要的玩法，而不必卸载整个插件。</p>
 */
public enum GroupFeature {

    SIGN("sign", "签到"),
    WIFE("wife", "抽老婆"),
    FAITH("faith", "信仰参拜"),
    MUSIC("music", "点歌"),
    MAIMAI("maimai", "舞萌"),
    OTOMAD("otomad", "音MAD"),
    IMAGE("image", "图片生成"),
    FUN("fun", "娱乐互动"),
    ECONOMY("economy", "经济"),
    INTELLIGENCE("intelligence", "宣发采集");

    private final String key;
    private final String displayName;

    GroupFeature(String key, String displayName) {
        this.key = key;
        this.displayName = displayName;
    }

    public String key() {
        return this.key;
    }

    public String displayName() {
        return this.displayName;
    }

    /** 按 key、枚举名或中文名解析，忽略大小写。 */
    @Nullable
    public static GroupFeature byKeyOrName(@Nullable String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        String value = input.trim();
        for (GroupFeature feature : values()) {
            if (feature.key.equalsIgnoreCase(value)
                    || feature.name().equalsIgnoreCase(value)
                    || feature.displayName.equals(value)) {
                return feature;
            }
        }
        return null;
    }

    public static String displayNameOf(@Nullable String key) {
        if (key == null || key.isBlank()) {
            return "";
        }
        for (GroupFeature feature : values()) {
            if (feature.key.equals(key)) {
                return feature.displayName;
            }
        }
        return key;
    }

    /**
     * 单一职责插件的默认功能归属。
     *
     * <p>EssentialBot / TouhouBot 内部命令类型混合，需要逐条命令显式标记；
     * Maimai、Otomad、宣发这类整个插件就是一个功能的，直接按插件归属。</p>
     */
    @Nullable
    public static String defaultForOwner(@Nullable String owner) {
        if (owner == null) {
            return null;
        }
        return switch (owner) {
            case "maimai" -> MAIMAI.key;
            case "otomad_helper" -> OTOMAD.key;
            case "intelligence_agencies" -> INTELLIGENCE.key;
            default -> null;
        };
    }
}
