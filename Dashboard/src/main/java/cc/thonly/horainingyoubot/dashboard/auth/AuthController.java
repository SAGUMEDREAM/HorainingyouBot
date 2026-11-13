package cc.thonly.horainingyoubot.dashboard.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 登录、登出与会话状态。
 */
@RestController
@RequestMapping("/api/dashboard/auth")
public class AuthController {

    private final DashboardAuthService authService;

    public AuthController(DashboardAuthService authService) {
        this.authService = authService;
    }

    public record LoginRequest(String password) {
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody LoginRequest body,
                                                     HttpServletRequest request) {
        if (body == null || body.password() == null || body.password().isEmpty()) {
            return ResponseEntity.badRequest().body(this.body(false, "请输入管理密码"));
        }
        DashboardAuthService.LoginResult result = this.authService.login(request, body.password());
        Map<String, Object> payload = this.body(result.success(), result.error());
        payload.put("csrfToken", result.csrfToken());
        payload.put("expiresIn", result.expiresInSeconds());
        payload.put("retryAfter", result.retryAfterSeconds());
        return result.success()
                ? ResponseEntity.ok(payload)
                : ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(payload);
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletRequest request) {
        this.authService.logout(request);
        Map<String, Object> payload = this.body(true, null);
        payload.put("message", "已退出登录");
        return payload;
    }

    @GetMapping("/session")
    public Map<String, Object> session(HttpServletRequest request) {
        boolean authenticated = this.authService.isAuthenticated(request);
        Map<String, Object> payload = this.body(true, null);
        payload.put("authenticated", authenticated);
        payload.put("csrfToken", authenticated ? this.authService.csrfToken(request) : null);
        if (authenticated) {
            payload.put("clientIp", this.authService.clientIp(request));
        }
        return payload;
    }

    private Map<String, Object> body(boolean success, String error) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", success);
        if (error != null) {
            payload.put("error", error);
        }
        return payload;
    }
}
