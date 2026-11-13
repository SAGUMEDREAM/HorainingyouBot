package cc.thonly.horainingyoubot.dashboard.web;

import cc.thonly.horainingyoubot.StartupRunner;
import cc.thonly.horainingyoubot.dashboard.DashboardException;
import cc.thonly.horainingyoubot.dashboard.auth.DashboardAuthService;
import cc.thonly.horainingyoubot.dashboard.service.BackupService;
import cc.thonly.horainingyoubot.dashboard.service.ConfigFileService;
import cc.thonly.horainingyoubot.dashboard.service.TaskService;
import cc.thonly.horainingyoubot.service.AuditLogger;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 配置编辑、备份 / 恢复与整体重载。
 */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardOpsController {

    private final ConfigFileService configFileService;
    private final BackupService backupService;
    private final TaskService taskService;
    private final StartupRunner startupRunner;
    private final AuditLogger auditLogger;
    private final DashboardAuthService authService;

    public DashboardOpsController(ConfigFileService configFileService,
                                  BackupService backupService,
                                  TaskService taskService,
                                  StartupRunner startupRunner,
                                  AuditLogger auditLogger,
                                  DashboardAuthService authService) {
        this.configFileService = configFileService;
        this.backupService = backupService;
        this.taskService = taskService;
        this.startupRunner = startupRunner;
        this.auditLogger = auditLogger;
        this.authService = authService;
    }

    public record ConfigSaveRequest(String path, String content) {
    }

    @PostMapping("/config/file")
    public Map<String, Object> saveConfig(@RequestBody ConfigSaveRequest body,
                                          HttpServletRequest request) {
        if (body == null || body.path() == null) {
            throw DashboardException.badRequest("缺少 path 参数");
        }
        Map<String, Object> result = this.configFileService.save(body.path(), body.content());
        this.audit(request, "config.save", "保存配置 " + body.path());
        return result;
    }

    @PostMapping("/ops/backup")
    public Map<String, Object> backup(HttpServletRequest request) {
        this.audit(request, "ops.backup", "创建备份");
        String taskId = this.taskService.submit("创建备份", () -> {
            try {
                String name = this.backupService.createBackup();
                return "已创建备份：" + name;
            } catch (IOException e) {
                throw new IllegalStateException("创建备份失败：" + e.getMessage(), e);
            }
        });
        return this.task(taskId);
    }

    @GetMapping("/ops/backups/{name}")
    public ResponseEntity<Resource> download(@PathVariable String name) throws IOException {
        Path file = this.backupService.find(name);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(Files.size(file))
                .body(new FileSystemResource(file));
    }

    @DeleteMapping("/ops/backups/{name}")
    public Map<String, Object> delete(@PathVariable String name, HttpServletRequest request) {
        this.backupService.delete(name);
        this.audit(request, "ops.backup.delete", "删除备份 " + name);
        return this.ok("已删除备份 " + name);
    }

    @PostMapping(value = "/ops/restore", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> restore(@RequestParam("file") MultipartFile file,
                                       HttpServletRequest request) {
        if (file == null || file.isEmpty()) {
            throw DashboardException.badRequest("请选择数据库文件");
        }
        if (file.getSize() > 512L * 1024 * 1024) {
            throw DashboardException.badRequest("数据库文件不能超过 512MB");
        }
        try {
            Map<String, Object> result = this.backupService.stageRestore(file.getInputStream());
            this.audit(request, "ops.restore", "上传待恢复数据库 " + file.getOriginalFilename());
            return result;
        } catch (IOException e) {
            throw DashboardException.badRequest("读取上传文件失败：" + e.getMessage());
        }
    }

    @PostMapping("/ops/reload")
    public Map<String, Object> reload(HttpServletRequest request) {
        this.audit(request, "ops.reload", "重载命令与插件");
        String taskId = this.taskService.submit("重载命令与插件", () -> {
            this.startupRunner.run();
            return "命令与插件已重载";
        });
        return this.task(taskId);
    }

    private Map<String, Object> task(String taskId) {
        Map<String, Object> payload = this.ok("任务已提交，请稍候");
        payload.put("taskId", taskId);
        return payload;
    }

    private Map<String, Object> ok(String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", true);
        payload.put("message", message);
        return payload;
    }

    private void audit(HttpServletRequest request, String action, String detail) {
        this.auditLogger.log(action, null, null,
                "面板[" + this.authService.clientIp(request) + "] " + detail);
    }
}
