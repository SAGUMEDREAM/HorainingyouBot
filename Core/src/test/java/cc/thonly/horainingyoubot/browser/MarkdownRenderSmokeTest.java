package cc.thonly.horainingyoubot.browser;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.ScreenshotType;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 渲染链路冒烟测试（需要本机已安装 Chromium）。
 *
 * <p>默认跳过，设置环境变量 {@code MARKDOWN_SMOKE=true} 后运行，
 * 生成三套主题与樱花皮肤的样例图到 {@code build/} 便于人工检查。</p>
 */
class MarkdownRenderSmokeTest {

    private static final String SAMPLE = """
            ## 本周概览

            本周共有 **12** 位活跃成员，累计发言 356 条。

            | 排名 | 成员 | 发言 | 余额 |
            | --- | --- | --- | --- |
            | 1 | 灵梦 | 88 | 12,300 円 |
            | 2 | 魔理沙 | 76 | 9,800 円 |
            | 3 | 咲夜 | 61 | 15,200 円 |

            > [!TIP]
            > 连续签到 7 天可额外获得 888 円。

            > [!WARNING]
            > 抽卡有风险，请量力而行。

            - [x] 每日任务已完成
            - [ ] 本周目标还差 3 天

            ~~旧版规则已废弃~~

            ```java
            public class Hello {
                public static void main(String[] args) {
                    System.out.println("幻想乡");
                }
            }
            ```

            流程图：

            ```mermaid
            flowchart LR
              A[签到] --> B[获得円]
              B --> C[参与抽卡]
              C --> D[收集图鉴]
            ```

            行内公式 $E = mc^2$，独立公式：

            $$
            \\sum_{i=1}^{n} x_i = 100
            $$

            本周任务进度：

            ```progress
            75 连续签到
            ```

            ```progress
            32 东方图鉴收集
            ```

            更多请见 https://example.com 。
            """;

    @Test
    void renderSampleToPng() throws Exception {
        Assumptions.assumeTrue("true".equalsIgnoreCase(System.getenv("MARKDOWN_SMOKE")),
                "设置环境变量 MARKDOWN_SMOKE=true 才执行渲染冒烟测试");

        Files.createDirectories(Path.of("build"));
        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch(
                    new BrowserType.LaunchOptions().setHeadless(true));
            try {
                for (MarkdownTheme theme : MarkdownTheme.values()) {
                    renderToPng(browser, frontMatter(theme.key(), null) + SAMPLE,
                            "markdown-sample-" + theme.key());
                }
                renderToPng(browser, frontMatter("light", "sakura") + SAMPLE,
                        "markdown-sample-sakura");
                renderToPng(browser, frontMatter("light", "cyber") + SAMPLE,
                        "markdown-sample-cyber");
                renderToPng(browser, frontMatter("light", "touhou") + SAMPLE,
                        "markdown-sample-touhou");
            } finally {
                browser.close();
            }
        }
    }

    private static String frontMatter(String theme, String skin) {
        StringBuilder builder = new StringBuilder("---\n");
        builder.append("theme: ").append(theme).append('\n');
        if (skin != null) {
            builder.append("skin: ").append(skin).append('\n');
        }
        builder.append("title: 本周群战报\n");
        builder.append("footer: 2026-11-14 自动生成 · HorainingyouBot\n");
        builder.append("---\n");
        return builder.toString();
    }

    private static void renderToPng(Browser browser, String source, String name) throws Exception {
        BrowserContext context = browser.newContext(
                new Browser.NewContextOptions()
                        .setDeviceScaleFactor(2.5)
                        .setJavaScriptEnabled(true));
        Page page = context.newPage();
        page.setDefaultTimeout(20_000);
        page.setContent(MarkdownRenderer.renderDocument(source));
        page.waitForFunction("document.body.dataset.rendered === '1'", null,
                new Page.WaitForFunctionOptions().setTimeout(10_000));

        assertTrue(page.locator(".mermaid svg").count() >= 1, "Mermaid 未渲染：" + name);
        assertTrue(page.locator("mjx-container").count() >= 1, "MathJax 未渲染：" + name);

        Locator.ScreenshotOptions options = new Locator.ScreenshotOptions().setTimeout(20_000);
        boolean skin = name.contains("sakura") || name.contains("cyber") || name.contains("touhou");
        if (skin) {
            options.setType(ScreenshotType.JPEG).setQuality(90);
        }
        byte[] image = page.locator("body").screenshot(options);
        Files.write(Path.of("build", name + (skin ? ".jpg" : ".png")), image);
        assertTrue(image.length > 10_000);
        context.close();
    }
}
