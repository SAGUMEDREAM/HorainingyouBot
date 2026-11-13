package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.db.MessageStat;
import cc.thonly.horainingyoubot.repository.MessageStatRepository;
import cc.thonly.horainingyoubot.util.TimeUtils;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 群发言统计。
 *
 * <p>每条消息只做一次内存自增，由后台线程每 60 秒批量落库，
 * 避免高频消息把 SQLite 写锁打满。查询时会把尚未落库的内存值合并进来。</p>
 */
@Service
public class MessageStatService {

    private static final Logger LOG = LoggerFactory.getLogger(MessageStatService.class);
    private static final long FLUSH_INTERVAL_SECONDS = 60;

    @Autowired
    MessageStatRepository repository;

    @Autowired
    DatabaseWriter databaseWriter;

    private final ConcurrentHashMap<StatKey, AtomicInteger> buffer = new ConcurrentHashMap<>();
    private final Object flushLock = new Object();
    private ScheduledExecutorService flusher;

    @PostConstruct
    public void start() {
        this.flusher = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "message-stat-flusher");
            thread.setDaemon(true);
            return thread;
        });
        this.flusher.scheduleAtFixedRate(this::flushQuietly,
                FLUSH_INTERVAL_SECONDS, FLUSH_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    @PreDestroy
    public void stop() {
        if (this.flusher != null) {
            this.flusher.shutdownNow();
        }
        this.flushQuietly();
    }

    /** 记录一条群消息。 */
    public void record(Long groupId, Long userId) {
        if (groupId == null || userId == null) {
            return;
        }
        StatKey key = new StatKey(groupId, userId, TimeUtils.today());
        this.buffer.computeIfAbsent(key, ignored -> new AtomicInteger()).incrementAndGet();
    }

    /** 把内存计数写入数据库。 */
    public void flush() {
        Map<StatKey, Integer> snapshot = new HashMap<>();
        synchronized (this.flushLock) {
            for (Map.Entry<StatKey, AtomicInteger> entry : this.buffer.entrySet()) {
                int value = entry.getValue().getAndSet(0);
                if (value > 0) {
                    snapshot.put(entry.getKey(), value);
                }
            }
            this.buffer.entrySet().removeIf(entry -> entry.getValue().get() == 0);
        }
        if (snapshot.isEmpty()) {
            return;
        }
        this.databaseWriter.write(() -> {
            for (Map.Entry<StatKey, Integer> entry : snapshot.entrySet()) {
                StatKey key = entry.getKey();
                MessageStat stat = this.repository
                        .findByGroupIdAndUserIdAndStatDate(key.groupId(), key.userId(), key.date())
                        .orElseGet(() -> new MessageStat(key.groupId(), key.userId(), key.date(), 0));
                stat.add(entry.getValue());
                this.repository.save(stat);
            }
            return snapshot.size();
        });
    }

    private void flushQuietly() {
        try {
            this.flush();
        } catch (Exception e) {
            LOG.warn("发言统计落库失败，将在下个周期重试：{}", e.getMessage());
        }
    }

    /**
     * 排行榜。
     *
     * @param groupId 群号；为 {@code null} 时统计全部群
     */
    public List<RankEntry> top(Long groupId, Period period, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        LocalDate to = TimeUtils.today();
        LocalDate from = period.start(to);

        Map<Long, Long> totals = new LinkedHashMap<>();
        List<Object[]> rows = groupId == null
                ? this.repository.topGlobal(from, to, PageRequest.of(0, safeLimit))
                : this.repository.topByGroup(groupId, from, to, PageRequest.of(0, safeLimit));
        for (Object[] row : rows) {
            if (row[0] instanceof Number userId && row[1] instanceof Number total) {
                totals.merge(userId.longValue(), total.longValue(), Long::sum);
            }
        }

        // 合并尚未落库的内存计数
        synchronized (this.flushLock) {
            for (Map.Entry<StatKey, AtomicInteger> entry : this.buffer.entrySet()) {
                StatKey key = entry.getKey();
                if (key.date().isBefore(from) || key.date().isAfter(to)) {
                    continue;
                }
                if (groupId != null && !groupId.equals(key.groupId())) {
                    continue;
                }
                int pending = entry.getValue().get();
                if (pending > 0) {
                    totals.merge(key.userId(), (long) pending, Long::sum);
                }
            }
        }

        List<RankEntry> result = new ArrayList<>();
        totals.entrySet().stream()
                .sorted(Map.Entry.<Long, Long>comparingByValue().reversed())
                .limit(safeLimit)
                .forEach(entry -> result.add(new RankEntry(entry.getKey(), entry.getValue())));
        return result;
    }

    /** 用户某天的发言数（含内存值），用于每日任务等场景。 */
    public int countToday(Long groupId, Long userId) {
        LocalDate today = TimeUtils.today();
        int total = this.repository.findByGroupIdAndUserIdAndStatDate(groupId, userId, today)
                .map(stat -> stat.getCount() == null ? 0 : stat.getCount())
                .orElse(0);
        AtomicInteger pending = this.buffer.get(new StatKey(groupId, userId, today));
        return total + (pending == null ? 0 : pending.get());
    }

    public enum Period {
        DAY,
        WEEK,
        MONTH;

        public LocalDate start(LocalDate today) {
            return switch (this) {
                case DAY -> today;
                case WEEK -> today.with(DayOfWeek.MONDAY);
                case MONTH -> today.withDayOfMonth(1);
            };
        }
    }

    public record RankEntry(long userId, long count) {
    }

    private record StatKey(long groupId, long userId, LocalDate date) {
    }
}
