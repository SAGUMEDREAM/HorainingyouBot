package cc.thonly.horainingyoubot.browser;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownSceneTest {

    @Test
    void appliesSkinFrontMatter() {
        String html = MarkdownRenderer.renderDocument(MarkdownScene.RANK.apply("## 余额排行榜"));
        assertTrue(html.contains("data-skin=\"cyber\""));
        assertFalse(html.contains("## 余额排行榜"), "front matter 不应残留在正文里");
    }

    @Test
    void keepsExistingFrontMatter() {
        String source = "---\nskin: sakura\n---\n# 标题";
        assertEquals(source, MarkdownScene.GALLERY.apply(source));
    }

    @Test
    void handlesListAndBlankInput() {
        String html = MarkdownRenderer.renderDocument(
                MarkdownScene.SIGN.apply(List.of("## 签到月历", "", "| 一 | 二 |")));
        assertTrue(html.contains("data-skin=\"sakura\""));

        assertEquals("", MarkdownScene.HELP.apply((String) null));
        assertEquals("  ", MarkdownScene.HELP.apply("  "));
    }
}
