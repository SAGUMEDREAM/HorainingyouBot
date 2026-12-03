package cc.thonly.horainingyoubot.cache;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 本地缓存基础行为：TTL、自增、前缀失效与统计。
 */
class LocalCacheServiceTest {

    @Test
    void storesAndDeletesValues() {
        LocalCacheService cache = new LocalCacheService(100);

        cache.set("user:1", "灵梦");
        assertEquals("灵梦", cache.get("user:1"));
        assertEquals("灵梦", cache.get("user:1", String.class));
        assertTrue(cache.has("user:1"));

        assertTrue(cache.delete("user:1"));
        assertFalse(cache.has("user:1"));
        assertNull(cache.get("user:1"));
    }

    @Test
    void expiresAfterTtl() throws InterruptedException {
        LocalCacheService cache = new LocalCacheService(100);
        cache.set("session:1", "value", Duration.ofMillis(40));

        assertEquals(0, cache.ttlSeconds("session:1"));
        Thread.sleep(120);
        assertNull(cache.get("session:1"));
    }

    @Test
    void incrementsAtomically() {
        LocalCacheService cache = new LocalCacheService(100);
        cache.increment("counter", 2);
        cache.increment("counter", 3);

        assertEquals(5L, cache.get("counter", Long.class));
    }

    @Test
    void invalidatesByPrefix() {
        LocalCacheService cache = new LocalCacheService(100);
        cache.set("text-list:a", "1");
        cache.set("text-list:b", "2");
        cache.set("dashboard:groups", "3");

        assertEquals(2L, cache.deleteByPrefix("text-list:"));
        assertEquals(1, cache.keys(null).size());
        assertTrue(cache.has("dashboard:groups"));
    }

    @Test
    void exposesStatsAndEntryViews() {
        LocalCacheService cache = new LocalCacheService(10);
        cache.set("k1", "value");
        cache.get("k1");
        cache.get("missing");

        LocalCacheService.Stats stats = cache.stats();
        assertEquals(1L, stats.hits());
        assertEquals(1L, stats.misses());
        assertEquals(1L, stats.size());

        List<LocalCacheService.EntryView> entries = cache.entries("k", 10);
        assertEquals(1, entries.size());
        assertEquals("k1", entries.get(0).key());
        assertEquals("value", entries.get(0).preview());
    }
}
