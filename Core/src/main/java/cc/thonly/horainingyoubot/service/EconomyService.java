package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.PlayerDataKeys;
import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.repository.EconomyTransactionRepository;
import cc.thonly.horainingyoubot.repository.UserRepository;
import cc.thonly.horainingyoubot.util.TimeUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Consumer;

/**
 * 经济账户服务：余额变更、流水与统计同步。
 *
 * <p>余额仍存在 {@code User.customData}（兼容已有数据与外部插件），
 * 但所有 <b>核心命令</b> 的变更都走这里，保证同时写入流水并刷新排行榜快照。</p>
 */
@Slf4j
@Service
public class EconomyService {

    @Autowired
    UserRepository userRepository;

    @Autowired
    EconomyTransactionRepository transactionRepository;

    @Autowired
    DatabaseWriter databaseWriter;

    @Autowired
    UserStatsService userStatsService;

    public double balanceOf(User user) {
        if (user == null) {
            return 0.0;
        }
        Object value = user.getCustomData().getAny(PlayerDataKeys.MONEY);
        return value instanceof Number number ? number.doubleValue() : 0.0;
    }

    public double balanceOf(long userId) {
        return this.userRepository.findById(userId).map(this::balanceOf).orElse(0.0);
    }

    /** 在已持有写锁 / 事务内调用：修改余额 + 写流水 + 同步统计。 */
    public double applyDeltaLocked(User user, double delta, String type, String detail) {
        return this.applyDeltaLocked(user, delta, type, detail, null);
    }

    /** 在已持有写锁 / 事务内调用。 */
    public double applyDeltaLocked(User user, double delta, String type, String detail, Long counterparty) {
        if (!Double.isFinite(delta)) {
            throw new IllegalArgumentException("金额非法");
        }
        double balance = this.balanceOf(user);
        double newBalance = balance + delta;
        if (newBalance < -0.0001) {
            throw new IllegalStateException("余额不足");
        }
        newBalance = Math.max(0.0, newBalance);
        user.getCustomData().put(PlayerDataKeys.MONEY, newBalance);

        EconomyTransaction transaction = new EconomyTransaction();
        transaction.setUserId(user.getUserId());
        transaction.setType(type);
        transaction.setAmount(delta);
        transaction.setBalanceAfter(newBalance);
        transaction.setCounterparty(counterparty);
        transaction.setDetail(detail);
        transaction.setCreatedAt(LocalDateTime.now(TimeUtils.zone()));
        this.transactionRepository.save(transaction);

        this.userStatsService.syncLocked(user);
        return newBalance;
    }

    /** 独立事务加钱，供后续商店 / 任务系统使用。 */
    public boolean addBalance(long userId, double amount, String type, String detail) {
        if (!Double.isFinite(amount) || amount <= 0) {
            return false;
        }
        return this.databaseWriter.write(() ->
                this.userRepository.findById(userId)
                        .map(user -> {
                            this.applyDeltaLocked(user, amount, type, detail);
                            this.userRepository.save(user);
                            return true;
                        })
                        .orElse(false));
    }

    /** 独立事务扣钱，余额不足时返回 false 且不产生任何变更。 */
    public boolean deductBalance(long userId, double amount, String type, String detail) {
        if (!Double.isFinite(amount) || amount <= 0) {
            return false;
        }
        return this.databaseWriter.write(() ->
                this.userRepository.findById(userId)
                        .map(user -> {
                            if (this.balanceOf(user) + 0.0001 < amount) {
                                return false;
                            }
                            this.applyDeltaLocked(user, -amount, type, detail);
                            this.userRepository.save(user);
                            return true;
                        })
                        .orElse(false));
    }

    /** 转账：双方余额、两条流水、统计在同一个事务内完成。 */
    public TransferResult transfer(long fromId, long toId, double amount) {
        if (!Double.isFinite(amount) || amount <= 0) {
            return TransferResult.INVALID_AMOUNT;
        }
        if (fromId == toId) {
            return TransferResult.SELF;
        }
        return this.databaseWriter.write(() -> {
            User from = this.userRepository.findById(fromId).orElse(null);
            User to = this.userRepository.findById(toId).orElse(null);
            if (from == null || to == null) {
                return TransferResult.USER_NOT_FOUND;
            }
            if (this.balanceOf(from) + 0.0001 < amount) {
                return TransferResult.INSUFFICIENT;
            }
            this.applyDeltaLocked(from, -amount, EconomyTransaction.TYPE_TRANSFER_OUT,
                    "转账给 " + toId, toId);
            this.applyDeltaLocked(to, amount, EconomyTransaction.TYPE_TRANSFER_IN,
                    "来自 " + fromId, fromId);
            this.userRepository.save(from);
            this.userRepository.save(to);
            return TransferResult.SUCCESS;
        });
    }

    public List<EconomyTransaction> history(long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        return this.transactionRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId, Limit.of(safeLimit));
    }

    /**
     * 购买：扣款、发放道具、写流水在同一个事务内完成。
     *
     * @param grant 拿到写事务内重新读取的 User 后执行，例如增加背包道具
     */
    public PurchaseResult purchase(long userId, double price, String detail, Consumer<User> grant) {
        if (!Double.isFinite(price) || price < 0) {
            return PurchaseResult.INVALID;
        }
        return this.databaseWriter.write(() -> {
            User user = this.userRepository.findById(userId).orElse(null);
            if (user == null) {
                return PurchaseResult.USER_NOT_FOUND;
            }
            if (this.balanceOf(user) + 0.0001 < price) {
                return PurchaseResult.INSUFFICIENT;
            }
            if (price > 0) {
                this.applyDeltaLocked(user, -price, EconomyTransaction.TYPE_SHOP, detail);
            }
            if (grant != null) {
                grant.accept(user);
            }
            this.userRepository.save(user);
            return PurchaseResult.SUCCESS;
        });
    }

    public static String formatAmount(double value) {
        if (Math.abs(value - Math.rint(value)) < 0.001) {
            return String.format("%,.0f", value);
        }
        return String.format("%,.2f", value);
    }

    public enum TransferResult {
        SUCCESS,
        INVALID_AMOUNT,
        SELF,
        USER_NOT_FOUND,
        INSUFFICIENT
    }

    public enum PurchaseResult {
        SUCCESS,
        INVALID,
        USER_NOT_FOUND,
        INSUFFICIENT
    }
}
