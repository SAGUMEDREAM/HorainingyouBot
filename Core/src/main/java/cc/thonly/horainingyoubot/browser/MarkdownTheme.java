package cc.thonly.horainingyoubot.browser;

/**
 * Markdown 渲染主题。
 */
public enum MarkdownTheme {

    LIGHT("light"),
    DARK("dark"),
    PAPER("paper");

    private final String key;

    MarkdownTheme(String key) {
        this.key = key;
    }

    public String key() {
        return this.key;
    }

    public boolean dark() {
        return this == DARK;
    }

    public static MarkdownTheme parse(String input) {
        if (input == null || input.isBlank()) {
            return LIGHT;
        }
        return switch (input.trim().toLowerCase()) {
            case "dark", "暗色", "夜间" -> DARK;
            case "paper", "纸质", "米色" -> PAPER;
            default -> LIGHT;
        };
    }
}
