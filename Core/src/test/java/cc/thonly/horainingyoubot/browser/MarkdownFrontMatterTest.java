package cc.thonly.horainingyoubot.browser;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownFrontMatterTest {

    @Test
    void parsesThemeTitleFooter() {
        MarkdownFrontMatter meta = MarkdownFrontMatter.parse("""
                ---
                theme: dark
                title: 本周战报
                footer: 2026-11-14 生成
                ---
                # 正文
                """);
        assertEquals(MarkdownTheme.DARK, meta.theme());
        assertEquals("本周战报", meta.title());
        assertEquals("2026-11-14 生成", meta.footer());
        assertTrue(meta.body().contains("# 正文"));
        assertFalse(meta.body().contains("theme: dark"));
    }

    @Test
    void withoutFrontMatterKeepsOriginal() {
        MarkdownFrontMatter meta = MarkdownFrontMatter.parse("# 标题\n\n正文");
        assertEquals(MarkdownTheme.LIGHT, meta.theme());
        assertEquals("", meta.title());
        assertTrue(meta.body().contains("# 标题"));
    }

    @Test
    void unknownThemeFallsBackToLight() {
        MarkdownFrontMatter meta = MarkdownFrontMatter.parse("""
                ---
                theme: neon
                ---
                hi
                """);
        assertEquals(MarkdownTheme.LIGHT, meta.theme());
    }

    @Test
    void chineseThemeAliases() {
        assertEquals(MarkdownTheme.DARK, MarkdownFrontMatter.parse("---\ntheme: 暗色\n---\nx").theme());
        assertEquals(MarkdownTheme.PAPER, MarkdownFrontMatter.parse("---\ntheme: 纸质\n---\nx").theme());
    }

    @Test
    void parsesSkin() {
        assertEquals(MarkdownSkin.SAKURA,
                MarkdownFrontMatter.parse("---\nskin: sakura\n---\nx").skin());
        assertEquals(MarkdownSkin.SAKURA,
                MarkdownFrontMatter.parse("---\nskin: 樱花\n---\nx").skin());
        assertEquals(MarkdownSkin.DEFAULT,
                MarkdownFrontMatter.parse("---\nskin: unknown\n---\nx").skin());
        assertEquals(MarkdownSkin.DEFAULT,
                MarkdownFrontMatter.parse("# 无 front matter").skin());
    }
}
