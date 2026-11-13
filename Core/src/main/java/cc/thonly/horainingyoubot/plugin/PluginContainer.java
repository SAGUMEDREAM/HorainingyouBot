package cc.thonly.horainingyoubot.plugin;

import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;

/**
 * 插件的运行时容器：把「描述符 + 实例 + 类加载器 + 状态 + 已注册资源」绑定在一起。
 *
 * <p>卸载一个插件时，框架会依次：取消它提交的定时任务 → 注销它注册的命令与事件监听
 * → 调用 {@code onUnload()} → 关闭类加载器。因此只要插件通过
 * {@link PluginContext} 注册资源，就不会出现「卸载后监听还在跑」的泄漏。</p>
 */
public class PluginContainer {

    /** 插件来源。 */
    public enum Origin {
        /** 随主程序一起编译的内置插件。 */
        BUILTIN,
        /** 从 {@code plugins/} 目录加载的外部 jar 插件。 */
        EXTERNAL
    }

    private final PluginDescriptor descriptor;
    private final Origin origin;
    private final BotPlugin plugin;
    @Nullable
    private final PluginClassLoader classLoader;
    @Nullable
    private final Path jarPath;
    private final Instant discoveredAt = Instant.now();

    private final List<ScheduledFuture<?>> scheduledTasks = new CopyOnWriteArrayList<>();

    private volatile PluginState state = PluginState.DISCOVERED;
    private volatile String error = "";
    private volatile Instant loadedAt;

    public PluginContainer(PluginDescriptor descriptor,
                           Origin origin,
                           BotPlugin plugin,
                           @Nullable PluginClassLoader classLoader,
                           @Nullable Path jarPath) {
        this.descriptor = descriptor;
        this.origin = origin;
        this.plugin = plugin;
        this.classLoader = classLoader;
        this.jarPath = jarPath;
    }

    public PluginDescriptor descriptor() {
        return this.descriptor;
    }

    public String id() {
        return this.descriptor.id();
    }

    public Origin origin() {
        return this.origin;
    }

    public BotPlugin plugin() {
        return this.plugin;
    }

    @Nullable
    public PluginClassLoader classLoader() {
        return this.classLoader;
    }

    @Nullable
    public Path jarPath() {
        return this.jarPath;
    }

    public PluginState state() {
        return this.state;
    }

    public String error() {
        return this.error;
    }

    public Instant discoveredAt() {
        return this.discoveredAt;
    }

    @Nullable
    public Instant loadedAt() {
        return this.loadedAt;
    }

    public void markLoaded() {
        this.state = PluginState.LOADED;
        this.loadedAt = Instant.now();
        this.error = "";
    }

    public void markEnabled() {
        this.state = PluginState.ENABLED;
    }

    public void markDisabled() {
        this.state = PluginState.LOADED;
    }

    public void markUnloaded() {
        this.state = PluginState.UNLOADED;
    }

    public void markFailed(String message) {
        this.state = PluginState.FAILED;
        this.error = message == null ? "" : message;
    }

    public void trackTask(ScheduledFuture<?> future) {
        this.scheduledTasks.add(future);
    }

    /** 取消本插件提交的所有定时任务。 */
    public void cancelTasks() {
        for (ScheduledFuture<?> task : this.scheduledTasks) {
            try {
                task.cancel(true);
            } catch (RuntimeException ignored) {
                // 取消失败不应影响卸载流程
            }
        }
        this.scheduledTasks.clear();
    }

    public int scheduledTaskCount() {
        this.scheduledTasks.removeIf(ScheduledFuture::isDone);
        return this.scheduledTasks.size();
    }

    @Override
    public String toString() {
        return "PluginContainer{" + this.descriptor.id() + ", " + this.state + ", " + this.origin + "}";
    }
}
