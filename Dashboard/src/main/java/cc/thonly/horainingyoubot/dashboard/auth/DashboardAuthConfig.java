package cc.thonly.horainingyoubot.dashboard.auth;

import cc.thonly.horainingyoubot.dashboard.DashboardSettings;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 认证过滤器注册。必须排在端口隔离过滤器之后。
 */
@Configuration
public class DashboardAuthConfig {

    @Bean
    public FilterRegistrationBean<DashboardAuthFilter> dashboardAuthFilter(
            DashboardSettings settings, DashboardAuthService authService) {
        FilterRegistrationBean<DashboardAuthFilter> registration =
                new FilterRegistrationBean<>(new DashboardAuthFilter(settings, authService));
        registration.addUrlPatterns("/api/dashboard/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        registration.setName("dashboardAuthFilter");
        return registration;
    }
}
