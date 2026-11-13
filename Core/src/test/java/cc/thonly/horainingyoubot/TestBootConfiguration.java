package cc.thonly.horainingyoubot;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;

/**
 * 测试用的最小 Spring Boot 配置入口。
 *
 * <p>{@code @DataJpaTest} 需要一个 {@code @SpringBootConfiguration} 作为上下文来源，
 * 而 Core 模块本身不含启动类（启动类在 App 模块），因此这里提供一个空壳。</p>
 *
 * <p>{@code @EnableAutoConfiguration} 在这里的作用是注册「自动配置基准包」，
 * 让 {@code @DataJpaTest} 能定位实体与仓储；切片测试自身会用
 * {@code @OverrideAutoConfiguration(enabled = false)} 关掉无关的自动配置，
 * 因此不会拉起 Web 容器。</p>
 */
@SpringBootConfiguration
@EnableAutoConfiguration
public class TestBootConfiguration {
}
