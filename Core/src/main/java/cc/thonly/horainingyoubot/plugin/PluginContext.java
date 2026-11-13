package cc.thonly.horainingyoubot.plugin;

import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.event.internal.BotEventListener;
import cc.thonly.horainingyoubot.event.internal.EventKey;
import cc.thonly.horainingyoubot.event.internal.EventPriority;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 插件运行上下文。
 *
 * <p>插件生命周期方法 {@link BotPlugin#onLoad(PluginContext)} 会收到该对象。
 * <b>通过本对象注册的命令、事件监听、定时任务都会被框架记录归属</b>，
 * 插件被卸载时会自动注销，插件作者无需手动清理。</p>
 *
 * <p>注意：如果绕过本对象、直接调用 {@code Commands.registerCommand(...)} 或
 * {@code EventKey.register(...)}，在插件 {@code onLoad} 执行期间同样会被归属到当前插件
 * （框架使用线程上下文标记），但在其它线程/其它时机注册的资源无法自动回收。</p>
 */
public interface PluginContext {

    /** 当前插件 id。 */
    String pluginId();

    /** 当前插件私有的数据目录（已创建），插件应把持久化文件放在这里。 */
    Path dataDir();

    /** 命令注册中心（只读用途，建议使用 {@link #registerCommand}）。 */
    Commands commands();

    /** 注册一个根命令节点，归属当前插件。 */
    void registerCommand(CommandNode root);

    /** 注册一个命令入口点，归属当前插件。 */
    void registerCommand(CommandEntrypoint entrypoint);

    /** 注册事件监听（默认优先级）。 */
    <T> void listen(EventKey<T> key, BotEventListener<T> listener);

    /** 注册事件监听（指定优先级）。 */
    <T> void listen(EventKey<T> key, EventPriority priority, BotEventListener<T> listener);

    /** 提交一次性延迟任务，插件卸载时自动取消。 */
    ScheduledFuture<?> schedule(Runnable task, long delay, TimeUnit unit);

    /** 提交周期任务，插件卸载时自动取消。 */
    ScheduledFuture<?> scheduleAtFixedRate(Runnable task, long initialDelay, long period, TimeUnit unit);

    /** 获取 Spring 容器中的 Bean。 */
    <T> T bean(Class<T> type);

    /**
     * 创建一个插件内部的类实例，并由 Spring 完成依赖注入。
     *
     * <p>插件被打成外部 jar 后，其命令类不在宿主 classpath 上，不会被组件扫描；
     * 插件应在 {@code onLoad} 中通过本方法创建命令实例。</p>
     */
    <T> T create(Class<T> type);

    /** 当前插件的日志器。 */
    Logger log();
}
