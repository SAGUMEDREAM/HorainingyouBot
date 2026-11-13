package cc.thonly.horainingyoubot.controller;

import jakarta.annotation.PreDestroy;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 临时文件分发：把内存中的音频通过 HTTP 暴露给 QQ 客户端拉取。
 *
 * <p>修复点：</p>
 * <ul>
 *   <li>原实现使用 {@link java.util.HashMap}，多线程写入会破坏内部结构，现改为
 *       {@link ConcurrentHashMap}；</li>
 *   <li>原实现永不清理，长时间运行会 OOM，现限制总量与单条大小，超出后按写入顺序淘汰。</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/temp_file")
public class TempFileController {

    /** 最多同时保留的临时文件数量。 */
    private static final int MAX_ENTRIES = 128;
    /** 单个临时文件最大字节数（16MB）。 */
    private static final int MAX_BYTES = 16 * 1024 * 1024;

    private final Map<UUID, byte[]> files = new ConcurrentHashMap<>();
    private final Map<UUID, Long> order = new ConcurrentHashMap<>();

    /**
     * 获取音频文件
     *
     * @param voiceId 音频的 UUID
     * @return 音频的字节数据
     */
    @GetMapping("/get_voice/{voiceId}")
    public ResponseEntity<byte[]> getVoice(@PathVariable UUID voiceId) {
        byte[] voiceData = this.files.get(voiceId);

        if (voiceData == null) {
            return ResponseEntity.notFound().build();
        }

        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.CONTENT_TYPE, "audio/wav");

        return ResponseEntity.ok()
                .headers(headers)
                .body(voiceData);
    }

    public UUID saveFile(byte[] voiceData) {
        if (voiceData == null || voiceData.length == 0) {
            throw new IllegalArgumentException("voiceData 不能为空");
        }
        if (voiceData.length > MAX_BYTES) {
            throw new IllegalArgumentException("音频文件过大：" + voiceData.length + " 字节");
        }
        this.evictIfNeeded();
        UUID voiceId = UUID.randomUUID();
        this.files.put(voiceId, voiceData);
        this.order.put(voiceId, System.nanoTime());
        return voiceId;
    }

    private void evictIfNeeded() {
        if (this.files.size() < MAX_ENTRIES) {
            return;
        }
        // 按写入时间淘汰最旧的一批
        this.order.entrySet().stream()
                .sorted(Map.Entry.comparingByValue())
                .limit(Math.max(1, this.files.size() / 4))
                .map(Map.Entry::getKey)
                .toList()
                .forEach(id -> {
                    this.order.remove(id);
                    this.files.remove(id);
                });
    }

    public void clear() {
        this.files.clear();
        this.order.clear();
    }

    @PreDestroy
    public void onDestroy() {
        this.clear();
    }
}
