package cc.thonly.horainingyoubot.dashboard.web;

import cc.thonly.horainingyoubot.cache.LocalCacheService;
import cc.thonly.horainingyoubot.dashboard.DashboardException;
import cc.thonly.horainingyoubot.dashboard.auth.DashboardAuthService;
import cc.thonly.horainingyoubot.service.AuditLogger;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 本地缓存监控：查看命中率、条目与 TTL，并支持按 key 删除或整体清空。
 */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardCacheController {

    private final LocalCacheService cache;
    private final AuditLogger auditLogger;
    private final DashboardAuthService authService;

    public DashboardCacheController(LocalCacheService cache,
                                    AuditLogger auditLogger,
                                    DashboardAuthService authService) {
        this.cache = cache;
        this.auditLogger = auditLogger;
        this.authService = authService;
    }

    @GetMapping("/cache")
    public Map<String, Object> cache(@RequestParam(required = false) String prefix,
                                     @RequestParam(defaultValue = "200") int limit) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("stats", this.cache.stats());
        List<LocalCacheService.EntryView> entries = this.cache.entries(prefix, limit);
        payload.put("entries", entries);
        return payload;
    }

    @DeleteMapping("/cache")
    public Map<String, Object> delete(@RequestParam String key, HttpServletRequest request) {
        if (key == null || key.isBlank()) {
            throw DashboardException.badRequest("缺少 key 参数");
        }
        boolean deleted = this.cache.delete(key);
        this.audit(request, "cache.delete", "删除缓存 " + key);
        return this.ok(deleted ? "已删除缓存 " + key : "缓存不存在：" + key);
    }

    @PostMapping("/cache/clear")
    public Map<String, Object> clear(HttpServletRequest request) {
        long size = this.cache.stats().size();
        this.cache.clear();
        this.audit(request, "cache.clear", "清空本地缓存，共 " + size + " 条");
        return this.ok("已清空本地缓存，共 " + size + " 条");
    }

    private void audit(HttpServletRequest request, String action, String detail) {
        this.auditLogger.log(action, null, null,
                "面板[" + this.authService.clientIp(request) + "] " + detail);
    }

    private Map<String, Object> ok(String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", true);
        payload.put("message", message);
        return payload;
    }
}
