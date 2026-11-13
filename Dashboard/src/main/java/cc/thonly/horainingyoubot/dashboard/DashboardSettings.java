package cc.thonly.horainingyoubot.dashboard;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 管理面板配置。
 *
 * <p>配置文件位于 {@code config/dashboard.yml}。首次启动时自动生成并随机生成管理密码，
 * 密码明文<b>只打印一次</b>到控制台，文件中只保存 BCrypt 散列。</p>
 *
 * <p>安全默认值：只监听 {@code 127.0.0.1}，独立端口 {@code 9921}；
 * 如需远程访问，必须显式修改 {@code bind-address} 并配置 {@code allowed-ips}。</p>
 */
@Component
public class DashboardSettings {

    private static final Path CONFIG = Path.of("./config/dashboard.yml");
    private static final Path BACKUP_DIR = Path.of("./config/backups");
    private static final Pattern PASSWORD_LINE =
            Pattern.compile("(?m)^(\\s*password-hash\\s*:\\s*).*$");
    private static final String PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";

    private final boolean enabled;
    private final int port;
    private final String bindAddress;
    private final String passwordHash;
    private final String envPassword;
    private final int sessionTimeoutMinutes;
    private final List<String> allowedIps;
    private final int loginMaxAttempts;
    private final int loginWindowMinutes;
    private final int blockMinutes;
    private final boolean trustProxy;

    public DashboardSettings() {
        Map<String, Object> node = this.loadNode();
        this.enabled = bool(node.get("enabled"), true);
        this.port = integer(node.get("port"), 9921);
        this.bindAddress = text(node.get("bind-address"), "127.0.0.1");
        this.sessionTimeoutMinutes = Math.max(5, integer(node.get("session-timeout-minutes"), 120));
        this.allowedIps = stringList(node.get("allowed-ips"));
        this.loginMaxAttempts = Math.max(1, integer(node.get("login-max-attempts"), 5));
        this.loginWindowMinutes = Math.max(1, integer(node.get("login-window-minutes"), 5));
        this.blockMinutes = Math.max(1, integer(node.get("block-minutes"), 10));
        this.trustProxy = bool(node.get("trust-proxy"), false);

        String env = System.getenv("DASHBOARD_PASSWORD");
        this.envPassword = (env == null || env.isBlank()) ? null : env;

        String stored = text(node.get("password-hash"), "");
        if (this.envPassword != null) {
            if (!Files.isRegularFile(CONFIG)) {
                try {
                    this.writeDefaultConfig("");
                } catch (IOException e) {
                    System.out.println("[Dashboard] 写入 config/dashboard.yml 失败：" + e.getMessage());
                }
            }
            this.passwordHash = stored;
        } else if (stored.isBlank() || !stored.startsWith("$2")) {
            this.passwordHash = this.resetPassword();
        } else {
            this.passwordHash = stored;
        }
    }

    // ------------------------------------------------------------------
    // 配置读写
    // ------------------------------------------------------------------

    private Map<String, Object> loadNode() {
        try {
            if (!Files.isDirectory(CONFIG.getParent())) {
                Files.createDirectories(CONFIG.getParent());
            }
            if (!Files.isRegularFile(CONFIG)) {
                // 交给 resetPassword() 生成并打印初始密码，这里不落盘
                return Map.of();
            }
            Object root = new Yaml().load(Files.readString(CONFIG, StandardCharsets.UTF_8));
            if (root instanceof Map<?, ?> map) {
                Object node = map.get("dashboard");
                if (node instanceof Map<?, ?> dashboard) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> result = (Map<String, Object>) dashboard;
                    return result;
                }
            }
            System.out.println("[Dashboard] config/dashboard.yml 结构不合法，使用默认配置");
        } catch (Exception e) {
            System.out.println("[Dashboard] 读取 config/dashboard.yml 失败：" + e.getMessage());
        }
        return Map.of();
    }

    private void writeDefaultConfig(String hash) throws IOException {
        String content = """
                # 管理面板配置
                # 修改 bind-address 为 0.0.0.0 时，请务必配置 allowed-ips 限制来源地址。
                dashboard:
                  enabled: true
                  port: 9921
                  bind-address: 127.0.0.1
                  # BCrypt 散列；留空会在下次启动时重新生成随机密码
                  password-hash: "%s"
                  session-timeout-minutes: 120
                  # 为空表示不限制来源 IP；支持精确 IP、前缀通配（192.168.*）与 CIDR（10.0.0.0/8）
                  allowed-ips: []
                  login-max-attempts: 5
                  login-window-minutes: 5
                  block-minutes: 10
                  # 部署在 Nginx 等反向代理之后时设为 true，使用 X-Forwarded-For 判断来源 IP
                  trust-proxy: false
                """.formatted(hash);
        Files.writeString(CONFIG, content, StandardCharsets.UTF_8);
    }

    /** 生成新密码并落盘，返回散列。密码明文打印一次。 */
    private String resetPassword() {
        String password = this.randomPassword();
        String hash = this.hashOf(password);
        try {
            if (!Files.isDirectory(CONFIG.getParent())) {
                Files.createDirectories(CONFIG.getParent());
            }
            if (Files.isRegularFile(CONFIG)) {
                // 只替换口令散列，保留用户已经调整过的端口 / 白名单等设置
                String existing = Files.readString(CONFIG, StandardCharsets.UTF_8);
                // BCrypt 散列本身含有 $，必须转义替换串，否则会被当成正则分组引用
                String replacement = "$1" + java.util.regex.Matcher.quoteReplacement("\"" + hash + "\"");
                String updated = PASSWORD_LINE.matcher(existing).replaceFirst(replacement);
                if (updated.equals(existing)) {
                    updated = existing + System.lineSeparator()
                            + "  password-hash: \"" + hash + "\"" + System.lineSeparator();
                }
                Files.writeString(CONFIG, updated, StandardCharsets.UTF_8);
            } else {
                this.writeDefaultConfig(hash);
            }
        } catch (IOException e) {
            System.out.println("[Dashboard] 写入 config/dashboard.yml 失败：" + e.getMessage());
        }
        this.printPassword(password);
        return hash;
    }

    private void printPassword(String password) {
        System.out.println();
        System.out.println("========================================================");
        System.out.println(" 管理面板已生成初始密码（仅显示这一次，请立即保存）：");
        System.out.println("   地址：http://127.0.0.1:" + this.port + "/dashboard/");
        System.out.println("   密码：" + password);
        System.out.println(" 修改密码：删除 config/dashboard.yml 中的 password-hash 后重启；");
        System.out.println("           或设置环境变量 DASHBOARD_PASSWORD 覆盖。");
        System.out.println("========================================================");
        System.out.println();
    }

    private String randomPassword() {
        SecureRandom random = new SecureRandom();
        StringBuilder builder = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            builder.append(PASSWORD_CHARS.charAt(random.nextInt(PASSWORD_CHARS.length())));
        }
        return builder.toString();
    }

    private String hashOf(String password) {
        return new BCryptPasswordEncoder().encode(password);
    }

    /** 校验明文密码。 */
    public boolean verifyPassword(String raw) {
        if (raw == null || raw.isEmpty()) {
            return false;
        }
        if (this.envPassword != null) {
            return MessageDigestSupport.constantTimeEquals(this.envPassword, raw);
        }
        if (this.passwordHash == null || this.passwordHash.isBlank()) {
            return false;
        }
        try {
            return new BCryptPasswordEncoder().matches(raw, this.passwordHash);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** 判断来源 IP 是否在白名单内；白名单为空表示不限制。 */
    public boolean isIpAllowed(String ip) {
        if (this.allowedIps.isEmpty()) {
            return true;
        }
        if (ip == null || ip.isBlank()) {
            return false;
        }
        for (String rule : this.allowedIps) {
            if (matchesIp(rule, ip)) {
                return true;
            }
        }
        return false;
    }

    static boolean matchesIp(String rule, String ip) {
        if (rule == null || rule.isBlank() || ip == null || ip.isBlank()) {
            return false;
        }
        String value = rule.trim();
        String target = ip.trim();
        if (value.equals(target)) {
            return true;
        }
        if (value.contains("/")) {
            return Cidr.contains(value, target);
        }
        if (value.endsWith("*")) {
            return target.startsWith(value.substring(0, value.length() - 1));
        }
        // IPv4 映射地址（::ffff:127.0.0.1）兼容
        String normalized = target.startsWith("::ffff:") ? target.substring(7) : target;
        return value.equals(normalized);
    }

    /** 备份目录，供配置与数据库备份共用。 */
    public static Path backupDir() {
        return BACKUP_DIR;
    }

    // ------------------------------------------------------------------
    // 基础类型解析
    // ------------------------------------------------------------------

    private static String text(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String result = String.valueOf(value).trim();
        return result.isEmpty() ? fallback : result;
    }

    private static boolean bool(Object value, boolean fallback) {
        if (value instanceof Boolean b) {
            return b;
        }
        if (value == null) {
            return fallback;
        }
        return Boolean.parseBoolean(String.valueOf(value));
    }

    private static int integer(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static List<String> stringList(Object value) {
        List<String> result = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item != null && !String.valueOf(item).isBlank()) {
                    result.add(String.valueOf(item).trim());
                }
            }
        } else if (value instanceof String text && !text.isBlank()) {
            for (String part : text.split(",")) {
                if (!part.isBlank()) {
                    result.add(part.trim());
                }
            }
        }
        return List.copyOf(result);
    }

    public boolean enabled() {
        return this.enabled;
    }

    public int port() {
        return this.port;
    }

    public String bindAddress() {
        return this.bindAddress;
    }

    public String passwordHash() {
        return this.passwordHash;
    }

    public int sessionTimeoutMinutes() {
        return this.sessionTimeoutMinutes;
    }

    public List<String> allowedIps() {
        return this.allowedIps;
    }

    public int loginMaxAttempts() {
        return this.loginMaxAttempts;
    }

    public int loginWindowMinutes() {
        return this.loginWindowMinutes;
    }

    public int blockMinutes() {
        return this.blockMinutes;
    }

    public boolean trustProxy() {
        return this.trustProxy;
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    private static final class MessageDigestSupport {
        static boolean constantTimeEquals(String a, String b) {
            byte[] x = a.getBytes(StandardCharsets.UTF_8);
            byte[] y = b.getBytes(StandardCharsets.UTF_8);
            if (x.length != y.length) {
                return false;
            }
            int diff = 0;
            for (int i = 0; i < x.length; i++) {
                diff |= x[i] ^ y[i];
            }
            return diff == 0;
        }
    }

    /** 极简 IPv4 CIDR 判断。 */
    private static final class Cidr {
        static boolean contains(String rule, String ip) {
            try {
                String[] parts = rule.split("/", 2);
                int prefix = Integer.parseInt(parts[1]);
                if (prefix < 0 || prefix > 32) {
                    return false;
                }
                long network = toLong(parts[0]);
                long target = toLong(ip);
                if (network < 0 || target < 0) {
                    return false;
                }
                long mask = prefix == 0 ? 0L : (0xFFFFFFFFL << (32 - prefix)) & 0xFFFFFFFFL;
                return (network & mask) == (target & mask);
            } catch (RuntimeException e) {
                return false;
            }
        }

        private static long toLong(String ip) {
            String[] segments = ip.trim().toLowerCase(Locale.ROOT).split("\\.");
            if (segments.length != 4) {
                return -1;
            }
            long result = 0;
            for (String segment : segments) {
                int value = Integer.parseInt(segment);
                if (value < 0 || value > 255) {
                    return -1;
                }
                result = (result << 8) | value;
            }
            return result;
        }
    }
}
