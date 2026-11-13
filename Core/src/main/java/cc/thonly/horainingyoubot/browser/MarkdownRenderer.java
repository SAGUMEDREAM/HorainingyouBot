package cc.thonly.horainingyoubot.browser;

import com.vladsch.flexmark.ext.autolink.AutolinkExtension;
import com.vladsch.flexmark.ext.gfm.strikethrough.StrikethroughExtension;
import com.vladsch.flexmark.ext.gfm.tasklist.TaskListExtension;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.parser.Parser;

import java.util.List;

/**
 * Markdown → HTML 渲染器。
 *
 * <p>负责：GFM 扩展、资源内联、代码高亮初始化脚本。不依赖 Playwright，
 * 可以单独做单元测试。</p>
 */
public final class MarkdownRenderer {

    /** 资源占位符，避免使用 String.format 时被 CSS 中的 % 干扰。 */
    private static final String PLACEHOLDER_HIGHLIGHT_CSS = "/*__HLJS_CSS__*/";
    private static final String PLACEHOLDER_BASE_CSS = "/*__BASE_CSS__*/";
    private static final String PLACEHOLDER_EXTRA_CSS = "/*__EXTRA_CSS__*/";
    private static final String PLACEHOLDER_BODY = "<!--__BODY__-->";
    private static final String PLACEHOLDER_HIGHLIGHT_JS = "/*__HLJS_JS__*/";

    /**
     * 扩展必须同时注册到 Parser 与 HtmlRenderer：
     * 只注册 Parser 时节点能解析，但渲染阶段没有对应的渲染器，内容会变成空标签。
     */
    private static final List<com.vladsch.flexmark.util.misc.Extension> EXTENSIONS = List.of(
            TablesExtension.create(),
            StrikethroughExtension.create(),
            TaskListExtension.create(),
            AutolinkExtension.create());

    private static final Parser PARSER = Parser.builder()
            .extensions(EXTENSIONS)
            .build();

    private static final HtmlRenderer RENDERER = HtmlRenderer.builder()
            .extensions(EXTENSIONS)
            .build();

    private static final String TEMPLATE = """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8">
            <style>/*__HLJS_CSS__*/</style>
            <style>/*__BASE_CSS__*/</style>
            <style>/*__EXTRA_CSS__*/</style>
            </head>
            <body class="markdown-body">
            <!--__BODY__-->
            <script>/*__HLJS_JS__*/</script>
            <script>
            (function () {
              try {
                if (typeof hljs !== 'undefined') {
                  var blocks = document.querySelectorAll('pre code');
                  for (var i = 0; i < blocks.length; i++) {
                    var el = blocks[i];
                    try { hljs.highlightElement(el); } catch (e) {}
                    var match = (el.className || '').match(/language-([\\w+#.-]+)/);
                    var pre = el.closest ? el.closest('pre') : null;
                    if (pre && match) {
                      pre.setAttribute('data-language', match[1].toLowerCase());
                    }
                  }
                }
              } catch (e) {}
              requestAnimationFrame(function () {
                document.body.dataset.rendered = '1';
              });
            })();
            </script>
            </body>
            </html>
            """;

    private MarkdownRenderer() {
    }

    /** 只渲染正文片段，便于单元测试。 */
    public static String renderBody(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return "";
        }
        return RENDERER.render(PARSER.parse(markdown));
    }

    /** 渲染完整 HTML 文档，供 Playwright 截图。 */
    public static String renderDocument(String markdown) {
        return renderDocument(markdown, false);
    }

    public static String renderDocument(String markdown, boolean dark) {
        String body = renderBody(markdown);
        String highlightCss = MarkdownAssets.highlightCss(dark);
        return TEMPLATE
                .replace(PLACEHOLDER_HIGHLIGHT_CSS, highlightCss)
                .replace(PLACEHOLDER_BASE_CSS, MarkdownAssets.baseCss())
                .replace(PLACEHOLDER_EXTRA_CSS, MarkdownAssets.extraCss())
                .replace(PLACEHOLDER_BODY, body)
                .replace(PLACEHOLDER_HIGHLIGHT_JS, MarkdownAssets.highlightJs());
    }
}
