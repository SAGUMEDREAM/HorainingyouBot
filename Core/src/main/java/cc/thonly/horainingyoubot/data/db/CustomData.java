package cc.thonly.horainingyoubot.data.db;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 实体上的可扩展数据，最终以 JSON 字符串形式存进一个列。
 *
 * <h2>并发相关改动</h2>
 * <ul>
 *   <li>内部 Map 由 {@link java.util.HashMap} 改为 {@link ConcurrentHashMap}：
 *       实体可能被多个线程持有，普通 HashMap 并发写会出现数据丢失甚至结构损坏；</li>
 *   <li>实现 {@link #equals}/{@link #hashCode}：Hibernate 对 {@code @Convert} 属性做脏检查时
 *       按对象比较，原来没有 equals 就永远判定为「脏」，导致<b>每次读出来再保存都会产生一次
 *       无意义的 UPDATE</b>。实现后只有内容真的变化才会写库。</li>
 * </ul>
 *
 * <p>注意：这些只是防御性措施，<b>正确的并发保证来自写操作串行化</b>
 * （见 {@code DatabaseWriter}）。多线程对同一实体的读-改-写仍需放进写临界区。</p>
 */
@Slf4j
public class CustomData {

    @JsonIgnore
    private final Map<String, Object> data = new ConcurrentHashMap<>();

    @JsonAnyGetter
    public Map<String, Object> any() {
        return this.data;
    }

    @JsonAnySetter
    public void set(String key, Object value) {
        if (key == null) {
            return;
        }
        if (value == null) {
            this.data.remove(key);
        } else {
            this.data.put(key, value);
        }
    }

    public <T> T get(String key, Class<T> type) {
        Object value = this.data.get(key);
        if (value == null) {
            return null;
        }
        return type.cast(value);
    }

    public Object getAny(String key) {
        return this.data.get(key);
    }

    public boolean has(String key) {
        return this.data.containsKey(key);
    }

    public void put(String key, Object value) {
        // ConcurrentHashMap 不接受 null 键/值，null 语义统一为「移除该键」
        if (key == null) {
            return;
        }
        if (value == null) {
            this.data.remove(key);
        } else {
            this.data.put(key, value);
        }
    }

    public void remove(String key) {
        this.data.remove(key);
    }

    public int size() {
        return this.data.size();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CustomData other)) {
            return false;
        }
        return Objects.equals(this.data, other.data);
    }

    @Override
    public int hashCode() {
        return this.data.hashCode();
    }

    @Override
    public String toString() {
        return this.data.toString();
    }
}
