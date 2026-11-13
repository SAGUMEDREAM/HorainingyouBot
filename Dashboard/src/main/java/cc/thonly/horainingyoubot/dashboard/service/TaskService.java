package cc.thonly.horainingyoubot.dashboard.service;

import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * 面板后台任务：插件安装、备份等耗时操作异步执行，前端通过任务 id 轮询结果。
 */
@Service
public class TaskService {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Map<String, Task> tasks = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "dashboard-task");
        thread.setDaemon(true);
        return thread;
    });

    public record TaskView(String id, String name, String status, String message,
                           String startedAt, String finishedAt) {
    }

    public String submit(String name, Supplier<String> action) {
        this.prune();
        String id = UUID.randomUUID().toString().replace("-", "");
        Task task = new Task(id, name);
        this.tasks.put(id, task);
        this.executor.submit(() -> {
            task.status = "RUNNING";
            try {
                String message = action.get();
                task.message = message == null ? "完成" : message;
                task.status = "SUCCESS";
            } catch (Throwable e) {
                task.message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                task.status = "FAILED";
            } finally {
                task.finishedAt = LocalDateTime.now().format(TIME);
            }
        });
        return id;
    }

    public TaskView get(String id) {
        Task task = this.tasks.get(id);
        return task == null ? null : task.view();
    }

    public List<TaskView> list() {
        List<TaskView> result = new ArrayList<>();
        for (Task task : this.tasks.values()) {
            result.add(task.view());
        }
        result.sort(Comparator.comparing(TaskView::startedAt).reversed());
        return result;
    }

    private void prune() {
        if (this.tasks.size() < 200) {
            return;
        }
        this.tasks.entrySet().removeIf(entry ->
                !"RUNNING".equals(entry.getValue().status));
    }

    @PreDestroy
    public void shutdown() {
        this.executor.shutdownNow();
    }

    private static final class Task {
        private final String id;
        private final String name;
        private final String startedAt = LocalDateTime.now().format(TIME);
        private volatile String status = "QUEUED";
        private volatile String message = "";
        private volatile String finishedAt;

        private Task(String id, String name) {
            this.id = id;
            this.name = name;
        }

        private TaskView view() {
            return new TaskView(this.id, this.name, this.status, this.message,
                    this.startedAt, this.finishedAt);
        }
    }
}
