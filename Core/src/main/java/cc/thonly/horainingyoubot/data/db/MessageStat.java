package cc.thonly.horainingyoubot.data.db;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/**
 * 群发言统计（日粒度）。
 *
 * <p>由 {@code MessageStatService} 在内存中累加后批量落库，
 * 日 / 周 / 月排行榜都基于本表按日期区间聚合。</p>
 */
@Entity
@Table(name = "message_stat",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_message_stat",
                columnNames = {"group_id", "user_id", "stat_date"}),
        indexes = {
                @Index(name = "idx_message_stat_date", columnList = "stat_date"),
                @Index(name = "idx_message_stat_group_date", columnList = "group_id, stat_date")
        })
@Getter
@Setter
@NoArgsConstructor
public class MessageStat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "group_id", nullable = false)
    private Long groupId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "stat_date", nullable = false)
    private LocalDate statDate;

    @Column(name = "message_count", nullable = false)
    private Integer count = 0;

    public MessageStat(Long groupId, Long userId, LocalDate statDate, Integer count) {
        this.groupId = groupId;
        this.userId = userId;
        this.statDate = statDate;
        this.count = count;
    }

    public void add(int delta) {
        this.count = (this.count == null ? 0 : this.count) + delta;
    }
}
