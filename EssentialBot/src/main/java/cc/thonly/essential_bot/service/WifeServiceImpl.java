package cc.thonly.essential_bot.service;

import cc.thonly.essential_bot.data.WifeData;
import cc.thonly.essential_bot.repository.WifeRepository;
import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.shop.ShopInventory;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.repository.UserRepository;
import cc.thonly.horainingyoubot.service.DailyTaskService;
import cc.thonly.horainingyoubot.service.DatabaseWriter;
import cc.thonly.horainingyoubot.service.EconomyService;
import cc.thonly.horainingyoubot.service.UserStatsService;
import cc.thonly.horainingyoubot.util.TimeUtils;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 「每日老婆」数据服务。
 *
 * <h2>并发修复</h2>
 * 原实现「读 wifeData → 改列表/计数 → save」三步分离，同一用户并发抽取时
 * 后写入的会覆盖先写入的，导致抽到的老婆丢失、每日次数统计不准。
 * 现在所有修改都在 {@link DatabaseWriter} 的写临界区内重新读取后完成。
 *
 * <h2>顺带修复的逻辑 bug</h2>
 * {@code lastDrawDate} 从未被更新，导致跨天后每次调用都会把 {@code todayCount}
 * 重置为 0，每日次数上限形同虚设。
 */
@Slf4j
@Service
public class WifeServiceImpl {

    /** 每日最多可抽取次数。 */
    private static final int DAILY_LIMIT = 5;
    /** 抽到重复老婆时的折算金额。 */
    public static final int DUPLICATE_REWARD = 50;

    @Autowired
    DatabaseWriter databaseWriter;

    @Autowired
    WifeRepository wifeRepository;

    @Autowired
    UserStatsService userStatsService;

    @Autowired
    UserRepository userRepository;

    @Autowired
    EconomyService economyService;

    @Autowired
    DailyTaskService dailyTaskService;

    /**
     * 是否还允许抽取。
     *
     * <p>会顺带完成「跨天重置」——重置与判断在同一临界区内，不会出现
     * 两个线程都认为「今天还没抽」的情况。</p>
     */
    public boolean allowGetNewWife(User user) {
        Long userId = user.getUserId();
        return this.databaseWriter.write(() -> {
            WifeData data = this.getOrCreateInternal(userId);
            LocalDate today = TimeUtils.today();
            if (!Objects.equals(data.getLastDrawDate(), today)) {
                data.setTodayCount(0);
                data.setLastDrawDate(today);
                this.wifeRepository.save(data);
            }
            return data.getTodayCount() < DAILY_LIMIT;
        });
    }

    /**
     * 记录一次抽取结果。
     *
     * @return 成功加入返回 {@code true}；已存在或超出每日上限返回 {@code false}
     */
    public boolean addWife(User user, Long id) {
        Long userId = user.getUserId();
        return this.databaseWriter.write(() -> {
            WifeData data = this.getOrCreateInternal(userId);
            LocalDate today = TimeUtils.today();
            if (!Objects.equals(data.getLastDrawDate(), today)) {
                data.setTodayCount(0);
                data.setLastDrawDate(today);
            }
            if (data.getTodayCount() >= DAILY_LIMIT) {
                return false;
            }
            List<Long> wifeList = data.getWifeList();
            if (wifeList == null) {
                wifeList = new ArrayList<>();
                data.setWifeList(wifeList);
            }
            if (wifeList.contains(id)) {
                return false;
            }
            wifeList.add(id);
            data.setTodayCount(data.getTodayCount() + 1);
            this.userStatsService.syncWifeCountLocked(userId, wifeList.size());
            this.wifeRepository.save(data);
            return true;
        });
    }

    /**
     * 执行一次抽老婆。
     *
     * <p>在同一个写事务内完成：跨天重置、重复折算、额外次数券消耗、收藏、统计与任务进度。
     * 重复老婆折算成 円，不消耗每日次数；次数用尽时才消耗额外抽老婆券。</p>
     */
    public DrawOutcome draw(User user, Long candidateId) {
        Long userId = user.getUserId();
        return this.databaseWriter.write(() -> {
            WifeData data = this.getOrCreateInternal(userId);
            LocalDate today = TimeUtils.today();
            if (!Objects.equals(data.getLastDrawDate(), today)) {
                data.setTodayCount(0);
                data.setLastDrawDate(today);
            }

            List<Long> wifeList = data.getWifeList();
            if (wifeList == null) {
                wifeList = new ArrayList<>();
                data.setWifeList(wifeList);
            }

            User owner = this.userRepository.findById(userId).orElse(null);
            if (owner == null) {
                return new DrawOutcome(false, false, 0, false, true,
                        data.getTodayCount(), wifeList.size());
            }

            // 次数用尽：消耗一张额外抽老婆券
            boolean extraUsed = false;
            if (data.getTodayCount() >= DAILY_LIMIT) {
                if (!ShopInventory.consume(owner, ShopInventory.WIFE_EXTRA)) {
                    return new DrawOutcome(false, false, 0, false, true,
                            data.getTodayCount(), wifeList.size());
                }
                extraUsed = true;
            }

            // 重复老婆：折算成钱，但同样消耗一次抽取次数，避免无限刷奖励
            if (wifeList.contains(candidateId)) {
                data.setTodayCount(data.getTodayCount() + 1);
                this.economyService.applyDeltaLocked(
                        owner,
                        DUPLICATE_REWARD,
                        EconomyTransaction.TYPE_WIFE_DUPLICATE,
                        "重复老婆：" + candidateId);
                this.dailyTaskService.incrementLocked(owner, DailyTask.DRAW_WIFE);
                this.userRepository.save(owner);
                this.wifeRepository.save(data);
                return new DrawOutcome(false, true, DUPLICATE_REWARD, extraUsed, false,
                        data.getTodayCount(), wifeList.size());
            }

            wifeList.add(candidateId);
            data.setTodayCount(data.getTodayCount() + 1);
            this.dailyTaskService.incrementLocked(owner, DailyTask.DRAW_WIFE);
            this.userStatsService.syncWifeCountLocked(userId, wifeList.size());
            this.wifeRepository.save(data);
            this.userRepository.save(owner);
            return new DrawOutcome(true, false, 0, extraUsed, false,
                    data.getTodayCount(), wifeList.size());
        });
    }

    /** 一次抽取的结果快照。 */
    public record DrawOutcome(boolean success,
                              boolean duplicate,
                              int reward,
                              boolean extraUsed,
                              boolean limitReached,
                              int todayCount,
                              int total) {
    }

    /**
     * 从列表里移除一个「老婆」，原子执行。
     *
     * @return 原本存在并被移除返回 {@code true}，否则 {@code false}
     */
    public boolean removeWife(User user, Long id) {
        Long userId = user.getUserId();
        return this.databaseWriter.write(() -> {
            WifeData data = this.getOrCreateInternal(userId);
            List<Long> wifeList = data.getWifeList();
            if (wifeList == null || !wifeList.remove(id)) {
                return false;
            }
            this.userStatsService.syncWifeCountLocked(userId, wifeList.size());
            this.wifeRepository.save(data);
            return true;
        });
    }

    /** 读取（不存在则创建）。 */
    public WifeData getOrCreate(User user) {        Long userId = user.getUserId();
        return this.wifeRepository.findById(userId)
                .orElseGet(() -> this.databaseWriter.write(() -> this.getOrCreateInternal(userId)));
    }

    /** 保存；外部直接调用等价于「最后写入者获胜」，需要原子性请用上面两个方法。 */
    public WifeData save(WifeData data) {
        return this.databaseWriter.write(() -> this.wifeRepository.save(data));
    }

    /** 仅在已持有写锁（或已开启事务）时调用。 */
    private WifeData getOrCreateInternal(Long userId) {
        return this.wifeRepository.findById(userId).orElseGet(() -> {
            WifeData created = new WifeData(userId, new ArrayList<>(), 0, TimeUtils.today());
            WifeData saved = this.wifeRepository.save(created);
            this.userStatsService.syncWifeCountLocked(userId, 0);
            return saved;
        });
    }

    /** 启动时按现有 wife_data 回填老婆数量，避免排行榜初始为 0。 */
    @PostConstruct
    public void rebuildWifeCounts() {
        Thread.startVirtualThread(() -> {
            try {
                this.databaseWriter.write(() -> this.wifeRepository.findAll().forEach(data -> {
                    int count = data.getWifeList() == null ? 0 : data.getWifeList().size();
                    this.userStatsService.syncWifeCountLocked(data.getUserId(), count);
                }));
            } catch (Exception e) {
                log.error("回填老婆数量统计失败", e);
            }
        });
    }
}
