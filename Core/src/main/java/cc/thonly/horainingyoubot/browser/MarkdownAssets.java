package cc.thonly.horainingyoubot.browser;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Markdown 渲染所需的静态资源加载器。
 *
 * <p>所有资源都随 jar 打包在 classpath 中，渲染时直接内联进 HTML，
 * 不依赖任何外部 CDN，断网环境也能正常出图。</p>
 */
public final class MarkdownAssets {

    private static final Logger LOG = LoggerFactory.getLogger(MarkdownAssets.class);
    private static final String BASE_CSS_PATH = "/static/css/github-markdown.css";
    private static final String DIR = "/markdown/";

    private static volatile String baseCss;
    private static volatile String extraCss;
    private static volatile String highlightLightCss;
    private static volatile String highlightDarkCss;
    private static volatile String highlightJs;
    private static volatile String mathJaxJs;
    private static volatile String mermaidJs;

    private MarkdownAssets() {
    }

    public static String baseCss() {
        if (baseCss == null) {
            baseCss = read(BASE_CSS_PATH);
        }
        return baseCss;
    }

    public static String extraCss() {
        if (extraCss == null) {
            extraCss = read(DIR + "markdown-extra.css");
        }
        return extraCss;
    }

    public static String highlightCss(boolean dark) {
        if (dark) {
            if (highlightDarkCss == null) {
                highlightDarkCss = read(DIR + "highlight-github-dark.min.css");
            }
            return highlightDarkCss;
        }
        if (highlightLightCss == null) {
            highlightLightCss = read(DIR + "highlight-github.min.css");
        }
        return highlightLightCss;
    }

    public static String highlightJs() {
        if (highlightJs == null) {
            highlightJs = read(DIR + "highlight.min.js");
        }
        return highlightJs;
    }

    public static boolean hasHighlight() {
        return !highlightJs().isBlank() && !highlightCss(false).isBlank();
    }

    public static String mathJaxJs() {
        if (mathJaxJs == null) {
            mathJaxJs = read(DIR + "mathjax-tex-svg.min.js");
        }
        return mathJaxJs;
    }

    public static String mermaidJs() {
        if (mermaidJs == null) {
            mermaidJs = read(DIR + "mermaid.min.js");
        }
        return mermaidJs;
    }

    private static String read(String path) {
        try (InputStream in = MarkdownAssets.class.getResourceAsStream(path)) {
            if (in == null) {
                LOG.warn("Markdown 资源缺失：{}", path);
                return "";
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOG.warn("读取 Markdown 资源失败：{}", path, e);
            return "";
        }
    }
}
