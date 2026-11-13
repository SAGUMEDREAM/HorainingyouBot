package cc.thonly.horainingyoubot.data.db;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 用户已解锁的成就。
 *
 * <p>主键为 {@code userId:achievementId}，天然幂等，重复解锁不会产生多行。</p>
 */
@Entity
@Table(name = "user_achievement",
        indexes = @Index(name = "idx_user_achievement_user", columnList = "user_id"))
@Getter
@Setter
@NoArgsConstructor
public class UserAchievement {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "achievement_id", nullable = false, length = 64)
    private String achievementId;

    @Column(name = "unlocked_at", nullable = false)
    private LocalDateTime unlockedAt = LocalDateTime.now();

    public static UserAchievement of(Long userId, String achievementId) {
        UserAchievement record = new UserAchievement();
        record.id = userId + ":" + achievementId;
        record.userId = userId;
        record.achievementId = achievementId;
        record.unlockedAt = LocalDateTime.now();
        return record;
    }
}
