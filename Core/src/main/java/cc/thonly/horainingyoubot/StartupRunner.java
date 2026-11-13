package cc.thonly.horainingyoubot;

import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.config.BotProperties;
import cc.thonly.horainingyoubot.controller.TempFileController;
import cc.thonly.horainingyoubot.core.InternalCommands;
import cc.thonly.horainingyoubot.event.internal.EventBusFactory;
import cc.thonly.horainingyoubot.plugin.PluginManager;
import cc.thonly.horainingyoubot.service.BotServiceImpl;
import cc.thonly.horainingyoubot.service.DataManagerImpl;
import cc.thonly.horainingyoubot.service.UserStatsService;
import cc.thonly.horainingyoubot.util.DeferTask;
import cc.thonly.horainingyoubot.util.TimeUtils;
import com.microsoft.playwright.Playwright;
import jakarta.annotation.PostConstruct;
import lombok.SneakyThrows;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 启动引导：准备运行目录 → 注册内置命令 → 初始化插件系统。
 *
 * <p>重复执行 {@link #run(String...)} 等价于「整体重载」：命令表与插件系统会被重建。</p>
 */
@Component
public class StartupRunner implements CommandLineRunner {

    private static final Logger LOG = LoggerFactory.getLogger(StartupRunner.class);

    @Autowired
    TempFileController tempFileController;
    @Autowired
    Commands commands;
    @Autowired
    PluginManager pluginManager;
    @Autowired
    InternalCommands internalCommands;
    @Autowired
    BotProperties botProperties;
    @Autowired
    DataManagerImpl dataManager;
    @Autowired
    BotServiceImpl botService;
    @Autowired
    UserStatsService userStatsService;
    @Autowired
    JdbcTemplate jdbcTemplate;
    @Autowired
    cc.thonly.horainingyoubot.browser.PlaywrightManager playwrightManager;

    @PostConstruct
    public void sqliteConfig() {
        // journal_mode 是「持久化」设置（写进 db 文件头），只需成功执行一次即可。
        // 修复：原来的 synchronous / busy_timeout 是连接级 PRAGMA，用 JdbcTemplate
        // 执行一次只会影响当时借出的那一条连接，其余连接依然没有锁等待保护；
        // 现已改为写在 spring.datasource.url 里（见 application.yml）。
        try {
            this.jdbcTemplate.execute("PRAGMA journal_mode=WAL");
        } catch (RuntimeException e) {
            LOG.warn("设置 SQLite journal_mode 失败，将使用默认日志模式：{}", e.getMessage());
        }
    }

    @SneakyThrows
    @Override
    public synchronized void run(String @NonNull ... args) {
        if (Constants.CACHED_SELF_ID == null || Constants.CACHED_SELF_ID.isEmpty()) {
            Constants.CACHED_SELF_ID = String.valueOf(this.botProperties.getSelfId());
        }
        // 统一时区与文件服务地址，避免各处硬编码 / 依赖服务器默认时区
        TimeUtils.setZoneId(this.botProperties.getZoneId());
        Constants.SERVER_BASE_URL = this.botProperties.getBaseUrl();

        this.ensureDirectories();
        this.warmUpBrowser();

        if (!this.dataManager.exists("help.md")) {
            this.dataManager.save("help.md", "".getBytes(StandardCharsets.UTF_8));
        }

        // 重载期间冻结命令解析，避免 drops() 与正在处理的消息竞争
        this.commands.freeze();
        try {
            DeferTask.clear();
            this.tempFileController.clear();
            EventBusFactory.clear();

            this.commands.drops();
            this.internalCommands.accept(this.commands);
            this.pluginManager.initialize();
        } finally {
            this.commands.unfreeze();
        }

        // 异步回填排行榜快照，不阻塞启动
        this.userStatsService.rebuildAsync();

        LOG.info("启动完成：共注册根命令 {} 条，启用插件 {} 个",
                this.commands.getRoot2NodeUnmodified().size(), this.pluginManager.countEnabled());
    }

    private void ensureDirectories() throws Exception {
        for (Path path : List.of(
                Path.of("./assets"),
                Path.of("./data"),
                Path.of("./temp"),
                Path.of("./config"),
                PluginManager.PLUGIN_DIR,
                PluginManager.PLUGIN_DATA_DIR
        )) {
            if (Files.notExists(path)) {
                Files.createDirectories(path);
            }
        }
    }

    /**
     * 预热 Chromium：提前把浏览器下载/启动问题暴露在日志里。
     * 修复：原实现没有 try/catch，浏览器缺失会直接让整个应用启动失败。
     */
    private void warmUpBrowser() {
        try {
            this.playwrightManager.warmUp();
        } catch (Throwable e) {
            LOG.warn("Playwright / Chromium 不可用，依赖截图的功能（markdown 转图等）将无法使用：{}", e.getMessage());
        }
    }
}
