package cc.thonly.horainingyoubot.data.db;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 经济流水。每一次余额变更都留一条记录，便于查账和审计。
 */
@Entity
@Table(name = "economy_transaction", indexes = {
        @Index(name = "idx_economy_user_time", columnList = "user_id, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class EconomyTransaction {

    public static final String TYPE_SIGN = "SIGN";
    public static final String TYPE_WORSHIP = "WORSHIP";
    public static final String TYPE_TRANSFER_OUT = "TRANSFER_OUT";
    public static final String TYPE_TRANSFER_IN = "TRANSFER_IN";
    public static final String TYPE_SHOP = "SHOP";
    public static final String TYPE_TASK = "TASK";
    public static final String TYPE_ACHIEVEMENT = "ACHIEVEMENT";
    public static final String TYPE_WIFE_DUPLICATE = "WIFE_DUPLICATE";
    public static final String TYPE_JRRP = "JRRP";
    public static final String TYPE_FAITH_LEVEL = "FAITH_LEVEL";
    public static final String TYPE_FAITH_STREAK = "FAITH_STREAK";
    public static final String TYPE_ADMIN = "ADMIN";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long userId;
    private String type;
    private Double amount;
    private Double balanceAfter;
    private Long counterparty;
    private String detail;
    private LocalDateTime createdAt;
}
