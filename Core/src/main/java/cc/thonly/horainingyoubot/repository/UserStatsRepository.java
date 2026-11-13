package cc.thonly.horainingyoubot.repository;

import cc.thonly.horainingyoubot.data.db.UserStats;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserStatsRepository extends JpaRepository<UserStats, Long> {

    List<UserStats> findByOrderByBalanceDesc(Limit limit);

    List<UserStats> findByOrderBySignStreakDesc(Limit limit);

    List<UserStats> findByOrderByFaithLevelDescFaithValueDesc(Limit limit);

    List<UserStats> findByOrderByWifeCountDesc(Limit limit);
}
