package cc.thonly.horainingyoubot.dashboard.web;

import cc.thonly.horainingyoubot.dashboard.DashboardException;
import cc.thonly.horainingyoubot.dashboard.auth.DashboardAuthService;
import cc.thonly.horainingyoubot.data.TextListCategory;
import cc.thonly.horainingyoubot.service.AuditLogger;
import cc.thonly.horainingyoubot.service.TextListService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 文本规则管理：原先存放在 data/*.txt 的关键词 / 群号现在统一由数据库承载。
 */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardTextListController {

    private final TextListService textListService;
    private final AuditLogger auditLogger;
    private final DashboardAuthService authService;

    public DashboardTextListController(TextListService textListService,
                                       AuditLogger auditLogger,
                                       DashboardAuthService authService) {
        this.textListService = textListService;
        this.auditLogger = auditLogger;
        this.authService = authService;
    }

    public record AddRequest(String category, String value) {
    }

    public record ClearRequest(String category) {
    }

    @GetMapping("/text-lists")
    public List<TextListService.CategorySnapshot> list() {
        return this.textListService.snapshot();
    }

    @PostMapping("/text-lists")
    public Map<String, Object> add(@RequestBody AddRequest body, HttpServletRequest request) {
        if (body == null || body.category() == null || body.value() == null || body.value().isBlank()) {
            throw DashboardException.badRequest("缺少 category 或 value 参数");
        }
        TextListCategory category = this.category(body.category());
        try {
            this.textListService.add(category, body.value());
        } catch (IllegalArgumentException e) {
            throw DashboardException.badRequest(e.getMessage());
        }
        this.audit(request, "textlist.add", "新增 " + category.label() + "：" + body.value().trim());
        return this.ok("已添加到「" + category.label() + "」");
    }

    @DeleteMapping("/text-lists/{id}")
    public Map<String, Object> delete(@PathVariable long id, HttpServletRequest request) {
        if (!this.textListService.remove(id)) {
            throw DashboardException.notFound("条目不存在：" + id);
        }
        this.audit(request, "textlist.delete", "删除文本规则 #" + id);
        return this.ok("已删除条目 #" + id);
    }

    @PostMapping("/text-lists/clear")
    public Map<String, Object> clear(@RequestBody ClearRequest body, HttpServletRequest request) {
        if (body == null || body.category() == null) {
            throw DashboardException.badRequest("缺少 category 参数");
        }
        TextListCategory category = this.category(body.category());
        long deleted = this.textListService.clear(category);
        this.audit(request, "textlist.clear", "清空 " + category.label() + "，共 " + deleted + " 条");
        return this.ok("已清空「" + category.label() + "」共 " + deleted + " 条");
    }

    private TextListCategory category(String key) {
        try {
            return TextListCategory.fromKey(key);
        } catch (IllegalArgumentException e) {
            throw DashboardException.badRequest(e.getMessage());
        }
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
