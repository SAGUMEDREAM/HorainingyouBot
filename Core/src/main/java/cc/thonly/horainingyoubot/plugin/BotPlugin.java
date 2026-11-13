package cc.thonly.horainingyoubot.plugin;

import java.util.List;

/**
 * 插件契约。
 *
 * <h2>最小实现</h2>
 * <pre>{@code
 * public class MyPlugin implements BotPlugin {
 *     @Override public String getId() { return "my_plugin"; }
 *
 *     @Override public void onLoad(PluginContext ctx) {
 *         ctx.registerCommand(CommandNode.createRoot("hello")
 *                 .withExecutor((bot, event, args) -> bot.sendMsg(event, "hi", false)));
 *     }
 * }
 * }</pre>
 *
 * <h2>生命周期</h2>
 * <pre>
 * 实例化 → 依赖注入 → onLoad(ctx) → onEnable() → [运行中] → onDisable() → onUnload() → 类加载器释放
 * </pre>
 *
 * <ul>
 *   <li>{@link #onLoad} 每个插件实例只调用一次，用于注册命令与事件；</li>
 *   <li>{@link #onEnable}/{@link #onDisable} 可被反复调用，用于开关插件；</li>
 *   <li>{@link #onUnload} 在插件被卸载/重载前调用，用于释放插件自己持有的外部资源
 *       （线程池、连接、文件句柄等）。框架注册的命令与监听会自动清理。</li>
 * </ul>
 */
public interface BotPlugin {

    /** 全局唯一 id，需匹配 {@code [a-z0-9][a-z0-9_-]{1,63}}。 */
    String getId();

    /** 展示名称，默认等于 id。 */
    default String getName() {
        return getId();
    }

    /** 插件版本，默认 {@code 1.0.0}。 */
    default String getVersion() {
        return "1.0.0";
    }

    /** 插件描述。 */
    default String getDescription() {
        return "";
    }

    /** 作者列表。 */
    default List<String> getAuthors() {
        return List.of();
    }

    /** 依赖的其它插件 id，框架会保证被依赖插件先加载。 */
    default List<String> getDepends() {
        return List.of();
    }

    /**
     * 由插件自行返回的描述符。默认根据上面的 getter 构造。
     * 外部 jar 插件通常无需覆写，框架会读取 jar 内 {@code plugin.json}。
     */
    default PluginDescriptor getDescriptor() {
        return new PluginDescriptor(
                getId(),
                getName(),
                getVersion(),
                getClass().getName(),
                getDescription(),
                getAuthors(),
                getDepends(),
                PluginDescriptor.CURRENT_API_VERSION
        );
    }

    /**
     * 插件加载：注册命令、事件监听、定时任务。
     *
     * @param context 插件上下文，通过它注册的资源会在卸载时自动回收
     */
    void onLoad(PluginContext context) throws Exception;

    /** 插件被启用。 */
    default void onEnable() throws Exception {
    }

    /** 插件被禁用。 */
    default void onDisable() throws Exception {
    }

    /** 插件被卸载前调用，用于释放插件自己持有的外部资源。 */
    default void onUnload() throws Exception {
    }
}
