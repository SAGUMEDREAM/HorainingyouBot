package cc.thonly.horainingyoubot.dashboard;

import org.springframework.http.HttpStatus;

/**
 * 面板业务异常，携带 HTTP 状态码，由 {@link DashboardExceptionHandler} 统一转换。
 */
public class DashboardException extends RuntimeException {

    private final HttpStatus status;

    public DashboardException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public static DashboardException badRequest(String message) {
        return new DashboardException(HttpStatus.BAD_REQUEST, message);
    }

    public static DashboardException notFound(String message) {
        return new DashboardException(HttpStatus.NOT_FOUND, message);
    }

    public static DashboardException conflict(String message) {
        return new DashboardException(HttpStatus.CONFLICT, message);
    }

    public static DashboardException forbidden(String message) {
        return new DashboardException(HttpStatus.FORBIDDEN, message);
    }

    public HttpStatus status() {
        return this.status;
    }
}
