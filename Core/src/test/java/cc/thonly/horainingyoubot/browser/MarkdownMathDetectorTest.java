package cc.thonly.horainingyoubot.browser;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownMathDetectorTest {

    @Test
    void detectsRealFormulas() {
        assertTrue(MarkdownMathDetector.hasMath("$E=mc^2$"));
        assertTrue(MarkdownMathDetector.hasMath("$x$"));
        assertTrue(MarkdownMathDetector.hasMath("$a + b$"));
        assertTrue(MarkdownMathDetector.hasMath("$$\\sum_{i=1}^{n} x_i$$"));
        assertTrue(MarkdownMathDetector.hasMath("文本中的 $f(x) = x^2$ 公式"));
    }

    @Test
    void ignoresCurrencyPairs() {
        assertFalse(MarkdownMathDetector.hasMath("$100 到 $200"));
        assertFalse(MarkdownMathDetector.hasMath("价格 $100，折扣 $80"));
        assertFalse(MarkdownMathDetector.hasMath("预算 $500 元，实际 $480 元"));
    }

    @Test
    void ignoresSingleDollarAndPureNumbers() {
        assertFalse(MarkdownMathDetector.hasMath("$100"));
        assertFalse(MarkdownMathDetector.hasMath("$5$"));
        assertFalse(MarkdownMathDetector.hasMath("$ 100 $"));
        assertFalse(MarkdownMathDetector.hasMath("普通文本"));
    }

    @Test
    void ignoresChineseTextWithoutMathSymbols() {
        assertFalse(MarkdownMathDetector.hasMath("$你好$"));
        assertFalse(MarkdownMathDetector.hasMath("$这是一段说明$"));
    }
}
