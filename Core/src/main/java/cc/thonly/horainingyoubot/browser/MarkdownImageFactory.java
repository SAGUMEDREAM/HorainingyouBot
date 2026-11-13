package cc.thonly.horainingyoubot.browser;


import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.ScreenshotType;
import com.microsoft.playwright.options.WaitUntilState;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class MarkdownImageFactory {

    @Autowired
    PlaywrightManager manager;

    public MarkdownImage render(List<String> markdowns) {
        return this.render(String.join("\n", markdowns));
    }

    public MarkdownImage render(Set<String> markdowns) {
        return this.render(String.join("\n", markdowns));
    }

    public MarkdownImage render(String markdownText) {
        MarkdownSkin skin = MarkdownFrontMatter.parse(markdownText).skin();
        String html = MarkdownRenderer.renderDocument(markdownText);

        byte[] bytes;
        // 代码高亮需要执行页面内联脚本，这里使用开启 JS 的页面
        Page page = this.manager.newPageWithScript();
        try {
            page.setDefaultTimeout(15_000);
            page.setContent(html, new Page.SetContentOptions()
                    .setWaitUntil(WaitUntilState.LOAD));
            try {
                // 等待高亮 / Mermaid / MathJax 完成；失败不影响排版，继续截图
                page.waitForFunction("document.body.dataset.rendered === '1'", null,
                        new Page.WaitForFunctionOptions().setTimeout(8_000));
            } catch (RuntimeException ignored) {
                // 忽略等待超时
            }

            Locator.ScreenshotOptions options = new Locator.ScreenshotOptions()
                    .setTimeout(15_000);
            // 皮肤带渐变背景，PNG 压缩率很差，改用 JPEG 控制图片体积
            if (skin.hasAssets()) {
                options.setType(ScreenshotType.JPEG).setQuality(90);
            }
            bytes = page.locator("body").screenshot(options);
        } finally {
            page.context().close();
        }

        return new MarkdownImage(markdownText, bytes);
    }
}