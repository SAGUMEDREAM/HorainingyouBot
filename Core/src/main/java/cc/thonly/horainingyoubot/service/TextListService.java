package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.cache.LocalCacheService;
import cc.thonly.horainingyoubot.data.TextListCategory;
import cc.thonly.horainingyoubot.data.db.TextListEntry;
import cc.thonly.horainingyoubot.repository.TextListEntryRepository;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 文本列表读写服务：数据库为唯一数据源，进程内缓存 5 分钟。
 *
 * <p>所有写操作走 {@link DatabaseWriter} 串行化，避免 SQLite 写锁争用；
 * 写入后立即失效对应分类的缓存，保证后台修改能被机器人及时看到。</p>
 */
@Service
public class TextListService {

    private static final Duration CACHE_TTL = Duration.ofMinutes(5);
    private static final int MAX_VALUE_LENGTH = 512;

    private final TextListEntryRepository repository;
    private final LocalCacheService cache;
    private final DatabaseWriter databaseWriter;

    public TextListService(TextListEntryRepository repository,
                           LocalCacheService cache,
                           DatabaseWriter databaseWriter) {
        this.repository = repository;
        this.cache = cache;
        this.databaseWriter = databaseWriter;
    }

    @SuppressWarnings("unchecked")
    public List<String> values(TextListCategory category) {
        Object cached = this.cache.getOrLoad(cacheKey(category), CACHE_TTL,
                () -> this.repository.findValuesByCategory(category.key()));
        if (cached == null) {
            return List.of();
        }
        return List.copyOf((List<String>) cached);
    }

    public void add(TextListCategory category, String value) {
        String normalized = normalize(value);
        if (normalized.isEmpty()) {
            return;
        }
        this.databaseWriter.write(() -> {
            if (!this.repository.existsByCategoryAndValue(category.key(), normalized)) {
                this.repository.save(new TextListEntry(null, category.key(), normalized, LocalDateTime.now()));
            }
            return null;
        });
        this.invalidate(category);
    }

    /** 批量导入，返回实际新增条数。 */
    public int addAll(TextListCategory category, Collection<String> values) {
        List<String> normalized = values.stream()
                .map(TextListService::normalize)
                .filter(value -> !value.isEmpty())
                .distinct()
                .toList();
        if (normalized.isEmpty()) {
            return 0;
        }
        int added = this.databaseWriter.write(() -> {
            int count = 0;
            for (String value : normalized) {
                if (!this.repository.existsByCategoryAndValue(category.key(), value)) {
                    this.repository.save(new TextListEntry(null, category.key(), value, LocalDateTime.now()));
                    count++;
                }
            }
            return count;
        });
        this.invalidate(category);
        return added;
    }

    public boolean remove(long id) {
        TextListEntry entry = this.repository.findById(id).orElse(null);
        if (entry == null) {
            return false;
        }
        this.databaseWriter.write(() -> this.repository.deleteById(id));
        this.invalidate(TextListCategory.fromKey(entry.getCategory()));
        return true;
    }

    public long clear(TextListCategory category) {
        long deleted = this.databaseWriter.write(() -> this.repository.deleteByCategory(category.key()));
        this.invalidate(category);
        return deleted;
    }

    public void invalidate(TextListCategory category) {
        this.cache.delete(cacheKey(category));
    }

    /** 管理面板快照：分类元数据与条目一起返回。 */
    public List<CategorySnapshot> snapshot() {
        List<CategorySnapshot> result = new ArrayList<>();
        for (TextListCategory category : TextListCategory.values()) {
            List<EntryView> entries = new ArrayList<>();
            for (TextListEntry entry : this.repository.findByCategoryOrderByIdAsc(category.key())) {
                entries.add(new EntryView(entry.getId(), entry.getValue(),
                        entry.getCreatedAt() == null ? null : entry.getCreatedAt().toString()));
            }
            result.add(new CategorySnapshot(category.key(), category.label(),
                    category.description(), entries));
        }
        return result;
    }

    private static String cacheKey(TextListCategory category) {
        return "text-list:" + category.key();
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String normalized = value.trim();
        if (normalized.length() > MAX_VALUE_LENGTH) {
            throw new IllegalArgumentException("单条内容不能超过 " + MAX_VALUE_LENGTH + " 个字符");
        }
        return normalized;
    }

    public record EntryView(Long id, String value, String createdAt) {
    }

    public record CategorySnapshot(String key, String label, String description,
                                   List<EntryView> entries) {
    }
}
