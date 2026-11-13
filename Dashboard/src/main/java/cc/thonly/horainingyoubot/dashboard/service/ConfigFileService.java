package cc.thonly.horainingyoubot.dashboard.service;

import cc.thonly.horainingyoubot.dashboard.DashboardException;
import cc.thonly.horainingyoubot.dashboard.DashboardSettings;
import cc.thonly.horainingyoubot.service.ShopService;
import com.google.gson.JsonParser;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 白名单配置文件的读取与保存。
 *
 * <p>只允许编辑 {@code config/} 下的固定几个文件，路径经过规范化校验，杜绝穿越。
 * 保存前做格式校验、自动备份并原子替换；{@code dashboard.yml} 中的口令散列在读取时隐藏。</p>
 */
@Service
public class ConfigFileService {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final long MAX_BYTES = 1024 * 1024L;
    private static final String MASK = "******";
    private static final Pattern PASSWORD_LINE =
            Pattern.compile("(?m)^(\\s*password-hash\\s*:\\s*).*$");

    /** 允许编辑的文件（相对工作目录）。 */
    private static final List<String> ALLOWED = List.of(
            "config/bot.yml",
            "config/shop.yml",
            "config/dashboard.yml",
            "config/plugins.json",
            "config/plugins.txt"
    );

    private final ShopService shopService;

    public ConfigFileService(ShopService shopService) {
        this.shopService = shopService;
    }

    public List<Map<String, Object>> list() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (String path : ALLOWED) {
            Path file = this.resolve(path);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("path", path);
            item.put("name", file.getFileName().toString());
            item.put("exists", Files.isRegularFile(file));
            if (Files.isRegularFile(file)) {
                try {
                    item.put("size", Files.size(file));
                    item.put("modifiedAt", Files.getLastModifiedTime(file).toString());
                } catch (IOException e) {
                    item.put("size", 0);
                }
            }
            result.add(item);
        }
        return result;
    }

    public Map<String, Object> read(String path) {
        Path file = this.resolve(path);
        if (!Files.isRegularFile(file)) {
            throw DashboardException.notFound("配置文件不存在：" + path);
        }
        try {
            String content = Files.readString(file, StandardCharsets.UTF_8);
            boolean masked = path.equals("config/dashboard.yml");
            if (masked) {
                content = PASSWORD_LINE.matcher(content).replaceAll("$1\"" + MASK + "\"");
            }
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("path", path);
            payload.put("content", content);
            payload.put("masked", masked);
            payload.put("size", Files.size(file));
            payload.put("modifiedAt", Files.getLastModifiedTime(file).toString());
            return payload;
        } catch (IOException e) {
            throw DashboardException.badRequest("读取配置文件失败：" + e.getMessage());
        }
    }

    public Map<String, Object> save(String path, String content) {
        Path file = this.resolve(path);
        if (content == null) {
            throw DashboardException.badRequest("配置内容不能为空");
        }
        if (content.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw DashboardException.badRequest("配置内容超过 1MB 限制");
        }
        if (path.endsWith(".yml")) {
            this.validateYaml(content);
        } else if (path.endsWith(".json")) {
            this.validateJson(content);
        }
        String finalContent = content;
        if (path.equals("config/dashboard.yml")) {
            finalContent = this.restorePasswordHash(file, content);
        }
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            this.backup(file);
            this.atomicWrite(file, finalContent);
        } catch (IOException e) {
            throw DashboardException.badRequest("保存配置文件失败：" + e.getMessage());
        }
        if (path.equals("config/shop.yml")) {
            this.shopService.load();
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", true);
        payload.put("path", path);
        payload.put("requiresRestart", path.equals("config/bot.yml")
                || path.equals("config/dashboard.yml")
                || path.equals("config/plugins.json"));
        payload.put("message", path.equals("config/shop.yml")
                ? "已保存并重新加载商店配置"
                : "已保存，部分配置需要重启后生效");
        return payload;
    }

    // ------------------------------------------------------------------
    // 校验 / 写盘
    // ------------------------------------------------------------------

    private Path resolve(String path) {
        if (path == null || path.isBlank() || !ALLOWED.contains(path)) {
            throw DashboardException.forbidden("不允许访问该配置文件");
        }
        Path configDir = Path.of("./config").toAbsolutePath().normalize();
        Path resolved = Path.of(path).toAbsolutePath().normalize();
        if (!resolved.startsWith(configDir)) {
            throw DashboardException.forbidden("非法配置路径");
        }
        return resolved;
    }

    private void validateYaml(String content) {
        try {
            Object root = new Yaml().load(content);
            if (!(root instanceof Map<?, ?>)) {
                throw DashboardException.badRequest("YAML 根节点必须是对象");
            }
        } catch (DashboardException e) {
            throw e;
        } catch (RuntimeException e) {
            throw DashboardException.badRequest("YAML 语法错误：" + e.getMessage());
        }
    }

    private void validateJson(String content) {
        try {
            if (!JsonParser.parseString(content).isJsonObject()) {
                throw DashboardException.badRequest("JSON 根节点必须是对象");
            }
        } catch (DashboardException e) {
            throw e;
        } catch (RuntimeException e) {
            throw DashboardException.badRequest("JSON 语法错误：" + e.getMessage());
        }
    }

    private String restorePasswordHash(Path file, String content) {
        if (!content.contains(MASK)) {
            return content;
        }
        String hash = "";
        try {
            if (Files.isRegularFile(file)) {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("password-hash:")) {
                        hash = trimmed.substring("password-hash:".length()).trim()
                                .replace("\"", "").replace("'", "");
                        break;
                    }
                }
            }
        } catch (IOException ignored) {
            // 读不到旧值就让用户自行填写
        }
        if (hash.isBlank()) {
            return content.replace("\"" + MASK + "\"", "\"\"");
        }
        // BCrypt 散列包含 $，替换串必须转义
        String replacement = "$1" + java.util.regex.Matcher.quoteReplacement("\"" + hash + "\"");
        return PASSWORD_LINE.matcher(content).replaceFirst(replacement);
    }

    private void backup(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return;
        }
        Path dir = DashboardSettings.backupDir();
        Files.createDirectories(dir);
        Path target = dir.resolve(file.getFileName() + "." + LocalDateTime.now().format(STAMP) + ".bak");
        Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private void atomicWrite(Path file, String content) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, content, StandardCharsets.UTF_8);
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
