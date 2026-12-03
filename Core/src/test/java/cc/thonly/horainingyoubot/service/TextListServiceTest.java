package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.cache.LocalCacheService;
import cc.thonly.horainingyoubot.data.TextListCategory;
import cc.thonly.horainingyoubot.repository.TextListEntryRepository;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 文本列表服务：数据库读写、去重与缓存失效。
 */
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.community.dialect.SQLiteDialect",
        "spring.jpa.open-in-view=false"
})
@Import({DatabaseWriter.class, LocalCacheService.class, TextListService.class,
        LegacyTextListMigrator.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TextListServiceTest {

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) throws IOException {
        Path dir = Path.of("build", "test-db");
        Files.createDirectories(dir);
        Path db = dir.resolve("text-list-" + UUID.randomUUID() + ".db");
        String url = "jdbc:sqlite:" + db.toAbsolutePath().toString().replace("\\", "/")
                + "?journal_mode=WAL&busy_timeout=10000&synchronous=NORMAL";
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.driver-class-name", () -> "org.sqlite.JDBC");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "8");
        registry.add("spring.datasource.hikari.connection-init-sql", () -> "PRAGMA busy_timeout=10000");
    }

    @Autowired
    TextListService textListService;

    @Autowired
    TextListEntryRepository repository;

    @Autowired
    LegacyTextListMigrator legacyTextListMigrator;

    @BeforeEach
    void setUp() {
        this.repository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        this.repository.deleteAll();
    }

    @Test
    void addsDeduplicatesAndRemoves() {
        this.textListService.add(TextListCategory.INTELLIGENCE_KEYWORD, "  灵梦  ");
        this.textListService.add(TextListCategory.INTELLIGENCE_KEYWORD, "灵梦");
        this.textListService.add(TextListCategory.INTELLIGENCE_TARGET_GROUP, "123456");

        assertEquals(List.of("灵梦"), this.textListService.values(TextListCategory.INTELLIGENCE_KEYWORD));
        assertEquals(2, this.repository.count());

        long id = this.repository.findByCategoryOrderByIdAsc(
                TextListCategory.INTELLIGENCE_KEYWORD.key()).get(0).getId();
        assertTrue(this.textListService.remove(id));
        assertTrue(this.textListService.values(TextListCategory.INTELLIGENCE_KEYWORD).isEmpty());
    }

    @Test
    void batchImportSkipsExistingValues() {
        int first = this.textListService.addAll(TextListCategory.INTELLIGENCE_BLACKLIST_GROUP,
                List.of("111", "222", "111", " "));
        int second = this.textListService.addAll(TextListCategory.INTELLIGENCE_BLACKLIST_GROUP,
                List.of("222", "333"));

        assertEquals(2, first);
        assertEquals(1, second);
        assertEquals(List.of("111", "222", "333"),
                this.textListService.values(TextListCategory.INTELLIGENCE_BLACKLIST_GROUP));
    }

    @Test
    void clearRemovesWholeCategory() {
        this.textListService.addAll(TextListCategory.REQUEST_BLACKLIST_KEYWORD,
                List.of("广告", "代刷"));
        assertEquals(2L, this.textListService.clear(TextListCategory.REQUEST_BLACKLIST_KEYWORD));
        assertFalse(this.textListService.values(TextListCategory.REQUEST_BLACKLIST_KEYWORD)
                .contains("广告"));
        assertEquals(0, this.repository.count());
    }

    @Test
    void importsLegacyTxtOnce() throws IOException {
        Path dir = Path.of("build", "test-db");
        Files.createDirectories(dir);
        Path legacy = dir.resolve("legacy-" + UUID.randomUUID() + ".txt");
        Files.writeString(legacy, "宣发关键词\n\n第二个关键词\n", StandardCharsets.UTF_8);

        this.legacyTextListMigrator.migrate(legacy, TextListCategory.INTELLIGENCE_KEYWORD);

        assertEquals(List.of("宣发关键词", "第二个关键词"),
                this.textListService.values(TextListCategory.INTELLIGENCE_KEYWORD));
        assertFalse(Files.exists(legacy));
        assertTrue(Files.exists(Path.of(legacy + ".migrated")));
    }
}
