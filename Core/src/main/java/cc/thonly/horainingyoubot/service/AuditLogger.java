package cc.thonly.horainingyoubot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 管理操作审计。
 *
 * <p>统一写入 {@code record_log} 的 {@code audit} 类型，记录操作者、群、动作与详情，
 * 便于事后追查谁在什么时候踢人 / 禁言 / 改权限 / 装卸插件。</p>
 */
@Slf4j
@Component
public class AuditLogger {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    RecordLogServiceImpl recordLogService;

    public void log(String action, @Nullable Long operatorId, @Nullable Long groupId, String detail) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("action", action);
            payload.put("operator", operatorId);
            payload.put("group", groupId);
            payload.put("detail", detail);
            this.recordLogService.writeRecordLog("audit", MAPPER.writeValueAsString(payload));
        } catch (Exception e) {
            log.error("写入审计日志失败 action={} operator={}", action, operatorId, e);
        }
    }

    public void log(String action, AnyMessageEvent event, String detail) {
        this.log(action, event.getUserId(), event.getGroupId(), detail);
    }
}
