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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 渲染链路冒烟测试。
 *
 * <p>有 Chromium 时默认执行，并把生成的图片导出到 {@code build/samples}、{@code build/callers}，
 * 便于人工核对视觉效果；本机未安装 Chromium 时自动跳过。</p>
 */
class MarkdownRenderSmokeTest {

    private static final Path SAMPLE_DIR = Path.of("build", "samples");
    private static final Path CALLER_DIR = Path.of("build", "callers");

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
        prepareOutput(SAMPLE_DIR);
        try (Playwright playwright = Playwright.create()) {
            Browser browser = launchOrSkip(playwright);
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

    /**
     * 13 个 Markdown 调用方的截图回归。
     *
     * <p>每段样例按调用方实际拼接的 Markdown 复刻（含长昵称、满行表格、头像列），
     * 用于确认字号放大到 18px、画布收窄到 880px 后没有横向溢出、单元格挤压或图片加载失败。</p>
     */
    @Test
    void renderCallerRegression() throws Exception {
        prepareOutput(CALLER_DIR);

        try (Playwright playwright = Playwright.create()) {
            Browser browser = launchOrSkip(playwright);
            try {
                for (Map.Entry<String, String> entry : callerSamples().entrySet()) {
                    renderCaller(browser, entry.getKey(), entry.getValue(), CALLER_DIR);
                }
            } finally {
                browser.close();
            }
        }
    }

    /** 清掉上一轮导出的图片，避免新旧产物混在一起影响核对。 */
    private static void prepareOutput(Path directory) throws IOException {
        if (Files.isDirectory(directory)) {
            try (Stream<Path> files = Files.list(directory)) {
                for (Path file : files.toList()) {
                    Files.deleteIfExists(file);
                }
            }
        }
        Files.createDirectories(directory);
    }

    /** 本机没有安装 Chromium 时跳过测试，而不是让整个测试任务失败。 */
    private static Browser launchOrSkip(Playwright playwright) {
        try {
            return playwright.chromium().launch(
                    new BrowserType.LaunchOptions().setHeadless(true));
        } catch (RuntimeException e) {
            Assumptions.assumeTrue(false,
                    "未检测到 Playwright Chromium，跳过图片渲染测试：" + e.getMessage());
            return null;
        }
    }

    private static void renderCaller(Browser browser, String name, String source, Path output) throws Exception {
        BrowserContext context = browser.newContext(
                new Browser.NewContextOptions()
                        .setDeviceScaleFactor(2.5)
                        .setJavaScriptEnabled(true));
        try {
            Page page = context.newPage();
            page.setDefaultTimeout(20_000);
            page.setContent(MarkdownRenderer.renderDocument(source));
            page.waitForFunction("document.body.dataset.rendered === '1'", null,
                    new Page.WaitForFunctionOptions().setTimeout(10_000));

            @SuppressWarnings("unchecked")
            Map<String, Object> metrics = (Map<String, Object>) page.evaluate("""
                    (() => {
                      const cells = [];
                      document.querySelectorAll('td, th').forEach((cell) => {
                        if (cell.scrollWidth > cell.clientWidth + 1) {
                          cells.push((cell.textContent || '').trim().slice(0, 16));
                        }
                      });
                      const broken = [];
                      document.querySelectorAll('img').forEach((img) => {
                        if (!img.complete || img.naturalWidth === 0) {
                          broken.push((img.getAttribute('src') || '').slice(0, 40));
                        }
                      });
                      return {
                        overflowX: document.body.scrollWidth > document.body.clientWidth + 1,
                        cellOverflow: cells,
                        brokenImages: broken,
                        width: document.body.clientWidth,
                        height: document.body.scrollHeight
                      };
                    })()
                    """);

            int width = ((Number) metrics.get("width")).intValue();
            int height = ((Number) metrics.get("height")).intValue();
            System.out.printf("[caller] %-22s %4dx%-5d overflowX=%s cellOverflow=%s brokenImages=%s%n",
                    name, width, height, metrics.get("overflowX"),
                    metrics.get("cellOverflow"), metrics.get("brokenImages"));

            assertEquals(Boolean.FALSE, metrics.get("overflowX"), name + " 出现横向溢出");
            assertTrue(((java.util.List<?>) metrics.get("cellOverflow")).isEmpty(),
                    name + " 存在被挤压的单元格：" + metrics.get("cellOverflow"));
            assertTrue(((java.util.List<?>) metrics.get("brokenImages")).isEmpty(),
                    name + " 存在加载失败的图片：" + metrics.get("brokenImages"));
            // Chromium 单张截图上限约 16384px，2.5 倍缩放下正文不能超过 6500 CSS px
            assertTrue(height < 6500, name + " 图片过高：" + height);

            MarkdownSkin skin = MarkdownFrontMatter.parse(source).skin();
            // 皮肤带渐变背景，PNG 压缩率很差，改用 JPEG 控制体积
            Locator.ScreenshotOptions options = new Locator.ScreenshotOptions().setTimeout(20_000);
            if (skin.hasAssets()) {
                options.setType(ScreenshotType.JPEG).setQuality(90);
            }
            byte[] image = page.locator("body").screenshot(options);
            Files.write(output.resolve(name + (skin.hasAssets() ? ".jpg" : ".png")), image);
        } finally {
            context.close();
        }
    }

    private static Map<String, String> callerSamples() {
        Map<String, String> samples = new LinkedHashMap<>();

        samples.put("help-overview", """
                # 蓬莱人形Bot 帮助

                ### 内置与管理（9）

                * /help（别名：帮助）
                * /about
                * /os
                * /info（别名：查询）
                * /tree
                * /排行榜（别名：rank、leaderboard、排行）
                * /签到月历（别名：月历、sign-calendar）
                * /生成markdown
                * /群功能

                ### 基础功能（7）

                * /签到（别名：打卡）
                * /抽老婆（别名：抽卡）
                * /老婆图鉴（别名：wife-gallery、老婆图册）
                * /每日任务（别名：task、任务）
                * /成就（别名：achievement）
                * /成语接龙（别名：接龙）
                * /东方抽卡（别名：touhou-gacha、抽东方）

                ### 东方 Project（2）

                * /touhou（别名：东方）
                * /东方抽卡（别名：touhou-gacha）

                > /help <命令> 查看详情，/群功能 开关群功能
                """);

        samples.put("command-tree", """
                # 命令树

                * help #{command}
                * help 图片
                * help all
                * about
                * os
                * info
                * tree #{command}
                * 排行榜 #{type} #{mode}
                * 签到月历 #{month} #{mode}
                * 生成markdown #{source_code}
                * 群功能
                * 群功能 列表
                * 群功能 开启 #{feature}
                * 群功能 关闭 #{feature}
                * 签到
                * 抽老婆
                * 抽老婆 十连
                * 老婆图鉴 #{page}
                * 每日任务
                * 每日任务 领取 #{id}
                * 成就
                * 成就 领取 #{id}
                * 成语接龙
                * 成语接龙 开始
                * 成语接龙 结束
                * 东方抽卡 #{count}
                * 东方抽卡 图鉴
                * 余额
                * 转账 #{target} #{amount}
                * 商店
                * 商店 购买 #{item}
                * 背包
                * 使用 #{item}
                * 查歌 #{keyword}
                * 点歌 #{keyword}
                * b站解析 #{bvid|avid}
                * b站解析 下载 #{bvid|avid}
                * 宣发菜单
                * 宣发投稿
                * 重载宣发配置
                * 添加宣发黑名单 #{group_id}
                * 清空宣发缓存
                """);

        samples.put("leaderboard-balance", """
                ## 余额排行榜

                | 排名 | 成员 | QQ | 数值 |
                |---|---|---|---:|
                | 1 | 稀神灵梦 | 10001 | 1,234,567 円 |
                | 2 | 博丽灵梦 | 10002 | 987,654 円 |
                | 3 | 雾雨魔理沙 | 10003 | 876,543 円 |
                | 4 | 十六夜咲夜 | 10004 | 765,432 円 |
                | 5 | 帕秋莉·诺蕾姬 | 10005 | 654,321 円 |
                | 6 | 魂魄妖梦 | 10006 | 543,210 円 |
                | 7 | 西行寺幽幽子 | 10007 | 432,109 円 |
                | 8 | 八云紫 | 10008 | 321,098 円 |
                | 9 | 爱丽丝·玛格特罗伊德 | 10009 | 210,987 円 |
                | 10 | 蕾米莉亚·斯卡雷特 | 10010 | 109,876 円 |
                """);

        samples.put("leaderboard-faith", """
                ## 信仰排行榜

                | 排名 | 成员 | QQ | 数值 |
                |---|---|---|---:|
                | 1 | 稀神灵梦 | 10001 | Lv.12 / 3456 点 |
                | 2 | 博丽灵梦 | 10002 | Lv.11 / 3210 点 |
                | 3 | 雾雨魔理沙 | 10003 | Lv.10 / 2980 点 |
                | 4 | 十六夜咲夜 | 10004 | Lv.9 / 2765 点 |
                | 5 | 帕秋莉·诺蕾姬 | 10005 | Lv.8 / 2540 点 |
                | 6 | 魂魄妖梦 | 10006 | Lv.7 / 2310 点 |
                | 7 | 西行寺幽幽子 | 10007 | Lv.6 / 2088 点 |
                | 8 | 八云紫 | 10008 | Lv.5 / 1876 点 |
                | 9 | 爱丽丝·玛格特罗伊德 | 10009 | Lv.4 / 1654 点 |
                | 10 | 蕾米莉亚·斯卡雷特 | 10010 | Lv.3 / 1432 点 |
                """);

        samples.put("sign-calendar", """
                ## 2026年6月 签到月历

                | 一 | 二 | 三 | 四 | 五 | 六 | 日 |
                |---|---|---|---|---|---|---|
                | 1√ | 2√ | 3√ | 4× | 5√ | 6√ | 7√ |
                | 8√ | 9√ | 10× | 11× | 12√ | 13√ | 14○ |
                | 15· | 16· | 17· | 18· | 19· | 20· | 21· |
                | 22· | 23· | 24· | 25· | 26· | 27· | 28· |
                | 29· | 30· |  |  |  |  |  |

                √ 已签到　○ 今天　× 未签到　· 未到

                本月签到：8 天　连续签到：2 天
                """);

        String avatar = avatar();
        StringBuilder gallery = new StringBuilder("""
                ## 老婆图鉴（1/2）

                已收集 16 位

                | # | 头像 | 昵称 | QQ |
                |---|------|------|----|
                """);
        String[] names = {
                "博丽灵梦", "雾雨魔理沙", "十六夜咲夜", "帕秋莉·诺蕾姬",
                "魂魄妖梦", "西行寺幽幽子", "八云紫", "爱丽丝·玛格特罗伊德",
                "蕾米莉亚·斯卡雷特", "芙兰朵露·斯卡雷特", "射命丸文", "东风谷早苗"
        };
        for (int i = 0; i < names.length; i++) {
            gallery.append("| ").append(i + 1)
                    .append(" | ![](").append(avatar).append(")")
                    .append(" | ").append(names[i])
                    .append(" | ").append(10001 + i).append(" |\n");
        }
        gallery.append("\n使用 /老婆图鉴 <页码> 翻页");
        samples.put("wife-gallery", gallery.toString());

        samples.put("about", """
                ## 关于本项目
                * 网站：https://thonly.cc
                * 东方Project线下活动维基群：868256565
                * 中文东方社群信息聚合频道：589711336
                * 开发群：863842932
                * 开发/代码：稀神灵梦
                """);

        samples.put("os-status", """
                # 蓬莱人形Bot运行状况
                ## 系统信息
                CPU 型号：Intel(R) Core(TM) i7-12700H CPU @ 2.30GHz

                CPU 使用率：18.42%

                操作系统：Windows 11 (Windows 11) amd64

                开机时间：3天 7小时 24分钟 12秒

                内存: 已用 9.8/31.7 GB

                ### 磁盘使用情况
                * 磁盘 C:\\ 245.6/476.9 GB
                * 磁盘 D:\\ 612.3/931.5 GB
                """);

        samples.put("user-info", """
                ## 用户信息

                * 用户名: 稀神灵梦

                * 用户ID: 10001

                * 用户权限等级: 1

                * 用户余额: 12345.6
                """);

        samples.put("mc-status", """
                ## 服务器状态

                ![服务器图标](%s)

                主机地址：mc.example.com

                端口号：25565

                玩家数量：12/100

                版本：1.21.8(772)

                描述：一个东方主题的生存服务器
                """.formatted(avatar));

        samples.put("markdown-demo", """
                # 幻想乡周报

                本周 **12** 位成员参与，累计发言 356 条。

                | 排名 | 成员 | 发言 |
                | --- | --- | --- |
                | 1 | 灵梦 | 88 |
                | 2 | 魔理沙 | 76 |
                | 3 | 咲夜 | 61 |

                - [x] 每日任务已完成
                - [ ] 本周目标还差 3 天

                ```java
                System.out.println("幻想乡");
                ```
                """);

        samples.put("bilibili", """
                ## 【东方】幻想乡24小时日常 (AV12345678)

                ![Cover](%s)

                Uploader: 稀神灵梦

                Category: 游戏-单机游戏

                Upload Time: 2026-11-10 20:00:00

                Description:
                > 简介第一行，包含一些较长的描述文字用来检查引用块换行是否正常。
                > 简介第二行

                | Views | Danmaku | Likes | Coins | Favorites | Shares |
                |-------|---------|-------|-------|-----------|--------|
                | 1234567 | 23456 | 78901 | 45678 | 12345 | 6789 |
                """.formatted(avatar));

        samples.put("intelligence-menu", """
                ## 宣发菜单
                * /宣发投稿
                * /重载宣发配置
                * /添加宣发黑名单
                * /清空宣发缓存
                * /加入列表
                """);

        // 固定页面走场景预设，回归时同时验证皮肤与内容的组合效果
        Map<String, MarkdownScene> scenes = Map.of(
                "help-overview", MarkdownScene.HELP,
                "command-tree", MarkdownScene.HELP,
                "leaderboard-balance", MarkdownScene.RANK,
                "leaderboard-faith", MarkdownScene.RANK,
                "sign-calendar", MarkdownScene.SIGN,
                "wife-gallery", MarkdownScene.GALLERY,
                "os-status", MarkdownScene.STATUS);

        Map<String, String> result = new LinkedHashMap<>();
        samples.forEach((name, markdown) -> {
            MarkdownScene scene = scenes.get(name);
            result.put(name, scene == null ? markdown : scene.apply(markdown));
        });
        return result;
    }

    private static String avatar() {
        String svg = "<svg xmlns='http://www.w3.org/2000/svg' width='100' height='100'>"
                + "<rect width='100' height='100' fill='#f4a8c0'/>"
                + "<circle cx='50' cy='38' r='16' fill='#fff'/>"
                + "<rect x='22' y='62' width='56' height='26' rx='13' fill='#fff'/>"
                + "</svg>";
        return "data:image/svg+xml;base64,"
                + Base64.getEncoder().encodeToString(svg.getBytes(StandardCharsets.UTF_8));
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
        Files.write(SAMPLE_DIR.resolve(name + (skin ? ".jpg" : ".png")), image);
        assertTrue(image.length > 10_000);
        context.close();
    }
}
