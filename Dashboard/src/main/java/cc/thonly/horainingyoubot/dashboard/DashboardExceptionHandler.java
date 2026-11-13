package cc.thonly.horainingyoubot.dashboard;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 面板接口统一异常处理：只返回简短错误信息，不泄露堆栈与内部路径。
 */
@Slf4j
@RestControllerAdvice(basePackages = "cc.thonly.horainingyoubot.dashboard")
public class DashboardExceptionHandler {

    @ExceptionHandler(DashboardException.class)
    public ResponseEntity<Map<String, Object>> handleBusiness(DashboardException e) {
        return this.body(e.status(), e.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handleTooLarge(MaxUploadSizeExceededException e) {
        return this.body(HttpStatus.PAYLOAD_TOO_LARGE, "上传文件过大");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Map<String, Object>> handleMissingParam(MissingServletRequestParameterException e) {
        return this.body(HttpStatus.BAD_REQUEST, "缺少参数：" + e.getParameterName());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException e) {
        return this.body(HttpStatus.BAD_REQUEST, e.getMessage() == null ? "参数不合法" : e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleOther(Exception e) {
        log.error("管理面板接口异常", e);
        return this.body(HttpStatus.INTERNAL_SERVER_ERROR, "服务器处理失败，请查看日志");
    }

    private ResponseEntity<Map<String, Object>> body(HttpStatus status, String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", false);
        payload.put("error", message == null || message.isBlank() ? status.getReasonPhrase() : message);
        return ResponseEntity.status(status).body(payload);
    }
}
