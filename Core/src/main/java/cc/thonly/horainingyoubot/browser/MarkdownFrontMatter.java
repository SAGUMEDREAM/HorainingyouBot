package cc.thonly.horainingyoubot.browser;

/**
 * Markdown 头部元信息。
 *
 * <pre>
 * ---
 * theme: dark
 * skin: sakura
 * title: 本周战报
 * footer: 2026-11-14 生成
 * ---
 * </pre>
 *
 * <p>只识别文件开头的一段 {@code ---} 块，不会影响正文中的分隔线。</p>
 */
public record MarkdownFrontMatter(
        MarkdownTheme theme,
        MarkdownSkin skin,
        String title,
        String footer,
        String body
) {

    public static MarkdownFrontMatter parse(String markdown) {
        String text = markdown == null ? "" : markdown.replace("\r\n", "\n");
        String trimmed = text.stripLeading();
        if (!trimmed.startsWith("---")) {
            return empty(text);
        }
        int firstLineEnd = trimmed.indexOf('\n');
        if (firstLineEnd < 0) {
            return empty(text);
        }
        String rest = trimmed.substring(firstLineEnd + 1);
        int end = rest.indexOf("\n---");
        if (end < 0) {
            return empty(text);
        }

        String header = rest.substring(0, end);
        String body = rest.substring(end + 4);
        if (body.startsWith("\n")) {
            body = body.substring(1);
        }

        MarkdownTheme theme = MarkdownTheme.LIGHT;
        MarkdownSkin skin = MarkdownSkin.DEFAULT;
        String title = "";
        String footer = "";
        for (String line : header.split("\n")) {
            String value = line.trim();
            if (value.isEmpty() || value.startsWith("#")) {
                continue;
            }
            int colon = value.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String key = value.substring(0, colon).trim().toLowerCase();
            String itemValue = value.substring(colon + 1).trim();
            switch (key) {
                case "theme" -> theme = MarkdownTheme.parse(itemValue);
                case "skin" -> skin = MarkdownSkin.parse(itemValue);
                case "title" -> title = itemValue;
                case "footer" -> footer = itemValue;
                default -> {
                    // 忽略未知字段，便于以后扩展
                }
            }
        }
        return new MarkdownFrontMatter(theme, skin, title, footer, body);
    }

    private static MarkdownFrontMatter empty(String body) {
        return new MarkdownFrontMatter(
                MarkdownTheme.LIGHT, MarkdownSkin.DEFAULT, "", "", body);
    }
}
