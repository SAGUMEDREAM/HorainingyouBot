package cc.thonly.horainingyoubot.event.internal;

import cc.thonly.horainingyoubot.plugin.ResourceOwners;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;

/**
 * 事件总线。
 *
 * <p>线程安全：监听器列表使用 {@link CopyOnWriteArrayList}，派发时对快照迭代，
 * 因此监听器在回调中注册/注销自己不会触发 {@code ConcurrentModificationException}。</p>
 *
 * <p>派发顺序：先按事件精确类型匹配；若无监听器，再沿父类链向上查找，
 * 这样注册在父事件类型上的监听器也能收到子事件。</p>
 *
 * <p>高频消息事件可用 {@link #postAsync(Object)} 派发到虚拟线程，避免慢监听器
 * 阻塞 Shiro 的消息分发线程；{@code BLOCKING} 语义只对同步 {@link #post(Object)} 生效。</p>
 */
public class EventBus {
    private static final org.slf4j.Logger LOG =
            org.slf4j.LoggerFactory.getLogger(EventBus.class);

    /** 异步派发并发上限，防止消息洪峰无限堆积虚拟线程。 */
    private static final Semaphore ASYNC_PERMITS = new Semaphore(256);
    private static final ExecutorService ASYNC_EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private final Map<Class<?>, List<ListenerWrapper>> listeners = new ConcurrentHashMap<>();

    /** 归属门禁：返回 false 时该归属者的监听器被跳过（插件停用/卸载时使用）。 */
    private volatile java.util.function.Predicate<String> ownerGate = owner -> true;

    protected EventBus() {

    }

    /** 设置归属门禁，由插件管理器注入。 */
    public void setOwnerGate(java.util.function.Predicate<String> gate) {
        this.ownerGate = gate == null ? (owner -> true) : gate;
    }

    public <E> void register(
            Class<E> eventType,
            EventPriority priority,
            BotEventListener<E> listener
    ) {
        this.register(eventType, priority, listener, ResourceOwners.current());
    }

    public <E> void register(
            Class<E> eventType,
            EventPriority priority,
            BotEventListener<E> listener,
            String owner
    ) {
        List<ListenerWrapper> list = this.listeners.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>());
        list.add(new ListenerWrapper(priority, listener, owner == null ? ResourceOwners.CORE : owner));
        list.sort(Comparator.comparing(ListenerWrapper::priority));
    }

    public <E> void registerType(Class<E> eventType) {
        this.listeners.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>());
    }

    /** 注销一个具体监听器。 */
    public <E> boolean unregister(Class<E> eventType, BotEventListener<E> listener) {
        List<ListenerWrapper> list = this.listeners.get(eventType);
        if (list == null) {
            return false;
        }
        return list.removeIf(wrapper -> wrapper.listener() == listener);
    }

    /** 注销某个归属者的全部监听器，返回移除数量。 */
    public int unregisterOwner(String owner) {
        int removed = 0;
        for (List<ListenerWrapper> list : this.listeners.values()) {
            int before = list.size();
            list.removeIf(wrapper -> owner.equals(wrapper.owner()));
            removed += before - list.size();
        }
        return removed;
    }

    /** 统计某个归属者当前的监听器数量。 */
    public int countOwner(String owner) {
        int count = 0;
        for (List<ListenerWrapper> list : this.listeners.values()) {
            for (ListenerWrapper wrapper : list) {
                if (owner.equals(wrapper.owner())) {
                    count++;
                }
            }
        }
        return count;
    }

    public <E> EventResult post(E event) {
        List<ListenerWrapper> list = this.resolveListeners(event.getClass());
        if (list == null || list.isEmpty()) {
            return EventResult.PASS;
        }

        for (ListenerWrapper wrapper : list) {
            // 插件被停用/卸载后，其监听器不再生效
            if (!this.ownerGate.test(wrapper.owner())) {
                continue;
            }
            @SuppressWarnings("unchecked")
            BotEventListener<E> listener = (BotEventListener<E>) wrapper.listener();

            EventResult result;
            try {
                result = listener.onEvent(event);
            } catch (RuntimeException ex) {
                // 单个监听器抛错不应中断整条事件链
                LOG.error("事件监听器执行异常 [{}] owner={}", event.getClass().getSimpleName(), wrapper.owner(), ex);
                continue;
            }

            if (result == EventResult.BLOCKING) {
                return EventResult.BLOCKING;
            }
        }

        return EventResult.PASS;
    }

    /**
     * 异步派发事件。
     *
     * <p>立即返回，监听器在虚拟线程中按优先级顺序执行；适用于 RECEIVE_ANY 这类
     * 高频、允许延迟的事件。{@code BLOCKING} 返回值在异步模式下不会中断事件链。</p>
     */
    public <E> void postAsync(E event) {
        if (!ASYNC_PERMITS.tryAcquire()) {
            LOG.warn("事件异步队列已满，丢弃事件 {}", event.getClass().getSimpleName());
            return;
        }
        try {
            ASYNC_EXECUTOR.execute(() -> {
                try {
                    this.post(event);
                } finally {
                    ASYNC_PERMITS.release();
                }
            });
        } catch (RejectedExecutionException e) {
            ASYNC_PERMITS.release();
            LOG.warn("事件异步派发被拒绝：{}", event.getClass().getSimpleName());
        }
    }

    private List<ListenerWrapper> resolveListeners(Class<?> type) {
        List<ListenerWrapper> exact = this.listeners.get(type);
        if (exact != null && !exact.isEmpty()) {
            return exact;
        }
        Class<?> superClass = type.getSuperclass();
        while (superClass != null && superClass != Object.class) {
            List<ListenerWrapper> parent = this.listeners.get(superClass);
            if (parent != null && !parent.isEmpty()) {
                return parent;
            }
            superClass = superClass.getSuperclass();
        }
        return exact;
    }

    /** 清空所有监听器，但保留已注册的事件类型。 */
    public void clear() {
        List<Class<?>> busKeys = new ArrayList<>(this.listeners.keySet());
        this.listeners.clear();
        for (Class<?> busKey : busKeys) {
            this.listeners.put(busKey, new CopyOnWriteArrayList<>());
        }
    }
}
