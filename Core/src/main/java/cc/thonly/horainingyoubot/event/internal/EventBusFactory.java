package cc.thonly.horainingyoubot.event.internal;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class EventBusFactory {

    private static final EventBus BUS = new EventBus();
    private static final Map<Class<?>, EventKey<?>> KEYS = new ConcurrentHashMap<>();

    public static <E> void register(
            Class<E> type,
            EventPriority priority,
            BotEventListener<E> listener
    ) {
        BUS.register(type, priority, listener);
    }

    public static <E> boolean unregister(Class<E> type, BotEventListener<E> listener) {
        return BUS.unregister(type, listener);
    }

    /** 注销某个归属者的全部监听器，返回移除数量。 */
    public static int unregisterOwner(String owner) {
        return BUS.unregisterOwner(owner);
    }

    public static int countOwner(String owner) {
        return BUS.countOwner(owner);
    }

    public static <E> void registerType(Class<E> type) {
        BUS.registerType(type);
    }

    public static <E> EventResult post(E event) {
        return BUS.post(event);
    }

    /** 异步派发（高频消息事件使用），立即返回。 */
    public static <E> void postAsync(E event) {
        BUS.postAsync(event);
    }

    public static void clear() {
        BUS.clear();
    }

    /** 设置归属门禁，由插件管理器注入。 */
    public static void setOwnerGate(java.util.function.Predicate<String> gate) {
        BUS.setOwnerGate(gate);
    }

    public static EventBus bus() {
        return BUS;
    }

    @SuppressWarnings("unchecked")
    public static <E> EventKey<E> key(Class<E> type) {
        return (EventKey<E>) KEYS.computeIfAbsent(type, t -> {
            BUS.registerType(type);
            return new EventKey<>(type);
        });
    }
}
