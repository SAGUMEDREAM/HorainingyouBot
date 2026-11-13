package cc.thonly.horainingyoubot.service;

import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.core.BotContainer;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;

@Service
public class BotServiceImpl {
    @Resource
    private BotContainer botContainer;

    public Optional<Bot> getBot(long botId) {
        return Optional.ofNullable(this.botContainer.robots.get(botId));
    }

    /** 当前已连接的 Bot 账号（只读视图）。 */
    public Map<Long, Bot> bots() {
        return Collections.unmodifiableMap(this.botContainer.robots);
    }

    /** 任取一个在线 Bot，用于需要 Bot 上下文的操作。 */
    public Optional<Bot> firstBot() {
        return this.botContainer.robots.values().stream().findFirst();
    }

    public boolean isOnline(Bot bot) {
        return bot != null && this.botContainer.robots.containsValue(bot);
    }
}
