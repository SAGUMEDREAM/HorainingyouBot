package cc.thonly.horainingyoubot.event.internal;

/**
 * 监听器包装。
 *
 * @param priority 优先级，值越小越先执行
 * @param listener 监听器本体
 * @param owner    注册者（{@code core} 或插件 id），用于卸载插件时精确回收
 */
public record ListenerWrapper(
        EventPriority priority,
        BotEventListener<?> listener,
        String owner
) {
}
