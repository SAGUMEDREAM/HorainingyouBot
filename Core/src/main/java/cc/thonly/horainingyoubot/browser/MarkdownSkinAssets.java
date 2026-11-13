package cc.thonly.horainingyoubot.browser;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 皮肤资源加载器：皮肤 CSS 与内嵌字体。
 *
 * <p>字体以 base64 内联进 CSS，避免 {@code about:blank} 页面无法解析相对路径。</p>
 */
public final class MarkdownSkinAssets {

    private static final Logger LOG = LoggerFactory.getLogger(MarkdownSkinAssets.class);
    private static final String FONT_PATH = "/markdown/fonts/cute-title.woff2";

    private static volatile String sakuraCss;
    private static volatile String cyberCss;
    private static volatile String touhouCss;
    private static volatile String titleFontCss;

    private MarkdownSkinAssets() {
    }

    /** 皮肤样式（含字体），默认皮肤返回空字符串。 */
    public static String combinedCss(MarkdownSkin skin) {
        if (skin == null || !skin.hasAssets()) {
            return "";
        }
        String css = switch (skin) {
            case SAKURA -> sakuraCss();
            case CYBER -> cyberCss();
            case TOUHOU -> touhouCss();
            default -> "";
        };
        // 可爱标题字体只服务樱花皮肤，其余皮肤保持系统字体
        String font = skin == MarkdownSkin.SAKURA ? titleFontCss() : "";
        return font + css;
    }

    private static String sakuraCss() {
        if (sakuraCss == null) {
            sakuraCss = readText("/markdown/skins/sakura/skin.css");
        }
        return sakuraCss;
    }

    private static String cyberCss() {
        if (cyberCss == null) {
            cyberCss = readText("/markdown/skins/cyber/skin.css");
        }
        return cyberCss;
    }

    private static String touhouCss() {
        if (touhouCss == null) {
            touhouCss = readText("/markdown/skins/touhou/skin.css");
        }
        return touhouCss;
    }

    private static String titleFontCss() {
        if (titleFontCss != null) {
            return titleFontCss;
        }
        byte[] bytes = readBytes(FONT_PATH);
        if (bytes.length == 0) {
            titleFontCss = "";
            return titleFontCss;
        }
        String base64 = Base64.getEncoder().encodeToString(bytes);
        titleFontCss = "@font-face{font-family:'CuteTitle';"
                + "src:url(data:font/woff2;base64," + base64 + ") format('woff2');"
                + "font-weight:400;font-style:normal;font-display:block;}";
        return titleFontCss;
    }

    private static String readText(String path) {
        byte[] bytes = readBytes(path);
        return bytes.length == 0 ? "" : new String(bytes, StandardCharsets.UTF_8);
    }

    private static byte[] readBytes(String path) {
        try (InputStream in = MarkdownSkinAssets.class.getResourceAsStream(path)) {
            if (in == null) {
                LOG.warn("皮肤资源缺失：{}", path);
                return new byte[0];
            }
            return in.readAllBytes();
        } catch (Exception e) {
            LOG.warn("读取皮肤资源失败：{}", path, e);
            return new byte[0];
        }
    }
}
