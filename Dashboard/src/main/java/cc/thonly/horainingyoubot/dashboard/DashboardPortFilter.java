package cc.thonly.horainingyoubot.dashboard;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 端口隔离过滤器。
 *
 * <ul>
 *   <li>{@code /dashboard/**}、{@code /api/dashboard/**} 只允许从面板端口访问；</li>
 *   <li>其余路径只允许从主端口访问，避免管理接口被业务端口反向暴露。</li>
 * </ul>
 */
public class DashboardPortFilter extends OncePerRequestFilter {

    private final DashboardSettings settings;

    public DashboardPortFilter(DashboardSettings settings) {
        this.settings = settings;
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

        boolean dashboardPath = path.equals("/dashboard") || path.startsWith("/dashboard/")
                || path.equals("/api/dashboard") || path.startsWith("/api/dashboard/");
        int localPort = request.getLocalPort();
        boolean dashboardPort = localPort == this.settings.port();

        if (dashboardPath && !dashboardPort) {
            this.reject(response);
            return;
        }
        if (!dashboardPath && dashboardPort) {
            this.reject(response);
            return;
        }

        if (dashboardPath) {
            // 面板响应统一加安全头，禁止被 iframe 嵌套与 MIME 嗅探
            response.setHeader("X-Frame-Options", "DENY");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Referrer-Policy", "no-referrer");
            response.setHeader("Content-Security-Policy",
                    "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; "
                            + "img-src 'self' data: blob:; font-src 'self' data:; "
                            + "connect-src 'self'; frame-ancestors 'none'; base-uri 'self'");
        }
        filterChain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"error\":\"该端口不提供此路径\"}");
    }
}
