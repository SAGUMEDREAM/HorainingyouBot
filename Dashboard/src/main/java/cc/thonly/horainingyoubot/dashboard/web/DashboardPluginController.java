package cc.thonly.horainingyoubot.dashboard.web;

import cc.thonly.horainingyoubot.dashboard.DashboardException;
import cc.thonly.horainingyoubot.dashboard.auth.DashboardAuthService;
import cc.thonly.horainingyoubot.dashboard.service.TaskService;
import cc.thonly.horainingyoubot.plugin.PluginDescriptor;
import cc.thonly.horainingyoubot.plugin.PluginManager;
import cc.thonly.horainingyoubot.service.AuditLogger;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 插件生命周期管理与 jar 上传。
 */
@RestController
@RequestMapping("/api/dashboard/plugins")
public class DashboardPluginController {

    private static final long MAX_JAR_BYTES = 100L * 1024 * 1024;
    private static final Set<String> ACTIONS =
            Set.of("enable", "disable", "reload", "unload", "uninstall");

    private final PluginManager pluginManager;
    private final TaskService taskService;
    private final AuditLogger auditLogger;
    private final DashboardAuthService authService;

    public DashboardPluginController(PluginManager pluginManager,
                                     TaskService taskService,
                                     AuditLogger auditLogger,
                                     DashboardAuthService authService) {
        this.pluginManager = pluginManager;
        this.taskService = taskService;
        this.auditLogger = auditLogger;
        this.authService = authService;
    }

    @PostMapping("/{id}/{action}")
    public Map<String, Object> lifecycle(@PathVariable String id,
                                         @PathVariable String action,
                                         HttpServletRequest request) {
        if (!ACTIONS.contains(action)) {
            throw DashboardException.badRequest("不支持的操作：" + action);
        }
        if (this.pluginManager.get(id) == null) {
            throw DashboardException.notFound("插件不存在：" + id);
        }
        this.audit(request, "plugin." + action, "插件 " + id);
        String taskId = this.taskService.submit("插件 " + action + "：" + id, () -> {
            boolean ok = switch (action) {
                case "enable" -> this.pluginManager.enable(id);
                case "disable" -> this.pluginManager.disable(id);
                case "reload" -> this.pluginManager.reload(id);
                case "unload" -> this.pluginManager.unload(id);
                case "uninstall" -> this.pluginManager.uninstall(id);
                default -> false;
            };
            if (!ok) {
                throw new IllegalStateException("操作失败，请查看服务端日志");
            }
            return "插件 " + id + " 已执行 " + action;
        });
        return this.task(taskId);
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> upload(@RequestParam("file") MultipartFile file,
                                      HttpServletRequest request) {
        if (file == null || file.isEmpty()) {
            throw DashboardException.badRequest("请选择要上传的 jar 文件");
        }
        if (file.getSize() > MAX_JAR_BYTES) {
            throw DashboardException.badRequest("jar 文件不能超过 100MB");
        }
        String original = file.getOriginalFilename();
        if (original == null || original.isBlank()) {
            original = "plugin.jar";
        }
        String fileName;
        try {
            fileName = Path.of(original).getFileName().toString();
        } catch (RuntimeException e) {
            throw DashboardException.badRequest("文件名不合法");
        }
        final String safeName = fileName.replaceAll("[^A-Za-z0-9._-]", "_");
        if (!safeName.toLowerCase().endsWith(".jar")) {
            throw DashboardException.badRequest("只允许上传 .jar 文件");
        }
        if (this.pluginManager.list().stream()
                .anyMatch(container -> safeName.equals(container.jarPath() == null
                        ? null : container.jarPath().getFileName().toString()))) {
            throw DashboardException.conflict("同名插件 jar 已存在，请先卸载或改名");
        }

        Path dir = PluginManager.PLUGIN_DIR.toAbsolutePath().normalize();
        Path target = dir.resolve(safeName).normalize();
        if (!target.startsWith(dir)) {
            throw DashboardException.forbidden("非法插件路径");
        }
        try {
            Files.createDirectories(dir);
            Files.deleteIfExists(target);
            try (var in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            PluginDescriptor descriptor = PluginDescriptor.readFromJar(target);
            if (descriptor == null) {
                Files.deleteIfExists(target);
                throw DashboardException.badRequest("jar 内缺少 plugin.json 描述符");
            }
            String error = descriptor.validate();
            if (error != null) {
                Files.deleteIfExists(target);
                throw DashboardException.badRequest("插件描述符非法：" + error);
            }
        } catch (DashboardException e) {
            throw e;
        } catch (IOException e) {
            throw DashboardException.badRequest("保存插件失败：" + e.getMessage());
        }

        this.audit(request, "plugin.upload", "上传插件 " + safeName);
        String taskId = this.taskService.submit("安装插件：" + safeName, () -> {
            if (!this.pluginManager.install(safeName)) {
                throw new IllegalStateException("安装失败，请查看服务端日志");
            }
            return "插件 " + safeName + " 安装完成";
        });
        return this.task(taskId);
    }

    @PostMapping("/install-pending")
    public Map<String, Object> installPending(HttpServletRequest request) {
        this.audit(request, "plugin.install-pending", "扫描插件目录");
        String taskId = this.taskService.submit("扫描并安装插件目录", () -> {
            var installed = this.pluginManager.installPending();
            return installed.isEmpty() ? "没有发现待安装的插件" : "已安装：" + String.join(", ", installed);
        });
        return this.task(taskId);
    }

    private Map<String, Object> task(String taskId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", true);
        payload.put("taskId", taskId);
        payload.put("message", "任务已提交，请稍候");
        return payload;
    }

    private void audit(HttpServletRequest request, String action, String detail) {
        this.auditLogger.log(action, null, null,
                "面板[" + this.authService.clientIp(request) + "] " + detail);
    }
}
