package cc.thonly.horainingyoubot.browser;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 渲染链路冒烟测试（需要本机已安装 Chromium）。
 *
 * <p>默认跳过，使用 {@code -Dmarkdown.smoke=true} 运行，
 * 产物保存到 {@code build/markdown-sample.png} 便于人工检查。</p>
 */
class MarkdownRenderSmokeTest {

    private static final String SAMPLE = """
            # 本周群战报

            本周共有 **12** 位活跃成员，累计发言 356 条。

            | 排名 | 成员 | 发言 | 余额 |
            | --- | --- | --- | --- |
            | 1 | 灵梦 | 88 | 12,300 円 |
            | 2 | 魔理沙 | 76 | 9,800 円 |
            | 3 | 咲夜 | 61 | 15,200 円 |

            > 提示：连续签到 7 天可额外获得 888 円。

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

            更多请见 https://example.com 。
            """;

    @Test
    void renderSampleToPng() throws Exception {
        Assumptions.assumeTrue("true".equalsIgnoreCase(System.getenv("MARKDOWN_SMOKE")),
                "设置环境变量 MARKDOWN_SMOKE=true 才执行渲染冒烟测试");

        Path output = Path.of("build", "markdown-sample.png");
        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch(
                    new BrowserType.LaunchOptions().setHeadless(true));
            try {
                BrowserContext context = browser.newContext(
                        new Browser.NewContextOptions()
                                .setDeviceScaleFactor(2.5)
                                .setJavaScriptEnabled(true));
                Page page = context.newPage();
                page.setDefaultTimeout(15_000);
                page.setContent(MarkdownRenderer.renderDocument(SAMPLE));
                page.waitForFunction("document.body.dataset.rendered === '1'", null,
                        new Page.WaitForFunctionOptions().setTimeout(5_000));
                byte[] png = page.locator("body")
                        .screenshot(new Locator.ScreenshotOptions().setTimeout(15_000));
                Files.createDirectories(output.getParent());
                Files.write(output, png);
                assertTrue(png.length > 10_000);
            } finally {
                browser.close();
            }
        }
    }
}
