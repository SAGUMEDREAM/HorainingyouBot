package cc.thonly.horainingyoubot.dashboard.auth;

import cc.thonly.horainingyoubot.dashboard.DashboardSettings;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 管理面板认证。
 *
 * <p>只使用一个管理口令 + HttpOnly 会话 Cookie，不依赖 Spring Security 过滤链。
 * 额外的加固：</p>
 * <ul>
 *   <li>登录失败按 IP 计数，超限后临时封禁；</li>
 *   <li>登录成功时重建会话（防会话固定）；</li>
 *   <li>所有写操作要求 {@code X-CSRF-Token} 请求头与会话中的令牌一致；</li>
 *   <li>可选的来源 IP 白名单。</li>
 * </ul>
 */
@Service
public class DashboardAuthService {

    public static final String ATTR_AUTH = "dashboard.auth";
    public static final String ATTR_CSRF = "dashboard.csrf";
    public static final String ATTR_IP = "dashboard.loginIp";
    public static final String CSRF_HEADER = "X-CSRF-Token";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final DashboardSettings settings;
    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();

    public DashboardAuthService(DashboardSettings settings) {
        this.settings = settings;
    }

    /** 登录结果。成功时携带 CSRF 令牌。 */
    public record LoginResult(boolean success, String error, int retryAfterSeconds,
                              String csrfToken, int expiresInSeconds) {

        static LoginResult success(String csrf, int expires) {
            return new LoginResult(true, null, 0, csrf, expires);
        }

        static LoginResult wrongPassword() {
            return new LoginResult(false, "密码错误", 0, null, 0);
        }

        static LoginResult blocked(long seconds) {
            return new LoginResult(false, "尝试次数过多，请稍后再试", (int) Math.max(1, seconds), null, 0);
        }

        static LoginResult ipDenied() {
            return new LoginResult(false, "来源 IP 不在允许范围内", 0, null, 0);
        }
    }

    public LoginResult login(HttpServletRequest request, String password) {
        String ip = this.clientIp(request);
        if (!this.settings.isIpAllowed(ip)) {
            return LoginResult.ipDenied();
        }
        long now = System.currentTimeMillis();
        Attempt attempt = this.attempts.computeIfAbsent(ip, key -> new Attempt());
        long windowMillis = this.settings.loginWindowMinutes() * 60_000L;
        long blockMillis = this.settings.blockMinutes() * 60_000L;

        synchronized (attempt) {
            if (attempt.blockedUntil > now) {
                return LoginResult.blocked((attempt.blockedUntil - now) / 1000);
            }
            if (now - attempt.windowStart > windowMillis) {
                attempt.failures = 0;
                attempt.windowStart = now;
            }
            if (!this.settings.verifyPassword(password)) {
                attempt.failures++;
                if (attempt.failures >= this.settings.loginMaxAttempts()) {
                    attempt.failures = 0;
                    attempt.windowStart = 0;
                    attempt.blockedUntil = now + blockMillis;
                    return LoginResult.blocked(blockMillis / 1000);
                }
                return LoginResult.wrongPassword();
            }
            attempt.failures = 0;
            attempt.windowStart = 0;
            attempt.blockedUntil = 0;
        }

        // 防会话固定：登录成功后换一个新的会话
        HttpSession old = request.getSession(false);
        if (old != null) {
            try {
                old.invalidate();
            } catch (IllegalStateException ignored) {
                // 会话已失效
            }
        }
        HttpSession session = request.getSession(true);
        int timeoutSeconds = this.settings.sessionTimeoutMinutes() * 60;
        session.setMaxInactiveInterval(timeoutSeconds);
        String csrf = this.randomToken();
        session.setAttribute(ATTR_AUTH, Boolean.TRUE);
        session.setAttribute(ATTR_CSRF, csrf);
        session.setAttribute(ATTR_IP, ip);
        return LoginResult.success(csrf, timeoutSeconds);
    }

    public void logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            try {
                session.invalidate();
            } catch (IllegalStateException ignored) {
                // 会话已失效
            }
        }
    }

    public boolean isAuthenticated(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session != null && Boolean.TRUE.equals(session.getAttribute(ATTR_AUTH));
    }

    public String csrfToken(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object value = session.getAttribute(ATTR_CSRF);
        return value instanceof String token ? token : null;
    }

    public boolean verifyCsrf(HttpServletRequest request, String provided) {
        String expected = this.csrfToken(request);
        if (expected == null || provided == null) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8));
    }

    public String clientIp(HttpServletRequest request) {
        if (this.settings.trustProxy()) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            String realIp = request.getHeader("X-Real-IP");
            if (realIp != null && !realIp.isBlank()) {
                return realIp.trim();
            }
        }
        return request.getRemoteAddr();
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static final class Attempt {
        int failures;
        long windowStart;
        long blockedUntil;
    }
}
