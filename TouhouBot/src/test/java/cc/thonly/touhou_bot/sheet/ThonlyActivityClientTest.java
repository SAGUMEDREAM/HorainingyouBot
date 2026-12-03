package cc.thonly.touhou_bot.sheet;

import cc.thonly.touhou_bot.data.THSearchResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * thonly.cc/excel HTML 解析测试（不访问网络）。
 */
class ThonlyActivityClientTest {

    private static final String FIXTURE = """
            <!DOCTYPE html>
            <html><body>
            <select id="thonly-year">
              <option value="2025">2025</option>
              <option value="2026" selected>2026</option>
              <option value="2027">2027</option>
            </select>
            <table class="thonly-excel" data-year="2026">
              <tbody>
                <tr data-id="199" data-category="tho">
                  <td>定档</td><td>江西THO4.5</td><td>江西省</td><td>2026/12/13</td><td>1057195011</td><td></td>
                </tr>
                <tr data-id="200" data-category="school">
                  <td>计划</td><td>西安高校例会</td><td>陕西省</td><td>待定</td><td>768716891</td><td></td>
                </tr>
                <tr data-id="201" data-category="thp">
                  <td>取消</td><td>已取消的茶会</td><td>北京市</td><td>2026/8/45</td><td>837427663</td><td></td>
                </tr>
              </tbody>
            </table>
            </body></html>
            """;

    @Test
    void parsesRowsAndYears() {
        ThonlyActivityClient.Page page = ThonlyActivityClient.parsePage(
                FIXTURE, 2026, System.currentTimeMillis());

        assertEquals(2026, page.year());
        assertEquals(3, page.years().size());
        assertEquals(3, page.results().size());

        THSearchResult first = page.results().get(0);
        assertEquals("199", first.getId());
        assertEquals("定档", first.getStatus());
        assertEquals("THO", first.getCategoryLabel());
        assertEquals("tho", first.getCategory());
        assertEquals(2026, first.getYear());
        assertTrue(first.getTimestamp() > 0);
        assertFalse(ThonlyActivityClient.isPending(first.getTime()));

        assertEquals("高校例会", page.results().get(1).getCategoryLabel());
        assertTrue(ThonlyActivityClient.isPending(page.results().get(1).getTime()));
        assertEquals(Long.MAX_VALUE, page.results().get(1).getTimestamp());
        assertTrue(ThonlyActivityClient.isPending(page.results().get(2).getTime()));
    }

    @Test
    void recognisesPendingDates() {
        assertTrue(ThonlyActivityClient.isPending(null));
        assertTrue(ThonlyActivityClient.isPending(""));
        assertTrue(ThonlyActivityClient.isPending("暂无"));
        assertTrue(ThonlyActivityClient.isPending("待定"));
        assertTrue(ThonlyActivityClient.isPending("2027清明假期（暂定）"));
        assertTrue(ThonlyActivityClient.isPending("2026/2/30"));
        assertFalse(ThonlyActivityClient.isPending("2026/12/1"));
        assertFalse(ThonlyActivityClient.isPending("2026.12.1"));
        assertFalse(ThonlyActivityClient.isPending("2026-12-01"));
    }

    @Test
    void mapsCategories() {
        assertEquals("THO", ThonlyActivityClient.categoryLabel("tho"));
        assertEquals("THP&茶会", ThonlyActivityClient.categoryLabel("THP"));
        assertEquals("高校例会", ThonlyActivityClient.categoryLabel("school"));
        assertEquals("Live&音乐会", ThonlyActivityClient.categoryLabel("live"));
        assertEquals("其他", ThonlyActivityClient.categoryLabel(null));
    }
}
