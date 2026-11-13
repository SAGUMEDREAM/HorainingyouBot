package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.db.JsonData;
import cc.thonly.horainingyoubot.repository.JsonDataRepository;
import com.google.gson.JsonObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * {@link JsonData}（键值型 JSON 配置 / 缓存）的并发安全访问入口。
 *
 * <h2>为什么需要它</h2>
 * 原实现由调用方直接 {@code new JsonData()} + {@code repository.save(...)}，
 * 两个线程同时发现「记录不存在」时会并发插入同一个主键，
 * 触发主键冲突或互相覆盖。
 *
 * <h2>设计要点</h2>
 * <ul>
 *   <li>读取（{@link #find}）不加锁，适合做缓存命中判断；</li>
 *   <li>写入（{@link #update}）在写临界区内重新读取后再修改，
 *       既解决并发插入，也避免覆盖别人的改动；</li>
 *   <li><b>不要在 mutator 里做网络请求</b>——临界区会阻塞所有写操作，
 *       耗时的抓取应放在锁外完成后再进来落库。</li>
 * </ul>
 */
@Service
public class JsonDataService {

    @Autowired
    JsonDataRepository repository;

    @Autowired
    DatabaseWriter databaseWriter;

    /** 只读查询，不加锁。 */
    public Optional<JsonData> find(long key) {
        return this.repository.findById(key);
    }

    /**
     * 原子地更新（不存在则创建）指定 key 的记录。
     *
     * @param key     记录主键
     * @param mutator 修改逻辑，入参是写临界区内重新读出的实体
     */
    public void update(long key, Consumer<JsonData> mutator) {
        this.databaseWriter.write(() -> {
            JsonData data = this.repository.findById(key).orElseGet(() -> this.newData(key));
            mutator.accept(data);
            return this.repository.save(data);
        });
    }

    private JsonData newData(long key) {
        JsonData data = new JsonData();
        data.setId(key);
        data.setInternalElement(new JsonObject());
        return data;
    }
}
