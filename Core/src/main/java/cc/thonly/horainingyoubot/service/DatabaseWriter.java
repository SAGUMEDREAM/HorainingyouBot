package cc.thonly.horainingyoubot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;

import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * 数据库写操作闸门：<b>单写者 + 事务 + 冲突重试</b>。
 *
 * <h2>要解决的问题</h2>
 * <ol>
 *   <li><b>丢失更新</b>：{@code customData} 是一个 JSON 列，业务方典型写法是
 *       「读实体 → 改内存 → 整体覆盖保存」。两个线程同时读到同一份快照，
 *       后提交的会把先提交的改动整个覆盖掉（签到加的钱凭空消失）。</li>
 *   <li><b>SQLite 写锁争用</b>：SQLite 同一时刻只允许一个写事务，
 *       多连接并发写会直接抛 {@code SQLITE_BUSY}。</li>
 *   <li><b>跨多次调用的非原子性</b>：原实现没有事务边界，
 *       「改时间戳」和「加余额」分两次落库，中途失败就数据不一致。</li>
 * </ol>
 *
 * <h2>怎么解决</h2>
 * <ul>
 *   <li>所有写操作串行化（公平锁，避免饿死），读操作不加锁，可并发；</li>
 *   <li>写操作统一包裹在事务里，保证「一组修改要么全成功要么全失败」；</li>
 *   <li>对 {@code SQLITE_BUSY} 等瞬时冲突做指数退避重试；</li>
 *   <li>提供 {@link #write} 给调用方把「读-改-写」整体放进临界区，
 *       这是消除丢失更新的关键——<b>实体必须在 action 内部重新读取</b>，
 *       不要在锁外读好再传进来。</li>
 * </ul>
 *
 * <h2>使用约束</h2>
 * <p>不要在已经开启的 Spring 事务中调用 {@code write()}：此时锁在事务中途才获取，
 * 提交发生在锁释放之后，串行化保证会被破坏。遇到这种调用会打印警告。</p>
 *
 * <pre>{@code
 * // 正确：在临界区内重新读取，累加语义不会丢
 * userManager.update(userId, user -> {
 *     EcoView eco = user.getView(EcoView::new);
 *     eco.addBalance(100);
 * });
 *
 * // 错误：锁外读、锁内写，仍然是 last-write-wins
 * User u = userManager.getUser(id).orElseThrow();
 * databaseWriter.write(() -> userRepository.save(u));
 * }</pre>
 */
@Component
public class DatabaseWriter {

    private static final Logger LOG = LoggerFactory.getLogger(DatabaseWriter.class);

    /** 最大尝试次数（含首次）。 */
    private static final int MAX_ATTEMPTS = 4;
    /** 退避基数（毫秒），按 25 / 50 / 100 递增。 */
    private static final long BASE_BACKOFF_MS = 25L;

    private final ReentrantLock writeLock = new ReentrantLock(true);
    private final TransactionTemplate transactionTemplate;

    public DatabaseWriter(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
    }

    /**
     * 在写临界区中执行，并把整个 action 包在一个事务里。
     *
     * @param action 必须自行读取所需实体（不要在锁外读好再传进来）
     * @return action 的返回值
     */
    public <T> T write(Supplier<T> action) {
        this.writeLock.lock();
        try {
            return this.executeWithRetry(action);
        } finally {
            this.writeLock.unlock();
        }
    }

    /** {@link #write(Supplier)} 的无返回值版本。 */
    public void write(Runnable action) {
        this.write(() -> {
            action.run();
            return null;
        });
    }

    private <T> T executeWithRetry(Supplier<T> action) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            LOG.warn("检测到在已开启的事务中调用 DatabaseWriter.write()，"
                    + "串行化保证会被削弱；请把 write() 放在事务外层，或去掉外层的 @Transactional");
            return action.get();
        }

        RuntimeException lastError = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return this.transactionTemplate.execute(status -> action.get());
            } catch (RuntimeException e) {
                lastError = e;
                if (attempt >= MAX_ATTEMPTS || !isRetryable(e)) {
                    throw e;
                }
                long backoff = BASE_BACKOFF_MS << (attempt - 1);
                LOG.warn("数据库写操作冲突，第 {}/{} 次重试（{} ms 后）：{}",
                        attempt, MAX_ATTEMPTS, backoff, e.getMessage());
                sleep(backoff);
            }
        }
        throw lastError;
    }

    /** 判断异常是否属于「重试可能成功」的瞬时冲突。 */
    private static boolean isRetryable(Throwable error) {
        Throwable current = error;
        int depth = 0;
        while (current != null && depth++ < 10) {
            if (current instanceof SQLiteException sqliteException) {
                SQLiteErrorCode code = sqliteException.getResultCode();
                if (code == SQLiteErrorCode.SQLITE_BUSY || code == SQLiteErrorCode.SQLITE_LOCKED) {
                    return true;
                }
            }
            if (current instanceof CannotAcquireLockException
                    || current instanceof PessimisticLockingFailureException
                    || current instanceof ObjectOptimisticLockingFailureException
                    || current instanceof TransientDataAccessException) {
                return true;
            }
            String message = current.getMessage();
            if (message != null
                    && (message.contains("SQLITE_BUSY")
                    || message.contains("database is locked")
                    || message.contains("database table is locked"))) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("数据库写操作重试被中断", e);
        }
    }

    /** 当前排队等待写锁的线程数，用于监控。 */
    public int queuedWriters() {
        return this.writeLock.getQueueLength();
    }

    /** 当前是否有线程持有写锁。 */
    public boolean isWriting() {
        return this.writeLock.isLocked();
    }
}
