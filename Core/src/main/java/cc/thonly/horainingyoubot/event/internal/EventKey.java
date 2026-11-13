package cc.thonly.horainingyoubot.event.internal;

/**
 * 事件通道句柄。
 *
 * <p>{@link #register} 会把监听器归属到「当前归属域」（见 {@code ResourceOwners}），
 * 在插件 {@code onLoad} 中注册的监听器会在插件卸载时自动注销。</p>
 */
public class EventKey<E> {

    private final Class<E> type;

    EventKey(Class<E> type) {
        this.type = type;
    }

    public void register(EventPriority priority, BotEventListener<E> listener) {
        EventBusFactory.register(this.type, priority, listener);
    }

    public void register(BotEventListener<E> listener) {
        register(EventPriority.NORMAL, listener);
    }

    /** 注销一个监听器。 */
    public boolean unregister(BotEventListener<E> listener) {
        return EventBusFactory.unregister(this.type, listener);
    }

    public EventResult post(E event) {
        return EventBusFactory.post(event);
    }

    /** 异步派发，立即返回；适合高频、允许延迟的消息事件。 */
    public void postAsync(E event) {
        EventBusFactory.postAsync(event);
    }

    public Class<E> type() {
        return this.type;
    }
}
