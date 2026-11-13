package cc.thonly.horainingyoubot.browser;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 判断 Markdown 内容是否真的包含数学公式。
 *
 * <p>直接检测 {@code $} 会把「$100 到 $200」这类金额误判成公式，
 * 从而无谓地加载 2 MB 的 MathJax。这里只认成对、且内容确实像公式的写法：</p>
 * <ul>
 *   <li>开头 {@code $} 后不能是空白，结尾 {@code $} 前不能是空白；</li>
 *   <li>结尾 {@code $} 后不能紧跟数字（排除「$100 到 $200」）；</li>
 *   <li>内容不能是纯数字（视为金额）；</li>
 *   <li>含中文但不含任何数学符号的，不视为公式。</li>
 * </ul>
 */
public final class MarkdownMathDetector {

    /** 独立公式 $$...$$ */
    private static final Pattern DISPLAY = Pattern.compile("\\$\\$[\\s\\S]{1,4000}?\\$\\$");

    /**
     * 行内公式 $...$：不允许跨行、不允许开头空白、结尾 $ 后不能是数字。
     */
    private static final Pattern INLINE = Pattern.compile(
            "(?<![\\\\$])\\$(?!\\s)([^$\\n]{1,200}?)(?<!\\s)\\$(?!\\d)");

    /** 数学符号或 LaTeX 命令特征。 */
    private static final Pattern MATH_HINT = Pattern.compile("[\\\\^_=+\\-*/<>(){}\\[\\]]");

    private static final Pattern HAN = Pattern.compile("\\p{IsHan}");

    private MarkdownMathDetector() {
    }

    public static boolean hasMath(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        if (DISPLAY.matcher(text).find()) {
            return true;
        }
        Matcher matcher = INLINE.matcher(text);
        while (matcher.find()) {
            if (looksLikeMath(matcher.group(1).trim())) {
                return true;
            }
        }
        return false;
    }

    private static boolean looksLikeMath(String content) {
        if (content.isEmpty()) {
            return false;
        }
        // 纯数字更可能是金额
        if (content.chars().allMatch(Character::isDigit)) {
            return false;
        }
        boolean hasHint = MATH_HINT.matcher(content).find();
        boolean hasHan = HAN.matcher(content).find();
        // 中文文案里夹了两个 $ 的情况，没有数学符号就不算公式
        if (hasHan && !hasHint) {
            return false;
        }
        return hasHint || content.codePoints().anyMatch(Character::isLetterOrDigit);
    }
}
