package cc.thonly.horainingyoubot.browser;

import com.vladsch.flexmark.ext.autolink.AutolinkExtension;
import com.vladsch.flexmark.ext.gfm.strikethrough.StrikethroughExtension;
import com.vladsch.flexmark.ext.gfm.tasklist.TaskListExtension;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.misc.Extension;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown → HTML 渲染器。
 *
 * <p>负责：GFM 扩展、front matter、主题、提示卡转换、按需注入代码高亮 /
 * Mermaid / MathJax 资源。不依赖 Playwright，可以单独做单元测试。</p>
 */
public final class MarkdownRenderer {

    private static final String PLACEHOLDER_HIGHLIGHT_CSS = "/*__HLJS_CSS__*/";
    private static final String PLACEHOLDER_BASE_CSS = "/*__BASE_CSS__*/";
    private static final String PLACEHOLDER_EXTRA_CSS = "/*__EXTRA_CSS__*/";
    private static final String PLACEHOLDER_SKIN_CSS = "/*__SKIN_CSS__*/";
    private static final String PLACEHOLDER_THEME = "<!--__THEME__-->";
    private static final String PLACEHOLDER_SKIN = "<!--__SKIN__-->";
    private static final String PLACEHOLDER_HEADER = "<!--__HEADER__-->";
    private static final String PLACEHOLDER_FOOTER = "<!--__FOOTER__-->";
    private static final String PLACEHOLDER_BODY = "<!--__BODY__-->";
    private static final String PLACEHOLDER_HIGHLIGHT_JS = "/*__HLJS_JS__*/";
    private static final String PLACEHOLDER_MERMAID_JS = "/*__MERMAID_JS__*/";
    private static final String PLACEHOLDER_MATHJAX = "/*__MATHJAX__*/";

    /** GitHub Alerts：> [!NOTE] 等。 */
    private static final Pattern ALERT_PATTERN = Pattern.compile(
            "<blockquote>\\s*<p>\\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)]\\s*",
            Pattern.CASE_INSENSITIVE);

    /**
     * 扩展必须同时注册到 Parser 与 HtmlRenderer：
     * 只注册 Parser 时节点能解析，但渲染阶段没有对应的渲染器，内容会变成空标签。
     */
    private static final List<Extension> EXTENSIONS = List.of(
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

    private static final String MATHJAX_CONFIG = """
            <script>
            window.MathJax = {
              tex: { inlineMath: [['$', '$']], displayMath: [['$$', '$$']] },
              svg: { fontCache: 'global' },
              startup: { typeset: true }
            };
            </script>
            """;

    private static final String TEMPLATE = """
            <!DOCTYPE html>
            <html data-theme="<!--__THEME__-->" data-skin="<!--__SKIN__-->">
            <head>
            <meta charset="utf-8">
            <style>/*__HLJS_CSS__*/</style>
            <style>/*__BASE_CSS__*/</style>
            <style>/*__EXTRA_CSS__*/</style>
            <style>/*__SKIN_CSS__*/</style>
            </head>
            <body class="markdown-body" data-theme="<!--__THEME__-->" data-skin="<!--__SKIN__-->">
            <div class="md-canvas">
            <div class="md-decor" aria-hidden="true">
            <span class="petal p1"></span>
            <span class="petal p2"></span>
            <span class="petal p3"></span>
            <span class="petal p4"></span>
            <span class="petal p5"></span>
            <span class="petal p6"></span>
            </div>
            <header class="md-header"><!--__HEADER__--></header>
            <!--__BODY__-->
            <footer class="md-footer"><!--__FOOTER__--></footer>
            </div>
            <script>/*__HLJS_JS__*/</script>
            /*__MERMAID_JS__*/
            /*__MATHJAX__*/
            <script>
            (async function () {
              // 粗略估算文本宽度：中文按 2、其余按 1，用于表格列宽分配
              function textWeight(text) {
                var s = (text || '').trim();
                var total = 0;
                for (var i = 0; i < s.length; i++) {
                  total += s.charCodeAt(i) > 255 ? 2 : 1;
                }
                return total;
              }

              try {
                if (typeof hljs !== 'undefined') {
                  var blocks = document.querySelectorAll('pre code');
                  for (var i = 0; i < blocks.length; i++) {
                    var el = blocks[i];
                    if (el.classList && (el.classList.contains('language-mermaid') || el.classList.contains('language-progress'))) { continue; }
                    try { hljs.highlightElement(el); } catch (e) {}
                    var match = (el.className || '').match(/language-([\\w+#.-]+)/);
                    var pre = el.closest ? el.closest('pre') : null;
                    if (pre && match) { pre.setAttribute('data-language', match[1].toLowerCase()); }
                  }
                }
              } catch (e) {}

              // 纯数字 / 金额列自动右对齐，避免个位数与五位数参差不齐
              try {
                var tables = document.querySelectorAll('table');
                for (var t = 0; t < tables.length; t++) {
                  var table = tables[t];
                  var rows = table.querySelectorAll('tbody tr');
                  if (!rows.length) { continue; }
                  var colCount = rows[0].children.length;

                  // 统一表格宽度后，按内容长度分配列宽，避免 auto 布局把某一列撑得过宽
                  try {
                    var weights = [];
                    var headRow = table.querySelector('thead tr');
                    for (var w = 0; w < colCount; w++) {
                      var maxWeight = 1;
                      if (headRow && headRow.children[w]) {
                        maxWeight = Math.max(maxWeight, textWeight(headRow.children[w].textContent));
                      }
                      for (var wr = 0; wr < rows.length; wr++) {
                        var wc = rows[wr].children[w];
                        if (wc) { maxWeight = Math.max(maxWeight, textWeight(wc.textContent)); }
                      }
                      weights.push(maxWeight);
                    }
                    var totalWeight = 0;
                    for (var tw = 0; tw < weights.length; tw++) { totalWeight += weights[tw]; }
                    table.style.tableLayout = 'fixed';
                    for (var cw = 0; cw < colCount; cw++) {
                      var pct = Math.max(8, (weights[cw] / totalWeight) * 100);
                      if (headRow && headRow.children[cw]) {
                        headRow.children[cw].style.width = pct.toFixed(2) + '%';
                      }
                    }
                  } catch (e) {}

                  for (var c = 0; c < colCount; c++) {
                    var numeric = true;
                    var hasValue = false;
                    for (var r = 0; r < rows.length; r++) {
                      var cell = rows[r].children[c];
                      if (!cell) { numeric = false; break; }
                      var text = (cell.textContent || '').trim();
                      if (!text) { continue; }
                      hasValue = true;
                      if (!/^[+-]?[\\d,]+(?:\\.\\d+)?%?\\s*[円元次天分秒个只人条]?$/.test(text)) {
                        numeric = false;
                        break;
                      }
                    }
                    if (!numeric || !hasValue) { continue; }
                    for (var r2 = 0; r2 < rows.length; r2++) {
                      var target = rows[r2].children[c];
                      if (target) { target.style.textAlign = 'right'; }
                    }
                    var head = table.querySelector('thead tr');
                    if (head && head.children[c]) {
                      head.children[c].style.textAlign = 'right';
                    }
                  }
                }
              } catch (e) {}

              // 第一列是 1..N 连续数字时，渲染成圆形序号徽章
              try {
                for (var rt = 0; rt < tables.length; rt++) {
                  var rankTable = tables[rt];
                  var rankRows = rankTable.querySelectorAll('tbody tr');
                  if (rankRows.length < 2) { continue; }
                  var isRank = true;
                  for (var rr = 0; rr < rankRows.length; rr++) {
                    var firstCell = rankRows[rr].children[0];
                    if (!firstCell) { isRank = false; break; }
                    var rankText = (firstCell.textContent || '').trim();
                    if (!/^\\d+$/.test(rankText) || parseInt(rankText, 10) !== rr + 1) {
                      isRank = false;
                      break;
                    }
                  }
                  if (!isRank) { continue; }
                  for (var rb = 0; rb < rankRows.length; rb++) {
                    var rankCell = rankRows[rb].children[0];
                    var badge = document.createElement('span');
                    badge.className = 'rank-badge';
                    badge.textContent = String(rb + 1);
                    rankCell.textContent = '';
                    rankCell.appendChild(badge);
                    rankCell.style.textAlign = 'center';
                  }
                  var rankHead = rankTable.querySelector('thead tr');
                  if (rankHead && rankHead.children[0]) {
                    rankHead.children[0].style.textAlign = 'center';
                  }
                }
              } catch (e) {}

              // ```progress 代码块转成进度条：第一行 "75 可选标签"
              try {
                var progressBlocks = document.querySelectorAll('pre code.language-progress');
                for (var p = 0; p < progressBlocks.length; p++) {
                  var progressCode = progressBlocks[p];
                  var progressPre = progressCode.closest ? progressCode.closest('pre') : progressCode.parentNode;
                  if (!progressPre || !progressPre.parentNode) { continue; }
                  var progressText = (progressCode.textContent || '').trim();
                  var progressMatch = progressText.match(/^(\\d{1,3})(?:\\s+([\\s\\S]+))?$/);
                  var progressValue = progressMatch ? Math.min(100, parseInt(progressMatch[1], 10)) : 0;
                  var progressLabel = progressMatch && progressMatch[2] ? progressMatch[2].trim() : '';

                  var wrap = document.createElement('div');
                  wrap.className = 'md-progress';

                  var progressHead = document.createElement('div');
                  progressHead.className = 'md-progress-head';
                  var label = document.createElement('span');
                  label.className = 'md-progress-label';
                  label.textContent = progressLabel;
                  var value = document.createElement('span');
                  value.className = 'md-progress-value';
                  value.textContent = progressValue + '%';
                  progressHead.appendChild(label);
                  progressHead.appendChild(value);

                  var track = document.createElement('div');
                  track.className = 'md-progress-track';
                  var bar = document.createElement('div');
                  bar.className = 'md-progress-bar';
                  bar.style.width = progressValue + '%';
                  track.appendChild(bar);

                  wrap.appendChild(progressHead);
                  wrap.appendChild(track);
                  progressPre.parentNode.replaceChild(wrap, progressPre);
                }
              } catch (e) {}

              try {
                if (typeof mermaid !== 'undefined') {
                  var codes = document.querySelectorAll('pre code.language-mermaid');
                  for (var j = 0; j < codes.length; j++) {
                    var code = codes[j];
                    var pre = code.closest ? code.closest('pre') : code.parentNode;
                    var box = document.createElement('div');
                    box.className = 'mermaid';
                    box.textContent = code.textContent;
                    if (pre && pre.parentNode) { pre.parentNode.replaceChild(box, pre); }
                  }
                  if (document.querySelector('.mermaid')) {
                    var mermaidOptions = { startOnLoad: false };
                    if (document.body.dataset.skin === 'sakura') {
                      // 让流程图跟随樱花皮肤的粉色系
                      mermaidOptions.theme = 'base';
                      mermaidOptions.themeVariables = {
                        primaryColor: '#ffe3ee',
                        primaryBorderColor: '#ff9ec4',
                        primaryTextColor: '#4a3b42',
                        textColor: '#4a3b42',
                        nodeTextColor: '#4a3b42',
                        titleColor: '#c94c86',
                        lineColor: '#ff8fbd',
                        secondaryColor: '#e8f4ff',
                        tertiaryColor: '#fff7fb',
                        fontFamily: '"CuteTitle", "PingFang SC", "Microsoft YaHei", sans-serif',
                        fontSize: '15px'
                      };
                    } else if (document.body.dataset.skin === 'cyber') {
                      mermaidOptions.theme = 'dark';
                    } else if (document.body.dataset.skin === 'touhou') {
                      mermaidOptions.theme = 'base';
                      mermaidOptions.themeVariables = {
                        primaryColor: '#f4eee1',
                        primaryBorderColor: '#b3392e',
                        primaryTextColor: '#3d3529',
                        textColor: '#3d3529',
                        nodeTextColor: '#3d3529',
                        lineColor: '#b3392e',
                        secondaryColor: '#e9ddc6',
                        tertiaryColor: '#fdf9ef',
                        fontFamily: '"STKaiti", "KaiTi", "Songti SC", serif',
                        fontSize: '15px'
                      };
                    } else {
                      mermaidOptions.theme = document.body.dataset.theme === 'dark' ? 'dark' : 'default';
                    }
                    mermaid.initialize(mermaidOptions);
                    await mermaid.run({ querySelector: '.mermaid' });
                  }
                }
              } catch (e) {}

              try {
                var tries = 0;
                await new Promise(function (resolve) {
                  (function check() {
                    if (window.MathJax && MathJax.startup && MathJax.startup.promise) {
                      MathJax.startup.promise.then(resolve).catch(resolve);
                    } else if (++tries > 60) {
                      resolve();
                    } else {
                      setTimeout(check, 50);
                    }
                  })();
                });
              } catch (e) {}

              try { await document.fonts.ready; } catch (e) {}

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
        return convertAlerts(RENDERER.render(PARSER.parse(markdown)));
    }

    /** 渲染完整 HTML 文档，供 Playwright 截图。 */
    public static String renderDocument(String markdown) {
        return renderDocument(markdown, null);
    }

    /** 使用指定主题覆盖 front matter。 */
    public static String renderDocument(String markdown, MarkdownTheme override) {
        MarkdownFrontMatter meta = MarkdownFrontMatter.parse(markdown);
        MarkdownTheme theme = override == null ? meta.theme() : override;
        String source = meta.body();
        String body = renderBody(source);

        boolean dark = theme.dark() || meta.skin() == MarkdownSkin.CYBER;
        String header = meta.title().isBlank()
                ? ""
                : "<div class=\"md-title\">" + escapeHtml(meta.title()) + "</div>";
        String footer = meta.footer().isBlank()
                ? ""
                : "<span>" + escapeHtml(meta.footer()) + "</span>";

        // 只有内容真正用到时才注入大体积脚本，避免常规文档多背 4 MB
        boolean needMermaid = source.contains("```mermaid");
        boolean needMath = MarkdownMathDetector.hasMath(source);

        String mermaid = needMermaid
                ? "<script>" + MarkdownAssets.mermaidJs() + "</script>"
                : "";
        String mathJax = needMath
                ? MATHJAX_CONFIG + "<script>" + MarkdownAssets.mathJaxJs() + "</script>"
                : "";

        return TEMPLATE
                .replace(PLACEHOLDER_THEME, theme.key())
                .replace(PLACEHOLDER_SKIN, meta.skin().key())
                .replace(PLACEHOLDER_HEADER, header)
                .replace(PLACEHOLDER_FOOTER, footer)
                .replace(PLACEHOLDER_HIGHLIGHT_CSS, MarkdownAssets.highlightCss(dark))
                .replace(PLACEHOLDER_BASE_CSS, MarkdownAssets.baseCss())
                .replace(PLACEHOLDER_EXTRA_CSS, MarkdownAssets.extraCss())
                .replace(PLACEHOLDER_SKIN_CSS, MarkdownSkinAssets.combinedCss(meta.skin()))
                .replace(PLACEHOLDER_HIGHLIGHT_JS, MarkdownAssets.highlightJs())
                .replace(PLACEHOLDER_MERMAID_JS, mermaid)
                .replace(PLACEHOLDER_MATHJAX, mathJax)
                .replace(PLACEHOLDER_BODY, body);
    }

    /** 把 GitHub Alerts 语法转换成带样式的提示卡。 */
    private static String convertAlerts(String html) {
        Matcher matcher = ALERT_PATTERN.matcher(html);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String type = matcher.group(1).toLowerCase(Locale.ROOT);
            String label = switch (type) {
                case "tip" -> "技巧";
                case "important" -> "重要";
                case "warning" -> "注意";
                case "caution" -> "警告";
                default -> "提示";
            };
            matcher.appendReplacement(result,
                    "<blockquote class=\"md-alert md-alert-" + type + "\">"
                            + "<p class=\"md-alert-title\">" + label + "</p><p>");
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static String escapeHtml(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
