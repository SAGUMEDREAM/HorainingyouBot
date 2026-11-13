package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.db.RecordLog;
import cc.thonly.horainingyoubot.repository.RecordLogRepository;
import com.google.gson.Gson;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 操作日志服务。
 *
 * <p>并发修复：原实现用 {@code synchronized} 修饰全部方法，但锁只覆盖单次调用，
 * 既不能保证「读-判断-写」的原子性，又把所有读写串成一条线。
 * 现在读不加锁，写统一走 {@link DatabaseWriter}。</p>
 */
@Slf4j
@Service
public class RecordLogServiceImpl {
    private static final Gson GSON = new Gson();

    @Autowired
    RecordLogRepository repository;

    @Autowired
    DatabaseWriter databaseWriter;

    public List<RecordLog> getByType(String type) {
        return this.repository.findAllByType(type);
    }

    public List<RecordLog> getLatest(String type, int limit) {
        return this.repository.findTopNByTypeOrderByTimeDesc(type, Limit.of(limit));
    }

    public <T> List<T> getInfoJsonObject(String type, Class<T> tClass) {
        return this.getByType(type).stream()
                .map(recordLog -> {
                    try {
                        return GSON.fromJson(recordLog.getInfo(), tClass);
                    } catch (Exception e) {
                        log.warn("JSON parse failed, type={}, content={}", type, recordLog.getInfo(), e);
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .toList();
    }

    public void writeRecordLog(String type, String info) {
        RecordLog recordLog = new RecordLog();
        recordLog.setType(type);
        recordLog.setTime(LocalDateTime.now());
        recordLog.setInfo(info);
        this.databaseWriter.write(() -> this.repository.save(recordLog));
    }
}
