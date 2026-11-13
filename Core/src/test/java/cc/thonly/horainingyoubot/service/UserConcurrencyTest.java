package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 数据库并发正确性测试。
 *
 * <p>核心断言：<b>并发累加不会丢更新</b>。这是原实现最严重的问题——
 * {@code customData} 是 JSON 列，业务方「读实体 → 改内存 → 整体覆盖保存」，
 * 并发时后写的会把先写的整个覆盖掉。</p>
 *
 * <p>使用真实 SQLite 文件库而非内存库，才能复现「单写者 + 锁等待」的真实行为。</p>
 */
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.community.dialect.SQLiteDialect",
        "spring.jpa.open-in-view=false"
})
@Import({DatabaseWriter.class, UserManagerImpl.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class UserConcurrencyTest {

    private static final String BALANCE_KEY = "economic.money";
    private static final String FLAG_KEY = "test.signed";

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) throws IOException {
        Path dir = Path.of("build", "test-db");
        Files.createDirectories(dir);
        Path db = dir.resolve("concurrency-" + UUID.randomUUID() + ".db");
        String url = "jdbc:sqlite:" + db.toAbsolutePath().toString().replace("\\", "/")
                + "?journal_mode=WAL&busy_timeout=10000&synchronous=NORMAL";
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.driver-class-name", () -> "org.sqlite.JDBC");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "8");
        registry.add("spring.datasource.hikari.connection-init-sql", () -> "PRAGMA busy_timeout=10000");
    }

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    UserRepository userRepository;

    @Autowired
    DatabaseWriter databaseWriter;

    private final List<Path> tempFiles = new ArrayList<>();

    @BeforeEach
    void setUp() {
        this.userRepository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        for (Path path : this.tempFiles) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {
                // 清理失败不影响测试结论
            }
        }
        this.tempFiles.clear();
    }

    // ==================================================================
    // 核心用例
    // ==================================================================

    @Test
    @DisplayName("并发累加不丢更新：8 线程 × 25 次 == 200")
    void concurrentIncrementsAreNotLost() throws Exception {
        long userId = 1001L;
        this.userRepository.save(this.newUser(userId));

        int threads = 8;
        int perThread = 25;
        this.runConcurrently(threads, () -> {
            for (int i = 0; i < perThread; i++) {
                this.userManager.update(userId, user -> {
                    CustomData data = user.getCustomData();
                    Double current = data.get(BALANCE_KEY, Double.class);
                    data.put(BALANCE_KEY, (current == null ? 0.0 : current) + 1.0);
                });
            }
        });

        double balance = this.balanceOf(userId);
        assertEquals((double) (threads * perThread), balance,
                "并发累加后余额应为 200，出现偏差说明存在丢失更新");
    }

    @Test
    @DisplayName("条件更新只生效一次：20 线程抢同一个「今天是否已签到」")
    void conditionalUpdateHappensExactlyOnce() throws Exception {
        long userId = 1002L;
        this.userRepository.save(this.newUser(userId));

        int threads = 20;
        AtomicInteger successCount = new AtomicInteger();
        this.runConcurrently(threads, () -> {
            Boolean first = this.userManager.updateAndGet(userId, user -> {
                CustomData data = user.getCustomData();
                if (Boolean.TRUE.equals(data.get(FLAG_KEY, Boolean.class))) {
                    return Boolean.FALSE;
                }
                data.put(FLAG_KEY, Boolean.TRUE);
                data.put(BALANCE_KEY, 100.0);
                return Boolean.TRUE;
            });
            if (Boolean.TRUE.equals(first)) {
                successCount.incrementAndGet();
            }
        });

        assertEquals(1, successCount.get(), "只应有一个线程抢到首次执行权");
        assertEquals(100.0, this.balanceOf(userId), "奖励只应发放一次");
    }

    @Test
    @DisplayName("并发 getOrCreate 同一新用户只会产生一行")
    void concurrentGetOrCreateProducesSingleRow() throws Exception {
        long userId = 1003L;
        this.runConcurrently(16, () -> {
            User user = this.userManager.getOrCreate(userId);
            assertNotNull(user);
        });

        assertEquals(1, this.userRepository.count(), "并发创建不应产生重复行");
    }

    @Test
    @DisplayName("写操作具备事务性：抛异常后整体回滚")
    void writeIsTransactional() {
        long userId = 1004L;
        this.userRepository.save(this.newUser(userId));

        assertThrows(IllegalStateException.class, () -> this.databaseWriter.write(() -> {
            User user = this.userRepository.findById(userId).orElseThrow();
            user.getCustomData().put(BALANCE_KEY, 999.0);
            this.userRepository.save(user);
            throw new IllegalStateException("模拟业务失败");
        }));

        assertEquals(0.0, this.balanceOf(userId), "事务回滚后不应留下半截数据");
    }

    @Test
    @DisplayName("无变化的保存不会产生额外写（CustomData 脏检查）")
    void unchangedCustomDataIsNotDirty() {
        long userId = 1005L;
        this.userRepository.save(this.newUser(userId));

        // 先写入一个值
        this.userManager.update(userId, user ->
                user.getCustomData().put(BALANCE_KEY, 10.0));

        // 再读取后原样保存：内容未变，Hibernate 应判定为不脏
        User loaded = this.userRepository.findById(userId).orElseThrow();
        CustomData snapshot = loaded.getCustomData();
        CustomData copy = new CustomData();
        snapshot.any().forEach(copy::put);

        assertTrue(copy.equals(snapshot), "内容相同的 CustomData 必须 equals，否则每次读取都会产生无意义的 UPDATE");
        assertEquals(copy.hashCode(), snapshot.hashCode());
    }

    // ==================================================================
    // 工具方法
    // ==================================================================

    private User newUser(long userId) {
        return new User(userId, "user-" + userId, "", false, false, 1,
                new ArrayList<>(), new CustomData());
    }

    private double balanceOf(long userId) {
        User user = this.userRepository.findById(userId).orElseThrow();
        Double balance = user.getCustomData().get(BALANCE_KEY, Double.class);
        return balance == null ? 0.0 : balance;
    }

    /** 让 {@code threads} 个线程尽可能同时开始执行 {@code task}。 */
    private void runConcurrently(int threads, ThrowingRunnable task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    task.run();
                    return null;
                }));
            }
            ready.await(10, TimeUnit.SECONDS);
            start.countDown();
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
