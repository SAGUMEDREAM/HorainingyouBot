package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.PlayerDataKeys;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.db.UserStats;
import cc.thonly.horainingyoubot.plugin.PluginScheduler;
import cc.thonly.horainingyoubot.repository.UserRepository;
import cc.thonly.horainingyoubot.repository.UserStatsRepository;
import cc.thonly.horainingyoubot.util.TimeUtils;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * 用户统计快照。
 *
 * <p>排行榜不能直接对 {@code customData} JSON 列排序，所以把可排序的指标
 * （余额、签到连签、信仰、老婆数）同步到 {@code user_stats} 表：</p>
 * <ul>
 *   <li>经济变更时由 {@code EconomyService} 在写事务内同步；</li>
 *   <li>老婆增减时由 {@code WifeServiceImpl} 同步；</li>
 *   <li>启动时全量回填一次，之后每 30 分钟兜底重建，防止外部插件直接改 CustomData 造成漂移。</li>
 * </ul>
 */
@Slf4j
@Service
public class UserStatsService {

    private static final long REBUILD_PERIOD_MINUTES = 30;

    @Autowired
    UserStatsRepository statsRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    DatabaseWriter databaseWriter;

    @Autowired
    PluginScheduler scheduler;

    @PostConstruct
    public void scheduleRebuild() {
        this.scheduler.scheduleAtFixedRate(this::rebuildSafely,
                REBUILD_PERIOD_MINUTES, REBUILD_PERIOD_MINUTES, TimeUnit.MINUTES);
    }

    /** 启动后异步回填，不阻塞主流程。 */
    public void rebuildAsync() {
        Thread.startVirtualThread(this::rebuildSafely);
    }

    public void rebuildSafely() {
        try {
            this.databaseWriter.write(this::rebuildLocked);
        } catch (Exception e) {
            log.error("重建用户统计失败", e);
        }
    }

    /** 必须在 {@link DatabaseWriter} 的写临界区 / 事务内调用。 */
    public void rebuildLocked() {
        for (User user : this.userRepository.findAll()) {
            this.syncLocked(user);
        }
    }

    /** 必须在 {@link DatabaseWriter} 的写临界区 / 事务内调用。 */
    public void syncLocked(User user) {
        if (user == null || user.getUserId() == null) {
            return;
        }
        UserStats stats = this.statsRepository.findById(user.getUserId())
                .orElseGet(() -> new UserStats(user.getUserId()));
        stats.setBalance(readDouble(user, PlayerDataKeys.MONEY));
        stats.setSignStreak(readInt(user, PlayerDataKeys.SIGN_STREAK));
        stats.setFaithLevel(readInt(user, PlayerDataKeys.FAITH_LEVEL));
        stats.setFaithValue(readInt(user, PlayerDataKeys.FAITH_VALUE));
        stats.setUpdatedAt(LocalDateTime.now(TimeUtils.zone()));
        this.statsRepository.save(stats);
    }

    /** 老婆数量来自独立表，由 WifeService 维护。 */
    public void syncWifeCountLocked(Long userId, int count) {
        if (userId == null) {
            return;
        }
        UserStats stats = this.statsRepository.findById(userId)
                .orElseGet(() -> new UserStats(userId));
        stats.setWifeCount(Math.max(0, count));
        stats.setUpdatedAt(LocalDateTime.now(TimeUtils.zone()));
        this.statsRepository.save(stats);
    }

    /** 管理命令直接改 CustomData 后，异步补一次统计。 */
    public void syncUserAsync(long userId) {
        Thread.startVirtualThread(() -> {
            try {
                this.databaseWriter.write(() ->
                        this.userRepository.findById(userId).ifPresent(this::syncLocked));
            } catch (Exception e) {
                log.warn("同步用户统计失败 userId={}", userId, e);
            }
        });
    }

    public Optional<UserStats> get(long userId) {
        return this.statsRepository.findById(userId);
    }

    public List<UserStats> topBalance(int limit) {
        return this.statsRepository.findByOrderByBalanceDesc(Limit.of(clamp(limit)));
    }

    public List<UserStats> topSignStreak(int limit) {
        return this.statsRepository.findByOrderBySignStreakDesc(Limit.of(clamp(limit)));
    }

    public List<UserStats> topFaith(int limit) {
        return this.statsRepository.findByOrderByFaithLevelDescFaithValueDesc(Limit.of(clamp(limit)));
    }

    public List<UserStats> topWifeCount(int limit) {
        return this.statsRepository.findByOrderByWifeCountDesc(Limit.of(clamp(limit)));
    }

    private static int clamp(int limit) {
        return Math.max(1, Math.min(50, limit));
    }

    private static double readDouble(User user, String key) {
        Object value = user.getCustomData().getAny(key);
        return value instanceof Number number ? number.doubleValue() : 0.0;
    }

    private static int readInt(User user, String key) {
        Object value = user.getCustomData().getAny(key);
        return value instanceof Number number ? number.intValue() : 0;
    }
}
