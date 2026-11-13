package cc.thonly.horainingyoubot.data.db;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 用户数据聚合快照，用于排行榜等需要排序 / 索引的查询。
 *
 * <p>真正的业务数据仍在 {@link User#getCustomData()} 与各插件表中，
 * 本表只是可查询的派生数据，由 {@code UserStatsService} 在写操作后与启动时同步。</p>
 */
@Entity
@Table(name = "user_stats", indexes = {
        @Index(name = "idx_user_stats_balance", columnList = "balance"),
        @Index(name = "idx_user_stats_sign_streak", columnList = "sign_streak"),
        @Index(name = "idx_user_stats_faith", columnList = "faith_level, faith_value"),
        @Index(name = "idx_user_stats_wife_count", columnList = "wife_count")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class UserStats {

    @Id
    private Long userId = -1L;
    private Double balance = 0.0;
    private Integer signStreak = 0;
    private Integer faithLevel = 0;
    private Integer faithValue = 0;
    private Integer wifeCount = 0;
    private LocalDateTime updatedAt = LocalDateTime.now();

    public UserStats(Long userId) {
        this.userId = userId;
    }
}
