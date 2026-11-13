package cc.thonly.horainingyoubot.plugin;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 插件共享调度器。
 *
 * <p>替代原来散落在各插件里的 {@code Executors.newSingleThreadScheduledExecutor()}：
 * 统一线程池可以避免插件卸载后线程泄漏，也让定时任务有统一的命名与异常兜底。</p>
 */
@Component
public class PluginScheduler {

    private static final Logger LOG = LoggerFactory.getLogger(PluginScheduler.class);

    private final ScheduledExecutorService executor;

    public PluginScheduler() {
        ThreadFactory factory = new ThreadFactory() {
            private final AtomicInteger seq = new AtomicInteger();

            @Override
            public Thread newThread(Runnable r) {
                Thread thread = new Thread(r, "plugin-scheduler-" + this.seq.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            }
        };
        this.executor = Executors.newScheduledThreadPool(4, factory);
    }

    public ScheduledFuture<?> schedule(Runnable task, long delay, TimeUnit unit) {
        return this.executor.schedule(this.guard(task), delay, unit);
    }

    public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, long initialDelay, long period, TimeUnit unit) {
        return this.executor.scheduleAtFixedRate(this.guard(task), initialDelay, period, unit);
    }

    private Runnable guard(Runnable task) {
        return () -> {
            try {
                task.run();
            } catch (Throwable e) {
                // 周期任务抛异常会导致后续调度被取消，这里统一兜底
                LOG.error("插件定时任务执行异常", e);
            }
        };
    }

    @PreDestroy
    public void shutdown() {
        this.executor.shutdownNow();
    }
}
