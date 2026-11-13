package cc.thonly.horainingyoubot.dashboard;

import org.apache.catalina.connector.Connector;
import org.springframework.boot.tomcat.TomcatWebServerFactory;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 管理面板端口与入口过滤器。
 *
 * <p>面板使用<b>独立端口</b>（默认 9921）与主服务（9920）分离：
 * 面板端口只允许访问 {@code /dashboard/**} 与 {@code /api/dashboard/**}，
 * 主端口则反过来禁止访问面板接口，避免把管理 API 暴露给业务端口。</p>
 */
@Configuration
public class DashboardServerConfig {

    /** 在主 Tomcat 上追加面板连接器。 */
    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> dashboardConnectorCustomizer(
            DashboardSettings settings) {
        return factory -> {
            if (!settings.enabled()) {
                return;
            }
            if (settings.port() <= 0 || settings.port() == factory.getPort()) {
                return;
            }
            Connector connector = new Connector(TomcatWebServerFactory.DEFAULT_PROTOCOL);
            connector.setPort(settings.port());
            if (settings.bindAddress() != null && !settings.bindAddress().isBlank()) {
                connector.setProperty("address", settings.bindAddress());
            }
            factory.addAdditionalConnectors(connector);
        };
    }

    @Bean
    public FilterRegistrationBean<DashboardPortFilter> dashboardPortFilter(DashboardSettings settings) {
        FilterRegistrationBean<DashboardPortFilter> registration =
                new FilterRegistrationBean<>(new DashboardPortFilter(settings));
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.setName("dashboardPortFilter");
        return registration;
    }
}
