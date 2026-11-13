package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.PlayerDataKeys;
import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.db.UserStats;
import cc.thonly.horainingyoubot.plugin.PluginScheduler;
import cc.thonly.horainingyoubot.repository.EconomyTransactionRepository;
import cc.thonly.horainingyoubot.repository.UserRepository;
import cc.thonly.horainingyoubot.repository.UserStatsRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 经济服务正确性测试：转账原子性、余额不足、流水与统计同步。
 */
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.community.dialect.SQLiteDialect",
        "spring.jpa.open-in-view=false"
})
@Import({DatabaseWriter.class, UserManagerImpl.class, UserStatsService.class,
        EconomyService.class, PluginScheduler.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class EconomyTransferTest {

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) throws IOException {
        Path dir = Path.of("build", "test-db");
        Files.createDirectories(dir);
        Path db = dir.resolve("economy-" + UUID.randomUUID() + ".db");
        String url = "jdbc:sqlite:" + db.toAbsolutePath().toString().replace("\\", "/")
                + "?journal_mode=WAL&busy_timeout=10000&synchronous=NORMAL";
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.driver-class-name", () -> "org.sqlite.JDBC");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "8");
        registry.add("spring.datasource.hikari.connection-init-sql", () -> "PRAGMA busy_timeout=10000");
    }

    @Autowired
    UserRepository userRepository;

    @Autowired
    UserStatsRepository userStatsRepository;

    @Autowired
    EconomyTransactionRepository transactionRepository;

    @Autowired
    EconomyService economyService;

    @BeforeEach
    void setUp() {
        this.transactionRepository.deleteAll();
        this.userStatsRepository.deleteAll();
        this.userRepository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        this.transactionRepository.deleteAll();
        this.userStatsRepository.deleteAll();
        this.userRepository.deleteAll();
    }

    @Test
    void transferMovesBalanceAndWritesLedger() {
        createUser(1L, 1000);
        createUser(2L, 100);

        assertEquals(EconomyService.TransferResult.SUCCESS,
                this.economyService.transfer(1L, 2L, 300));

        assertEquals(700, balance(1L), 0.001);
        assertEquals(400, balance(2L), 0.001);
        assertEquals(2, this.transactionRepository.count());

        UserStats fromStats = this.userStatsRepository.findById(1L).orElseThrow();
        UserStats toStats = this.userStatsRepository.findById(2L).orElseThrow();
        assertEquals(700, fromStats.getBalance(), 0.001);
        assertEquals(400, toStats.getBalance(), 0.001);
    }

    @Test
    void insufficientBalanceDoesNotChangeAnything() {
        createUser(1L, 100);
        createUser(2L, 0);

        assertEquals(EconomyService.TransferResult.INSUFFICIENT,
                this.economyService.transfer(1L, 2L, 500));

        assertEquals(100, balance(1L), 0.001);
        assertEquals(0, balance(2L), 0.001);
        assertEquals(0, this.transactionRepository.count());
    }

    @Test
    void selfTransferIsRejected() {
        createUser(1L, 100);
        assertEquals(EconomyService.TransferResult.SELF,
                this.economyService.transfer(1L, 1L, 10));
        assertEquals(100, balance(1L), 0.001);
    }

    @Test
    void concurrentTransfersDoNotLoseMoney() throws Exception {
        createUser(1L, 1000);
        createUser(2L, 0);

        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    this.economyService.transfer(1L, 2L, 100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertTrue(done.await(30, TimeUnit.SECONDS));
        pool.shutdownNow();

        assertEquals(600, balance(1L), 0.001);
        assertEquals(400, balance(2L), 0.001);
        assertEquals(8, this.transactionRepository.count());
    }

    private void createUser(long userId, double balance) {
        User user = new User(userId, "user-" + userId, "", false, false, 1,
                new ArrayList<>(), new CustomData());
        user.getCustomData().put(PlayerDataKeys.MONEY, balance);
        this.userRepository.save(user);
    }

    private double balance(long userId) {
        User user = this.userRepository.findById(userId).orElseThrow();
        Object value = user.getCustomData().getAny(PlayerDataKeys.MONEY);
        return ((Number) value).doubleValue();
    }
}
