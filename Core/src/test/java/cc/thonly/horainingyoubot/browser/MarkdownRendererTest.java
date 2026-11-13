package cc.thonly.horainingyoubot.browser;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownRendererTest {

    @Test
    void tablesRender() {
        String html = MarkdownRenderer.renderBody("""
                | 命令 | 说明 |
                | --- | --- |
                | /签到 | 每日签到 |
                """);
        assertTrue(html.contains("<table"));
        assertTrue(html.contains("<th"));
        assertTrue(html.contains("<td"));
    }

    @Test
    void taskListRendersCheckbox() {
        String html = MarkdownRenderer.renderBody("""
                - [x] 已完成
                - [ ] 未完成
                """);
        assertTrue(html.contains("type=\"checkbox\""));
        assertTrue(html.contains("task-list"));
    }

    @Test
    void strikethroughRendersDel() {
        String html = MarkdownRenderer.renderBody("~~已废弃~~");
        assertTrue(html.contains("<del>"));
    }

    @Test
    void autolinkRendersAnchor() {
        String html = MarkdownRenderer.renderBody("访问 https://example.com 查看");
        assertTrue(html.contains("<a href=\"https://example.com\""));
    }

    @Test
    void codeBlockKeepsLanguageClass() {
        String html = MarkdownRenderer.renderBody("""
                ```java
                int a = 1;
                ```
                """);
        assertTrue(html.contains("language-java"));
    }

    @Test
    void documentContainsHighlightPipeline() {
        String html = MarkdownRenderer.renderDocument("```java\nint a = 1;\n```");
        assertTrue(html.contains("hljs"));
        assertTrue(html.contains("dataset.rendered"));
        assertTrue(html.contains("markdown-body"));
    }

    @Test
    void emptyInputProducesEmptyBody() {
        assertTrue(MarkdownRenderer.renderBody("").isEmpty());
        assertTrue(MarkdownRenderer.renderBody(null).isEmpty());
    }

    @Test
    void alertBlockBecomesCard() {
        String html = MarkdownRenderer.renderBody("> [!WARNING]\n> 小心操作");
        assertTrue(html.contains("md-alert-warning"));
        assertTrue(html.contains("注意"));
    }

    @Test
    void frontMatterControlsThemeAndHeader() {
        String html = MarkdownRenderer.renderDocument("""
                ---
                theme: dark
                title: 本周战报
                footer: 自动生成
                ---
                # 正文
                """);
        assertTrue(html.contains("data-theme=\"dark\""));
        assertTrue(html.contains("md-title"));
        assertTrue(html.contains("本周战报"));
        assertTrue(html.contains("自动生成"));
        assertTrue(html.contains("正文"));
    }

    @Test
    void mermaidAndMathAreInjectedOnlyWhenUsed() {
        String plain = MarkdownRenderer.renderDocument("普通文本");
        String withMermaid = MarkdownRenderer.renderDocument("```mermaid\ngraph TD; A-->B;\n```");
        String withMath = MarkdownRenderer.renderDocument("$E=mc^2$");

        assertTrue(withMermaid.length() > plain.length() + 1_000_000);
        assertTrue(withMath.length() > plain.length() + 1_000_000);
        assertTrue(withMermaid.contains("globalThis.mermaid"));
        assertTrue(!plain.contains("globalThis.mermaid"));
    }

    @Test
    void currencyTextDoesNotInjectMathJax() {
        String plain = MarkdownRenderer.renderDocument("普通文本");
        String price = MarkdownRenderer.renderDocument("本次消费 $100 到 $200 元");
        assertTrue(price.length() - plain.length() < 10_000,
                "金额文本不应加载 MathJax");
    }

    @Test
    void sakuraSkinInjectsCanvasAndFont() {
        String html = MarkdownRenderer.renderDocument("---\nskin: sakura\n---\n# 标题");
        assertTrue(html.contains("data-skin=\"sakura\""));
        assertTrue(html.contains("md-canvas"));
        assertTrue(html.contains("CuteTitle"));
        assertTrue(html.length() > 1_000_000, "樱花皮肤应内联标题字体");
    }

    @Test
    void defaultSkinKeepsDocumentLayout() {
        String html = MarkdownRenderer.renderDocument("# 标题");
        assertTrue(html.contains("data-skin=\"default\""));
        assertTrue(!html.contains("font-family:'CuteTitle'"), "默认皮肤不应内联标题字体");
    }
}
