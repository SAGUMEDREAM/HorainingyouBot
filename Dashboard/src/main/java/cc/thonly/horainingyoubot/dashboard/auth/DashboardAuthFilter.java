package cc.thonly.horainingyoubot.dashboard.auth;

import cc.thonly.horainingyoubot.dashboard.DashboardSettings;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * 面板 API 认证过滤器。
 *
 * <p>只保护 {@code /api/dashboard/**}：静态登录页必须保持匿名可访问。
 * GET / HEAD / OPTIONS 只校验会话，写操作额外校验 CSRF 令牌。</p>
 */
public class DashboardAuthFilter extends OncePerRequestFilter {

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    private final DashboardSettings settings;
    private final DashboardAuthService authService;

    public DashboardAuthFilter(DashboardSettings settings, DashboardAuthService authService) {
        this.settings = settings;
        this.authService = authService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!this.settings.enabled()) {
            filterChain.doFilter(request, response);
            return;
        }
        String path = request.getRequestURI();
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && path.startsWith(context)) {
            path = path.substring(context.length());
        }
        if (!path.startsWith("/api/dashboard/")) {
            filterChain.doFilter(request, response);
            return;
        }

        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Pragma", "no-cache");

        String ip = this.authService.clientIp(request);
        if (!this.settings.isIpAllowed(ip)) {
            this.reject(response, HttpServletResponse.SC_FORBIDDEN, "来源 IP 不在允许范围内");
            return;
        }
        // 登录与「当前会话状态」允许匿名访问，前端才能无刷新判断是否需要登录
        if (path.equals("/api/dashboard/auth/login")
                || (path.equals("/api/dashboard/auth/session") && "GET".equalsIgnoreCase(request.getMethod()))) {
            filterChain.doFilter(request, response);
            return;
        }
        if (!this.authService.isAuthenticated(request)) {
            this.reject(response, HttpServletResponse.SC_UNAUTHORIZED, "未登录或会话已过期");
            return;
        }
        if (!SAFE_METHODS.contains(request.getMethod().toUpperCase())) {
            String token = request.getHeader(DashboardAuthService.CSRF_HEADER);
            if (!this.authService.verifyCsrf(request, token)) {
                this.reject(response, HttpServletResponse.SC_FORBIDDEN, "CSRF 校验失败，请刷新页面重试");
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"success\":false,\"error\":\"" + message + "\"}");
    }
}
