package cc.thonly.horainingyoubot.util;

import cc.thonly.horainingyoubot.CorePlugin;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 简易游戏刻延迟任务队列。
 *
 * <p>修复点：</p>
 * <ul>
 *   <li>原实现使用普通 {@link java.util.ArrayList}，调度线程遍历时其它线程
 *       {@code create()} 会抛 {@code ConcurrentModificationException}，现改为
 *       {@link CopyOnWriteArrayList}；</li>
 *   <li>任务体抛异常会导致整轮 tick 中断，现做单任务兜底；</li>
 *   <li>新增 {@link #clear()} 供整体重载时安全清空。</li>
 * </ul>
 */
@Setter
@Getter
@ToString
public class DeferTask {

    private static final Logger LOG = LoggerFactory.getLogger(DeferTask.class);

    private static final List<DeferTask> TASKS = new CopyOnWriteArrayList<>();

    private final int serverId;
    private float leftTime;
    private Runnable action;

    public DeferTask(int serverId, float leftTime, Runnable action) {
        this.serverId = serverId;
        this.leftTime = leftTime;
        this.action = action;
        TASKS.add(this);
    }

    public static DeferTask create(int server, float second, Runnable action) {
        return new DeferTask(server, second, action);
    }

    public static void when(int server, BooleanPredicate predicate, float intervalSeconds, Runnable action, Runnable elseAction) {
        create(server, intervalSeconds, () -> {
            if (predicate.get()) {
                action.run();
            } else {
                elseAction.run();
                when(server, predicate, intervalSeconds, action, elseAction);
            }
        });
    }

    public static void repeat(int server, int times, float intervalSeconds, Runnable action) {
        if (times <= 0) {
            return;
        }
        create(server, intervalSeconds, () -> {
            action.run();
            repeat(server, times - 1, intervalSeconds, action);
        });
    }

    public static void tick(int serverId) {
        for (DeferTask task : TASKS) {
            if (task.serverId != serverId) {
                continue;
            }
            try {
                task.tick();
            } catch (RuntimeException e) {
                LOG.error("延迟任务执行异常，已移除该任务", e);
                TASKS.remove(task);
            }
        }
    }

    public static int getId() {
        return CorePlugin.START_ID;
    }

    /** 清空所有待执行任务。 */
    public static void clear() {
        TASKS.clear();
    }

    public static int pendingCount() {
        return TASKS.size();
    }

    public void stop() {
        TASKS.remove(this);
    }

    public synchronized boolean tick() {
        this.leftTime -= 1;
        if (this.leftTime <= 0) {
            this.action.run();
            TASKS.remove(this);
            return true;
        }
        return false;
    }

    public interface BooleanPredicate {
        Boolean get();
    }
}
