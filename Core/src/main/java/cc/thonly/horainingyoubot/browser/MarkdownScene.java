package cc.thonly.horainingyoubot.browser;

import java.util.List;

/**
 * 常用页面的渲染场景。
 *
 * <p>固定页面（帮助、排行榜、签到月历等）不用各自手写 front matter，
 * 由场景统一决定主题和皮肤；内容自带 front matter 时保持原样，避免重复注入。</p>
 */
public enum MarkdownScene {

    /** 帮助与命令树：信息密度高，保持中性。 */
    HELP(MarkdownSkin.DEFAULT),
    /** 排行榜：深色霓虹，数字和序号徽章更醒目。 */
    RANK(MarkdownSkin.CYBER),
    /** 签到月历：樱花。 */
    SIGN(MarkdownSkin.SAKURA),
    /** 图鉴与收集类：和风。 */
    GALLERY(MarkdownSkin.TOUHOU),
    /** 运行状态与统计报表：纸质。 */
    STATUS(MarkdownTheme.PAPER, MarkdownSkin.DEFAULT),
    /** 每日任务与进度清单：樱花。 */
    TASK(MarkdownSkin.SAKURA),
    /** 成就与称号：和风。 */
    ACHIEVEMENT(MarkdownSkin.TOUHOU),
    /** 商店与道具列表：樱花。 */
    SHOP(MarkdownSkin.SAKURA);

    private final MarkdownTheme theme;
    private final MarkdownSkin skin;

    MarkdownScene(MarkdownSkin skin) {
        this(null, skin);
    }

    MarkdownScene(MarkdownTheme theme, MarkdownSkin skin) {
        this.theme = theme;
        this.skin = skin;
    }

    /** 给正文补上场景对应的 front matter。 */
    public String apply(String markdown) {
        if (markdown == null) {
            return "";
        }
        if (markdown.isBlank() || markdown.stripLeading().startsWith("---")) {
            return markdown;
        }
        StringBuilder header = new StringBuilder("---\n");
        if (this.theme != null) {
            header.append("theme: ").append(this.theme.key()).append('\n');
        }
        header.append("skin: ").append(this.skin.key()).append('\n');
        header.append("---\n");
        return header.append(markdown).toString();
    }

    public String apply(List<String> markdown) {
        return this.apply(String.join("\n", markdown));
    }
}
