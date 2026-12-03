package cc.thonly.horainingyoubot.cache;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.github.benmanes.caffeine.cache.stats.CacheStats;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 进程内缓存，提供接近 Redis 字符串接口的常用能力。
 *
 * <p>基于 Caffeine 实现，不依赖外部服务：
 * 支持按条目 TTL、容量淘汰、原子自增、前缀批量失效与命中统计。
 * 适合缓存数据库查询结果、远端接口快照、渲染结果等可重建数据。</p>
 */
@Service
public class LocalCacheService {

    public static final long DEFAULT_MAX_ENTRIES = 10_000L;

    private final long maximumSize;
    private final Cache<String, Entry> cache;

    public LocalCacheService(@Value("${bot.cache.maximum-size:10000}") long maximumSize) {
        this.maximumSize = Math.max(1L, maximumSize);
        this.cache = Caffeine.newBuilder()
                .maximumSize(this.maximumSize)
                .recordStats()
                .expireAfter(new Expiry<String, Entry>() {
                    @Override
                    public long expireAfterCreate(String key, Entry value, long currentTime) {
                        return value.ttlNanos();
                    }

                    @Override
                    public long expireAfterUpdate(String key, Entry value, long currentTime,
                                                  long currentDuration) {
                        return value.ttlNanos();
                    }

                    @Override
                    public long expireAfterRead(String key, Entry value, long currentTime,
                                                long currentDuration) {
                        return currentDuration;
                    }
                })
                .build();
    }

    /** 写入永不过期的值。 */
    public void set(String key, Object value) {
        this.set(key, value, null);
    }

    /** 写入带 TTL 的值；{@code ttl} 为 {@code null} 时永不过期。 */
    public void set(String key, Object value, Duration ttl) {
        this.cache.put(requireKey(key),
                new Entry(Objects.requireNonNull(value, "缓存值不能为 null"), toNanos(ttl), Instant.now()));
    }

    public Object get(String key) {
        Entry entry = this.cache.getIfPresent(requireKey(key));
        return entry == null ? null : entry.value();
    }

    public <T> T get(String key, Class<T> type) {
        Object value = this.get(key);
        return type.isInstance(value) ? type.cast(value) : null;
    }

    public boolean has(String key) {
        return this.cache.getIfPresent(requireKey(key)) != null;
    }

    /**
     * 读取缓存，缺失时用 loader 加载并写入。
     *
     * <p>Caffeine 保证同一 key 的加载是串行的，可避免缓存击穿。</p>
     */
    public Object getOrLoad(String key, Duration ttl, Supplier<?> loader) {
        Entry entry = this.cache.get(requireKey(key), k -> {
            Object loaded = loader.get();
            return loaded == null ? null : new Entry(loaded, toNanos(ttl), Instant.now());
        });
        return entry == null ? null : entry.value();
    }

    public boolean delete(String key) {
        String safeKey = requireKey(key);
        boolean existed = this.cache.getIfPresent(safeKey) != null;
        this.cache.invalidate(safeKey);
        return existed;
    }

    /** 按前缀批量失效，返回失效条数。 */
    public long deleteByPrefix(String prefix) {
        if (prefix == null || prefix.isEmpty()) {
            long size = this.cache.estimatedSize();
            this.cache.invalidateAll();
            return size;
        }
        Set<String> matched = this.cache.asMap().keySet().stream()
                .filter(key -> key.startsWith(prefix))
                .collect(Collectors.toSet());
        this.cache.invalidateAll(matched);
        return matched.size();
    }

    public long increment(String key, long delta) {
        return this.increment(key, delta, null);
    }

    /** 原子自增；键不存在时从 0 开始，TTL 为 {@code null} 时沿用当前条目的 TTL。 */
    public long increment(String key, long delta, Duration ttl) {
        Entry updated = this.cache.asMap().compute(requireKey(key), (k, current) -> {
            long base = 0;
            long ttlNanos = toNanos(ttl);
            Instant createdAt = Instant.now();
            if (current != null) {
                if (!(current.value() instanceof Number number)) {
                    throw new IllegalStateException("缓存值不是数字，无法自增：" + k);
                }
                base = number.longValue();
                if (ttl == null) {
                    ttlNanos = current.ttlNanos();
                    createdAt = current.createdAt();
                }
            }
            return new Entry(base + delta, ttlNanos, createdAt);
        });
        return ((Number) updated.value()).longValue();
    }

    /** 重置已有键的过期时间；键不存在时返回 {@code false}。 */
    public boolean expire(String key, Duration ttl) {
        Entry entry = this.cache.getIfPresent(requireKey(key));
        if (entry == null) {
            return false;
        }
        this.cache.put(key, new Entry(entry.value(), toNanos(ttl), Instant.now()));
        return true;
    }

    /** 剩余秒数；永不过期返回 {@code -1}，键不存在返回 {@code -2}。 */
    public long ttlSeconds(String key) {
        Entry entry = this.cache.getIfPresent(requireKey(key));
        if (entry == null) {
            return -2;
        }
        return remainingSeconds(entry);
    }

    public Set<String> keys(String prefix) {
        this.cache.cleanUp();
        return this.cache.asMap().keySet().stream()
                .filter(key -> prefix == null || prefix.isEmpty() || key.startsWith(prefix))
                .collect(Collectors.toUnmodifiableSet());
    }

    public void clear() {
        this.cache.invalidateAll();
        this.cache.cleanUp();
    }

    public Stats stats() {
        CacheStats stats = this.cache.stats();
        long requests = stats.hitCount() + stats.missCount();
        return new Stats(this.cache.estimatedSize(), this.maximumSize,
                stats.hitCount(), stats.missCount(), stats.evictionCount(),
                requests == 0 ? 0 : stats.hitRate());
    }

    /** 供管理面板展示的条目快照。 */
    public List<EntryView> entries(String prefix, int limit) {
        this.cache.cleanUp();
        int safeLimit = Math.max(1, Math.min(limit, 1000));
        List<EntryView> result = new ArrayList<>();
        this.cache.asMap().forEach((key, entry) -> {
            if (prefix == null || prefix.isEmpty() || key.startsWith(prefix)) {
                result.add(new EntryView(key, entry.value().getClass().getSimpleName(),
                        estimateBytes(entry.value()), remainingSeconds(entry), preview(entry.value())));
            }
        });
        result.sort(Comparator.comparing(EntryView::key));
        return result.size() <= safeLimit ? result : new ArrayList<>(result.subList(0, safeLimit));
    }

    private static String requireKey(String key) {
        return Objects.requireNonNull(key, "缓存键不能为 null");
    }

    private static long toNanos(Duration ttl) {
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            return Long.MAX_VALUE;
        }
        return ttl.toNanos();
    }

    private static long remainingSeconds(Entry entry) {
        if (entry.ttlNanos() == Long.MAX_VALUE) {
            return -1;
        }
        try {
            Instant expireAt = entry.createdAt().plusNanos(entry.ttlNanos());
            return Math.max(0, Duration.between(Instant.now(), expireAt).toSeconds());
        } catch (ArithmeticException e) {
            return -1;
        }
    }

    private static int estimateBytes(Object value) {
        if (value instanceof byte[] bytes) {
            return bytes.length;
        }
        if (value instanceof String text) {
            return text.getBytes(StandardCharsets.UTF_8).length;
        }
        if (value instanceof java.util.Map<?, ?> map) {
            return Math.max(1, map.size()) * 64;
        }
        if (value instanceof java.util.Collection<?> collection) {
            return Math.max(1, collection.size()) * 32;
        }
        return String.valueOf(value).getBytes(StandardCharsets.UTF_8).length;
    }

    private static String preview(Object value) {
        if (value instanceof byte[] bytes) {
            return "<二进制 " + bytes.length + " B>";
        }
        if (value instanceof java.util.Map<?, ?> map) {
            return "<Map " + map.size() + " 项>";
        }
        if (value instanceof java.util.Collection<?> collection) {
            return "<集合 " + collection.size() + " 项>";
        }
        String text = String.valueOf(value).replace('\n', ' ').replace('\r', ' ');
        return text.length() <= 80 ? text : text.substring(0, 80) + "…";
    }

    private record Entry(Object value, long ttlNanos, Instant createdAt) {
    }

    public record Stats(long size, long maximumSize, long hits, long misses,
                        long evictions, double hitRate) {
    }

    public record EntryView(String key, String type, int bytes, long ttlSeconds, String preview) {
    }
}
