package cc.thonly.horainingyoubot.plugin;

import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.core.SpringContextHolder;
import cc.thonly.horainingyoubot.event.internal.BotEventListener;
import cc.thonly.horainingyoubot.event.internal.EventKey;
import cc.thonly.horainingyoubot.event.internal.EventPriority;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * {@link PluginContext} 的默认实现，绑定到某个 {@link PluginContainer}。
 *
 * <p>所有通过它注册的资源都会归属到插件 id，并在插件卸载时自动回收；
 * 定时任务还会额外登记到容器，卸载时一并取消。</p>
 */
public class PluginContextImpl implements PluginContext {

    private final PluginContainer container;
    private final Commands commands;
    private final Path dataDir;
    private final Logger logger;
    private final PluginScheduler scheduler;

    public PluginContextImpl(PluginContainer container,
                             Commands commands,
                             Path dataDir,
                             PluginScheduler scheduler) {
        this.container = container;
        this.commands = commands;
        this.dataDir = dataDir;
        this.scheduler = scheduler;
        this.logger = LoggerFactory.getLogger("plugin." + container.id());
    }

    @Override
    public String pluginId() {
        return this.container.id();
    }

    @Override
    public Path dataDir() {
        try {
            Files.createDirectories(this.dataDir);
        } catch (Exception e) {
            this.logger.warn("无法创建插件数据目录 {}: {}", this.dataDir, e.getMessage());
        }
        return this.dataDir;
    }

    @Override
    public Commands commands() {
        return this.commands;
    }

    @Override
    public void registerCommand(CommandNode root) {
        ResourceOwners.runAs(this.pluginId(), () -> this.commands.registerCommand(root));
    }

    @Override
    public void registerCommand(CommandEntrypoint entrypoint) {
        ResourceOwners.runAs(this.pluginId(), () -> this.commands.registerCommand(entrypoint));
    }

    @Override
    public <T> void listen(EventKey<T> key, BotEventListener<T> listener) {
        ResourceOwners.runAs(this.pluginId(), () -> key.register(listener));
    }

    @Override
    public <T> void listen(EventKey<T> key, EventPriority priority, BotEventListener<T> listener) {
        ResourceOwners.runAs(this.pluginId(), () -> key.register(priority, listener));
    }

    @Override
    public ScheduledFuture<?> schedule(Runnable task, long delay, TimeUnit unit) {
        ScheduledFuture<?> future = this.scheduler.schedule(this.wrap(task), delay, unit);
        this.container.trackTask(future);
        return future;
    }

    @Override
    public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, long initialDelay, long period, TimeUnit unit) {
        ScheduledFuture<?> future = this.scheduler.scheduleAtFixedRate(this.wrap(task), initialDelay, period, unit);
        this.container.trackTask(future);
        return future;
    }

    private Runnable wrap(Runnable task) {
        return () -> {
            // 插件被禁用/卸载后，残留任务不应继续执行
            if (!this.container.state().isActive()) {
                return;
            }
            try {
                task.run();
            } catch (RuntimeException e) {
                this.logger.error("插件 {} 的定时任务执行异常", this.pluginId(), e);
            }
        };
    }

    @Override
    public <T> T bean(Class<T> type) {
        return SpringContextHolder.getBean(type);
    }

    @Override
    public <T> T create(Class<T> type) {
        return SpringContextHolder.getBeanFactory().createBean(type);
    }

    @Override
    public Logger log() {
        return this.logger;
    }
}
