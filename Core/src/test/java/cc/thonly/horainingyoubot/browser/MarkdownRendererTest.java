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
}
