package cc.thonly.horainingyoubot.browser;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.Proxy;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Playwright / Chromium 生命周期管理。
 *
 * <p>修复点：原实现在构造函数里直接创建 Playwright 并启动 Chromium，
 * 一旦本机没有安装浏览器，<b>整个应用会在 Bean 初始化阶段启动失败</b>。
 * 现改为懒加载：首次真正需要截图时才启动浏览器，失败时抛出明确异常，
 * 由调用方（命令执行层）捕获，不影响其它功能。</p>
 */
@Slf4j
@Component
public class PlaywrightManager {

    private final Object lock = new Object();

    private volatile Playwright playwright;
    private volatile Browser browser;
    private volatile boolean available = true;

    /** 预热浏览器，失败只记录日志。 */
    public void warmUp() {
        try {
            this.browser();
        } catch (RuntimeException e) {
            log.warn("Chromium 预热失败，依赖截图的功能将不可用：{}", e.getMessage());
        }
    }

    public boolean isAvailable() {
        return this.available;
    }

    private Browser browser() {
        if (this.browser != null && this.browser.isConnected()) {
            return this.browser;
        }
        synchronized (this.lock) {
            if (this.browser != null && this.browser.isConnected()) {
                return this.browser;
            }
            if (!this.available) {
                throw new IllegalStateException("Chromium 不可用，请先执行 `mvn exec:java -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args=install` 或 `playwright install chromium`");
            }
            try {
                if (this.playwright == null) {
                    this.playwright = Playwright.create();
                }
                this.browser = this.playwright.chromium().launch(
                        new BrowserType.LaunchOptions().setHeadless(true)
                );
                log.info("Chromium 已启动");
                return this.browser;
            } catch (RuntimeException e) {
                this.available = false;
                log.error("启动 Chromium 失败", e);
                throw new IllegalStateException("启动 Chromium 失败：" + e.getMessage(), e);
            }
        }
    }

    public Page newPage() {
        BrowserContext context = this.browser().newContext(
                new Browser.NewContextOptions()
                        .setDeviceScaleFactor(2.5)
                        .setJavaScriptEnabled(false)
        );
        return context.newPage();
    }

    /**
     * 创建一个开启 JavaScript 的页面。
     *
     * <p>Markdown 渲染需要用 JS 做代码高亮；其余截图场景继续使用
     * {@link #newPage()}，避免执行页面里的未知脚本。</p>
     */
    public Page newPageWithScript() {
        BrowserContext context = this.browser().newContext(
                new Browser.NewContextOptions()
                        .setDeviceScaleFactor(2.5)
                        .setJavaScriptEnabled(true)
        );
        return context.newPage();
    }

    public Page newPageWithProxy(Proxy proxy) {
        BrowserContext context = this.browser().newContext(
                new Browser.NewContextOptions()
                        .setProxy(proxy)
                        .setDeviceScaleFactor(2.5)
                        .setJavaScriptEnabled(false)
        );
        return context.newPage();
    }

    @PreDestroy
    public void close() {
        synchronized (this.lock) {
            try {
                if (this.browser != null) {
                    this.browser.close();
                }
            } catch (RuntimeException e) {
                log.debug("关闭浏览器失败", e);
            }
            try {
                if (this.playwright != null) {
                    this.playwright.close();
                }
            } catch (RuntimeException e) {
                log.debug("关闭 Playwright 失败", e);
            }
            this.browser = null;
            this.playwright = null;
        }
    }
}
