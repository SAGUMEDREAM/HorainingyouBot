package cc.thonly.horainingyoubot.dashboard.service;

import cc.thonly.horainingyoubot.dashboard.DashboardException;
import cc.thonly.horainingyoubot.dashboard.DashboardSettings;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 数据库与配置备份。
 *
 * <p>数据库使用 SQLite 的 {@code VACUUM INTO} 生成一致性快照（运行中也能安全备份），
 * 再与 {@code config/} 下的配置文件一起打包为 zip。</p>
 */
@Service
public class BackupService {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final String PREFIX = "backup-";
    private static final byte[] SQLITE_HEADER =
            "SQLite format 3\u0000".getBytes(StandardCharsets.ISO_8859_1);

    private final JdbcTemplate jdbcTemplate;

    public BackupService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public String createBackup() throws IOException {
        Path dir = DashboardSettings.backupDir();
        Files.createDirectories(dir);
        String stamp = LocalDateTime.now().format(STAMP);
        Path tempDir = Files.createTempDirectory("horainingyoubot-backup-");
        Path snapshot = tempDir.resolve("bot-data.db");
        try {
            String escaped = snapshot.toAbsolutePath().toString().replace("'", "''");
            this.jdbcTemplate.execute("VACUUM INTO '" + escaped + "'");
            Path zip = dir.resolve(PREFIX + stamp + ".zip");
            try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
                this.addFile(out, snapshot, "bot-data.db");
                this.addConfigs(out);
            }
            return zip.getFileName().toString();
        } finally {
            try (var stream = Files.walk(tempDir)) {
                stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                        // 临时文件清理失败不影响备份结果
                    }
                });
            }
        }
    }

    private void addConfigs(ZipOutputStream out) throws IOException {
        Path config = Path.of("./config");
        if (!Files.isDirectory(config)) {
            return;
        }
        List<Path> files = new ArrayList<>();
        try (var stream = Files.list(config)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".yml")
                            || path.getFileName().toString().endsWith(".json")
                            || path.getFileName().toString().endsWith(".txt"))
                    .sorted()
                    .forEach(files::add);
        }
        for (Path file : files) {
            this.addFile(out, file, "config/" + file.getFileName());
        }
    }

    private void addFile(ZipOutputStream out, Path file, String entryName) throws IOException {
        if (!Files.isRegularFile(file)) {
            return;
        }
        out.putNextEntry(new ZipEntry(entryName));
        Files.copy(file, out);
        out.closeEntry();
    }

    public List<Map<String, Object>> list() {
        Path dir = DashboardSettings.backupDir();
        List<Map<String, Object>> result = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return result;
        }
        try (var stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().startsWith(PREFIX))
                    .filter(path -> path.getFileName().toString().endsWith(".zip"))
                    .sorted(Comparator.comparing((Path path) -> path.getFileName().toString()).reversed())
                    .forEach(path -> {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("name", path.getFileName().toString());
                        try {
                            item.put("size", Files.size(path));
                            item.put("createdAt", Files.getLastModifiedTime(path).toString());
                        } catch (IOException e) {
                            item.put("size", 0);
                        }
                        result.add(item);
                    });
        } catch (IOException e) {
            throw DashboardException.badRequest("读取备份目录失败：" + e.getMessage());
        }
        return result;
    }

    public Path find(String name) {
        if (name == null || !name.matches("backup-[0-9A-Za-z\\-]+\\.zip")) {
            throw DashboardException.forbidden("非法备份文件名");
        }
        Path file = DashboardSettings.backupDir().resolve(name).normalize();
        if (!Files.isRegularFile(file)) {
            throw DashboardException.notFound("备份不存在：" + name);
        }
        return file;
    }

    public void delete(String name) {
        Path file = this.find(name);
        try {
            Files.delete(file);
        } catch (IOException e) {
            throw DashboardException.badRequest("删除备份失败：" + e.getMessage());
        }
    }

    /**
     * 接收上传的数据库文件，写入待恢复位置。
     *
     * <p>运行中的 SQLite 连接持有文件句柄，无法安全热替换，因此由启动器在下次启动前应用。</p>
     */
    public Map<String, Object> stageRestore(InputStream input) {
        Path pending = Path.of("./data/restore-pending.db");
        try {
            Files.createDirectories(pending.getParent());
            Path temp = pending.resolveSibling("restore-pending.db.tmp");
            try (InputStream in = input) {
                Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
            }
            byte[] header = new byte[SQLITE_HEADER.length];
            try (InputStream in = Files.newInputStream(temp)) {
                int read = in.readNBytes(header, 0, header.length);
                if (read < header.length || !matchesSqliteHeader(header)) {
                    Files.deleteIfExists(temp);
                    throw DashboardException.badRequest("不是有效的 SQLite 数据库文件");
                }
            }
            Files.move(temp, pending, StandardCopyOption.REPLACE_EXISTING);
        } catch (DashboardException e) {
            throw e;
        } catch (IOException e) {
            throw DashboardException.badRequest("保存待恢复数据库失败：" + e.getMessage());
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", true);
        payload.put("requiresRestart", true);
        payload.put("message", "数据库已暂存，重启后由启动器自动应用（会先备份当前数据库）");
        return payload;
    }

    private static boolean matchesSqliteHeader(byte[] header) {
        for (int i = 0; i < SQLITE_HEADER.length; i++) {
            if (header[i] != SQLITE_HEADER[i]) {
                return false;
            }
        }
        return true;
    }

    public Map<String, Object> info() {
        Map<String, Object> payload = new LinkedHashMap<>();
        Path db = Path.of("./bot-data.db");
        try {
            long size = Files.isRegularFile(db) ? Files.size(db) : 0;
            Path wal = Path.of("./bot-data.db-wal");
            if (Files.isRegularFile(wal)) {
                size += Files.size(wal);
            }
            payload.put("databaseSize", size);
        } catch (IOException e) {
            payload.put("databaseSize", 0);
        }
        payload.put("databasePath", db.toAbsolutePath().normalize().toString());
        payload.put("backupDir", DashboardSettings.backupDir().toAbsolutePath().normalize().toString());
        payload.put("pendingRestore", Files.isRegularFile(Path.of("./data/restore-pending.db")));
        payload.put("backups", this.list().size());
        return payload;
    }

    /** 待恢复数据库的位置，启动器会读取并应用。 */
    public static Path pendingRestoreFile() {
        return Path.of("./data/restore-pending.db");
    }
}
