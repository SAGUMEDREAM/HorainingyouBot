package cc.thonly.horainingyoubot.command;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 命令冷却：按「用户 + 命令路径」记录上次执行时间。
 *
 * <p>由 {@link CommandNode#withCooldown(int)} 声明，消息处理层在真正执行命令前调用。
 * 只对声明了冷却的命令生效，不额外增加普通命令的开销。</p>
 */
@Component
public class CommandCooldown {

    /** 超过该数量时触发一次过期清理，避免长期运行后 Map 无界增长。 */
    private static final int CLEANUP_THRESHOLD = 10_000;
    private static final long MAX_KEEP_MILLIS = 10 * 60 * 1000L;

    private final Map<String, Long> lastRuns = new ConcurrentHashMap<>();

    /**
     * 尝试占用一次执行机会。
     *
     * @return {@code 0} 表示可以执行；大于 0 表示还需等待的秒数
     */
    public int tryAcquire(long userId, CommandNode node) {
        int cooldownSeconds = node.getCooldownSeconds();
        if (cooldownSeconds <= 0) {
            return 0;
        }
        long now = System.currentTimeMillis();
        long cooldownMillis = cooldownSeconds * 1000L;
        String key = node.path() + ":" + userId;

        int[] remaining = {0};
        this.lastRuns.compute(key, (k, last) -> {
            if (last != null) {
                long elapsed = now - last;
                if (elapsed < cooldownMillis) {
                    remaining[0] = (int) Math.max(1, (cooldownMillis - elapsed + 999) / 1000);
                    return last;
                }
            }
            return now;
        });

        this.cleanupIfNeeded(now);
        return remaining[0];
    }

    private void cleanupIfNeeded(long now) {
        if (this.lastRuns.size() < CLEANUP_THRESHOLD) {
            return;
        }
        long expireBefore = now - MAX_KEEP_MILLIS;
        this.lastRuns.entrySet().removeIf(entry -> entry.getValue() < expireBefore);
    }

    /** 供测试 / 重载使用。 */
    public void clear() {
        this.lastRuns.clear();
    }
}
