package cc.thonly.horainingyoubot.dashboard.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.AppenderBase;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 内存日志缓冲 + SSE 推送。
 *
 * <p>把最近 1000 条日志保存在环形缓冲区，并实时推送给面板的日志页面。
 * 这样无需读取日志文件，也不会因为日志轮转丢失内容。</p>
 */
@Component
public class LogBufferAppender extends AppenderBase<ILoggingEvent> {

    private static final int CAPACITY = 1000;
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Deque<LogEntry> buffer = new ArrayDeque<>(CAPACITY);
    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
    private final ExecutorService sender = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "dashboard-log-sse");
        thread.setDaemon(true);
        return thread;
    });
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "dashboard-log-heartbeat");
        thread.setDaemon(true);
        return thread;
    });

    public record LogEntry(String time, String level, String logger, String message) {
    }

    @PostConstruct
    public void attach() {
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        this.setName("dashboardLogBuffer");
        this.setContext(root.getLoggerContext());
        this.start();
        root.addAppender(this);
        this.heartbeat.scheduleAtFixedRate(this::ping, 20, 20, TimeUnit.SECONDS);
    }

    @PreDestroy
    public void detach() {
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        root.detachAppender(this);
        this.stop();
        this.heartbeat.shutdownNow();
        this.sender.shutdownNow();
        for (SseEmitter emitter : this.emitters) {
            try {
                emitter.complete();
            } catch (RuntimeException ignored) {
                // 已完成的连接忽略
            }
        }
        this.emitters.clear();
    }

    @Override
    protected void append(ILoggingEvent event) {
        LogEntry entry = this.toEntry(event);
        synchronized (this.buffer) {
            if (this.buffer.size() >= CAPACITY) {
                this.buffer.pollFirst();
            }
            this.buffer.addLast(entry);
        }
        if (!this.emitters.isEmpty()) {
            this.sender.execute(() -> this.broadcast(entry));
        }
    }

    private LogEntry toEntry(ILoggingEvent event) {
        Level level = event.getLevel();
        String message = event.getFormattedMessage();
        IThrowableProxy throwable = event.getThrowableProxy();
        if (throwable != null) {
            message = message + " | " + throwable.getClassName()
                    + (throwable.getMessage() == null ? "" : ": " + throwable.getMessage());
        }
        String time = LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(event.getTimeStamp()), ZoneId.systemDefault())
                .format(TIME);
        return new LogEntry(time, level.toString(), event.getLoggerName(), message);
    }

    public List<LogEntry> recent(int limit) {
        int safe = Math.max(1, Math.min(limit, CAPACITY));
        List<LogEntry> result = new ArrayList<>(safe);
        synchronized (this.buffer) {
            int skip = Math.max(0, this.buffer.size() - safe);
            int index = 0;
            for (LogEntry entry : this.buffer) {
                if (index++ >= skip) {
                    result.add(entry);
                }
            }
        }
        return result;
    }

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(0L);
        this.emitters.add(emitter);
        emitter.onCompletion(() -> this.emitters.remove(emitter));
        emitter.onTimeout(() -> this.emitters.remove(emitter));
        emitter.onError(error -> this.emitters.remove(emitter));
        this.sender.execute(() -> {
            try {
                for (LogEntry entry : this.recent(200)) {
                    emitter.send(SseEmitter.event().name("log").data(entry));
                }
            } catch (Exception e) {
                this.emitters.remove(emitter);
                try {
                    emitter.complete();
                } catch (RuntimeException ignored) {
                    // 连接已断开
                }
            }
        });
        return emitter;
    }

    private void broadcast(LogEntry entry) {
        for (SseEmitter emitter : this.emitters) {
            try {
                emitter.send(SseEmitter.event().name("log").data(entry));
            } catch (Exception e) {
                this.emitters.remove(emitter);
                try {
                    emitter.complete();
                } catch (RuntimeException ignored) {
                    // 连接已断开
                }
            }
        }
    }

    private void ping() {
        for (SseEmitter emitter : this.emitters) {
            try {
                emitter.send(SseEmitter.event().comment("ping"));
            } catch (Exception e) {
                this.emitters.remove(emitter);
            }
        }
    }
}
