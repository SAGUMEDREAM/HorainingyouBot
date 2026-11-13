package cc.thonly.horainingyoubot.dashboard;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageResultTest {

    private final List<Integer> all = IntStream.rangeClosed(1, 25).boxed().toList();

    @Test
    void slicesSecondPage() {
        PageResult<Integer> result = PageResult.of(this.all, 2, 10);
        assertEquals(25, result.total());
        assertEquals(2, result.page());
        assertEquals(10, result.size());
        assertEquals(List.of(11, 12, 13, 14, 15, 16, 17, 18, 19, 20), result.items());
    }

    @Test
    void clampsPageAndSize() {
        assertEquals(1, PageResult.normalizePage(0));
        assertEquals(200, PageResult.normalizeSize(10_000));
        PageResult<Integer> result = PageResult.of(this.all, -3, 200);
        assertEquals(1, result.page());
        assertEquals(25, result.items().size());
    }

    @Test
    void returnsEmptyWhenOutOfRange() {
        assertTrue(PageResult.of(this.all, 9, 10).items().isEmpty());
    }
}
