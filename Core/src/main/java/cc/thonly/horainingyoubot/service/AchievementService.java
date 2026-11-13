package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.achievement.Achievement;
import cc.thonly.horainingyoubot.data.achievement.AchievementContext;
import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.db.UserAchievement;
import cc.thonly.horainingyoubot.repository.UserAchievementRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 成就解锁与奖励发放。
 */
@Service
public class AchievementService {

    @Autowired
    UserAchievementRepository repository;

    @Autowired
    EconomyService economyService;

    /**
     * 检查并解锁成就，必须在持有 {@code user} 的写事务内调用。
     *
     * @return 本次新解锁的成就，按枚举顺序
     */
    public List<Achievement> checkAndUnlock(User user) {
        if (user == null || user.getUserId() == null) {
            return List.of();
        }
        AchievementContext context = AchievementContext.of(user);
        Set<String> unlocked = this.unlockedIds(user.getUserId());
        List<Achievement> newly = new ArrayList<>();
        for (Achievement achievement : Achievement.values()) {
            if (unlocked.contains(achievement.id())) {
                continue;
            }
            if (!achievement.matches(context)) {
                continue;
            }
            this.repository.save(UserAchievement.of(user.getUserId(), achievement.id()));
            this.economyService.applyDeltaLocked(user, achievement.reward(),
                    EconomyTransaction.TYPE_ACHIEVEMENT,
                    "成就解锁：" + achievement.displayName());
            newly.add(achievement);
        }
        return newly;
    }

    public Set<String> unlockedIds(long userId) {
        Set<String> ids = new HashSet<>();
        for (UserAchievement record : this.repository.findByUserIdOrderByUnlockedAtDesc(userId)) {
            ids.add(record.getAchievementId());
        }
        return ids;
    }

    public List<Achievement> unlocked(long userId) {
        Set<String> ids = this.unlockedIds(userId);
        List<Achievement> result = new ArrayList<>();
        for (Achievement achievement : Achievement.values()) {
            if (ids.contains(achievement.id())) {
                result.add(achievement);
            }
        }
        return result;
    }

    /** 已解锁成就中可用的称号列表。 */
    public List<String> titles(long userId) {
        List<String> titles = new ArrayList<>();
        for (Achievement achievement : this.unlocked(userId)) {
            titles.add(achievement.displayName());
        }
        return titles;
    }
}
