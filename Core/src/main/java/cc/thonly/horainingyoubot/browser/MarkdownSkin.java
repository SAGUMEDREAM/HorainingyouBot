package cc.thonly.horainingyoubot.browser;

/**
 * Markdown 视觉皮肤。
 *
 * <p>{@link #DEFAULT} 保持原有文档风格；其余皮肤通过 front matter 的
 * {@code skin} 字段启用，只改变视觉，不改变内容结构。</p>
 */
public enum MarkdownSkin {

    DEFAULT("default"),
    SAKURA("sakura"),
    CYBER("cyber"),
    TOUHOU("touhou");

    private final String key;

    MarkdownSkin(String key) {
        this.key = key;
    }

    public String key() {
        return this.key;
    }

    public boolean hasAssets() {
        return this != DEFAULT;
    }

    public static MarkdownSkin parse(String input) {
        if (input == null || input.isBlank()) {
            return DEFAULT;
        }
        return switch (input.trim().toLowerCase()) {
            case "sakura", "樱花", "粉色" -> SAKURA;
            case "cyber", "赛博", "霓虹", "科技" -> CYBER;
            case "touhou", "和风", "东方", "神社" -> TOUHOU;
            default -> DEFAULT;
        };
    }
}
