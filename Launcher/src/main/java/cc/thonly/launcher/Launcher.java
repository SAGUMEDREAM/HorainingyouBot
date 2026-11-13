package cc.thonly.launcher;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 轻量启动器：只负责把 {@code lib/} 下的 jar 组成类路径，然后启动 Spring Boot 主程序。
 *
 * <p>发行包结构：</p>
 * <pre>
 * ├── launcher.jar
 * ├── lib/       核心与第三方依赖
 * ├── plugins/   业务插件 jar
 * ├── config/
 * ├── data/
 * ├── temp/
 * └── logs/
 * </pre>
 */
public final class Launcher {

    private static URLClassLoader classLoader;

    private Launcher() {
    }

    public static void main(String[] args) throws Exception {
        applyPendingRestore();
        Path libDir = Path.of("lib").toAbsolutePath().normalize();
        if (!Files.isDirectory(libDir)) {
            System.err.println("[Launcher] 找不到 lib 目录：" + libDir);
            System.err.println("[Launcher] 请在发行包根目录执行：java -jar launcher.jar");
            System.exit(1);
            return;
        }

        List<URL> urls = new ArrayList<>();
        try (Stream<Path> stream = Files.list(libDir)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase().endsWith(".jar"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .forEach(path -> {
                        try {
                            urls.add(path.toUri().toURL());
                        } catch (Exception e) {
                            throw new IllegalStateException("无法加载依赖：" + path, e);
                        }
                    });
        }

        if (urls.isEmpty()) {
            System.err.println("[Launcher] lib 目录中没有 jar 文件：" + libDir);
            System.exit(1);
            return;
        }

        classLoader = new URLClassLoader("horainingyoubot", urls.toArray(URL[]::new),
                Launcher.class.getClassLoader());
        Thread.currentThread().setContextClassLoader(classLoader);

        System.out.println("[Launcher] 已加载 " + urls.size() + " 个依赖，启动主程序...");
        Class<?> application = Class.forName(
                "cc.thonly.horainingyoubot.HorainingyouBotApplication", true, classLoader);
        application.getMethod("main", String[].class).invoke(null, (Object) args);
    }

    /**
     * 应用管理面板暂存的数据库恢复。
     *
     * <p>面板运行期间无法安全替换 SQLite 文件，因此把上传的库写入
     * {@code data/restore-pending.db}，由启动器在下次启动、Spring 建立连接池之前完成替换。</p>
     */
    private static void applyPendingRestore() {
        Path pending = Path.of("data/restore-pending.db");
        if (!Files.isRegularFile(pending)) {
            return;
        }
        Path database = Path.of("bot-data.db");
        Path backupDir = Path.of("config/backups");
        try {
            Files.createDirectories(backupDir);
            if (Files.isRegularFile(database)) {
                String stamp = LocalDateTime.now()
                        .format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
                Files.copy(database, backupDir.resolve("pre-restore-" + stamp + ".db"),
                        StandardCopyOption.REPLACE_EXISTING);
            }
            // WAL / SHM 属于旧库，必须一并移除，否则会与新库不匹配
            Files.deleteIfExists(Path.of("bot-data.db-wal"));
            Files.deleteIfExists(Path.of("bot-data.db-shm"));
            Files.move(pending, database, StandardCopyOption.REPLACE_EXISTING);
            System.out.println("[Launcher] 已应用待恢复数据库，原数据库已备份到 config/backups/");
        } catch (Exception e) {
            System.err.println("[Launcher] 应用待恢复数据库失败：" + e.getMessage());
        }
    }
}
