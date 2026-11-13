package cc.thonly.horainingyoubot.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "bot")
public class BotProperties {

    private Long selfId = -1L;
    private Long ownerId = -1L;
    private Long botGroupId = -1L;
    /** 业务时区，签到 / 每日次数等「今天」判断使用。 */
    private String zoneId = "Asia/Shanghai";
    /** 对外可访问的本机文件服务地址（临时音频分发）。 */
    private String baseUrl = "http://127.0.0.1:9920";
}