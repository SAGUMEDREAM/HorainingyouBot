package cc.thonly.horainingyoubot.dashboard.web;

import cc.thonly.horainingyoubot.dashboard.PageResult;
import cc.thonly.horainingyoubot.dashboard.service.BackupService;
import cc.thonly.horainingyoubot.dashboard.service.ConfigFileService;
import cc.thonly.horainingyoubot.dashboard.service.LogBufferAppender;
import cc.thonly.horainingyoubot.dashboard.service.TaskService;
import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import cc.thonly.horainingyoubot.data.db.RecordLog;
import cc.thonly.horainingyoubot.data.feature.GroupFeature;
import cc.thonly.horainingyoubot.repository.EconomyTransactionRepository;
import cc.thonly.horainingyoubot.repository.RecordLogRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 面板只读接口。
 */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardReadController {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final DashboardReadService readService;
    private final RecordLogRepository recordLogRepository;
    private final EconomyTransactionRepository transactionRepository;
    private final LogBufferAppender logBuffer;
    private final TaskService taskService;
    private final ConfigFileService configFileService;
    private final BackupService backupService;

    public DashboardReadController(DashboardReadService readService,
                                   RecordLogRepository recordLogRepository,
                                   EconomyTransactionRepository transactionRepository,
                                   LogBufferAppender logBuffer,
                                   TaskService taskService,
                                   ConfigFileService configFileService,
                                   BackupService backupService) {
        this.readService = readService;
        this.recordLogRepository = recordLogRepository;
        this.transactionRepository = transactionRepository;
        this.logBuffer = logBuffer;
        this.taskService = taskService;
        this.configFileService = configFileService;
        this.backupService = backupService;
    }

    // ------------------------------------------------------------------
    // 概览
    // ------------------------------------------------------------------

    @GetMapping("/overview")
    public Map<String, Object> overview() {
        Map<String, Object> payload = this.readService.overview();
        payload.put("system", this.readService.systemStatus());
        payload.put("bots", this.readService.botSnapshots());
        return payload;
    }

    @GetMapping("/system")
    public Map<String, Object> system() {
        return this.readService.systemStatus();
    }

    @GetMapping("/bots")
    public List<Map<String, Object>> bots() {
        return this.readService.botSnapshots();
    }

    // ------------------------------------------------------------------
    // 群
    // ------------------------------------------------------------------

    @GetMapping("/groups")
    public Map<String, Object> groups(@RequestParam(defaultValue = "1") int page,
                                      @RequestParam(defaultValue = "20") int size,
                                      @RequestParam(required = false) String keyword,
                                      @RequestParam(required = false) Boolean banned) {
        String query = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> item : this.readService.groupList()) {
            if (banned != null && Boolean.TRUE.equals(item.get("banned")) != banned) {
                continue;
            }
            if (!query.isEmpty()) {
                String id = String.valueOf(item.get("groupId"));
                String name = String.valueOf(item.get("groupName")).toLowerCase(Locale.ROOT);
                if (!id.contains(query) && !name.contains(query)) {
                    continue;
                }
            }
            filtered.add(item);
        }
        return this.page(PageResult.of(filtered, page, size));
    }

    @GetMapping("/groups/{groupId}")
    public Map<String, Object> group(@PathVariable long groupId) {
        return this.readService.groupDetail(groupId);
    }

    @GetMapping("/groups/{groupId}/members")
    public List<Map<String, Object>> groupMembers(@PathVariable long groupId,
                                                  @RequestParam(defaultValue = "200") int limit) {
        return this.readService.groupMembers(groupId, limit);
    }

    @GetMapping("/groups/features")
    public List<Map<String, Object>> features() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (GroupFeature feature : GroupFeature.values()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", feature.key());
            item.put("name", feature.displayName());
            result.add(item);
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 用户
    // ------------------------------------------------------------------

    @GetMapping("/users")
    public Map<String, Object> users(@RequestParam(defaultValue = "1") int page,
                                     @RequestParam(defaultValue = "20") int size,
                                     @RequestParam(required = false) String keyword,
                                     @RequestParam(required = false) Boolean banned) {
        String query = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> item : this.readService.userList()) {
            if (banned != null && Boolean.TRUE.equals(item.get("banned")) != banned) {
                continue;
            }
            if (!query.isEmpty()) {
                String id = String.valueOf(item.get("userId"));
                String name = String.valueOf(item.get("username")).toLowerCase(Locale.ROOT);
                if (!id.contains(query) && !name.contains(query)) {
                    continue;
                }
            }
            filtered.add(item);
        }
        return this.page(PageResult.of(filtered, page, size));
    }

    @GetMapping("/users/{userId}")
    public Map<String, Object> user(@PathVariable long userId) {
        return this.readService.userDetail(userId);
    }

    @GetMapping("/users/{userId}/economy")
    public List<Map<String, Object>> userEconomy(@PathVariable long userId,
                                                  @RequestParam(defaultValue = "20") int limit) {
        return this.readService.userEconomyHistory(userId, limit);
    }

    // ------------------------------------------------------------------
    // 插件 / 命令
    // ------------------------------------------------------------------

    @GetMapping("/plugins")
    public List<Map<String, Object>> plugins() {
        return this.readService.pluginList();
    }

    @GetMapping("/commands")
    public List<Map<String, Object>> commands() {
        return this.readService.commandTree();
    }

    // ------------------------------------------------------------------
    // 审计 / 经济
    // ------------------------------------------------------------------

    @GetMapping("/audit")
    public Map<String, Object> audit(@RequestParam(defaultValue = "1") int page,
                                     @RequestParam(defaultValue = "20") int size,
                                     @RequestParam(required = false) String type) {
        int safePage = PageResult.normalizePage(page);
        int safeSize = PageResult.normalizeSize(size);
        Pageable pageable = PageRequest.of(safePage - 1, safeSize);
        Page<RecordLog> result = (type == null || type.isBlank())
                ? this.recordLogRepository.findAllByOrderByTimeDescIdDesc(pageable)
                : this.recordLogRepository.findByTypeOrderByTimeDescIdDesc(type.trim(), pageable);
        List<Map<String, Object>> items = new ArrayList<>();
        for (RecordLog log : result.getContent()) {
            items.add(this.auditView(log));
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("items", items);
        payload.put("total", result.getTotalElements());
        payload.put("page", safePage);
        payload.put("size", safeSize);
        return payload;
    }

    private Map<String, Object> auditView(RecordLog log) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", log.getId());
        item.put("time", log.getTime() == null ? null : log.getTime().toString());
        item.put("type", log.getType());
        item.put("info", log.getInfo());
        try {
            Map<?, ?> parsed = MAPPER.readValue(log.getInfo(), Map.class);
            item.put("action", parsed.get("action"));
            item.put("operator", parsed.get("operator"));
            item.put("group", parsed.get("group"));
            item.put("detail", parsed.get("detail"));
        } catch (Exception ignored) {
            // 非 JSON 记录只展示原文
        }
        return item;
    }

    @GetMapping("/economy/transactions")
    public Map<String, Object> transactions(@RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "20") int size,
                                            @RequestParam(required = false) Long userId,
                                            @RequestParam(required = false) String type) {
        int safePage = PageResult.normalizePage(page);
        int safeSize = PageResult.normalizeSize(size);
        Pageable pageable = PageRequest.of(safePage - 1, safeSize);
        boolean hasUser = userId != null;
        boolean hasType = type != null && !type.isBlank();
        Page<EconomyTransaction> result;
        if (hasUser && hasType) {
            result = this.transactionRepository.findByUserIdAndTypeOrderByCreatedAtDescIdDesc(
                    userId, type.trim(), pageable);
        } else if (hasUser) {
            result = this.transactionRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId, pageable);
        } else if (hasType) {
            result = this.transactionRepository.findByTypeOrderByCreatedAtDescIdDesc(type.trim(), pageable);
        } else {
            result = this.transactionRepository.findAllByOrderByCreatedAtDescIdDesc(pageable);
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (EconomyTransaction transaction : result.getContent()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", transaction.getId());
            item.put("userId", transaction.getUserId());
            item.put("type", transaction.getType());
            item.put("amount", transaction.getAmount());
            item.put("balanceAfter", transaction.getBalanceAfter());
            item.put("counterparty", transaction.getCounterparty());
            item.put("detail", transaction.getDetail());
            item.put("createdAt", transaction.getCreatedAt() == null
                    ? null : transaction.getCreatedAt().toString());
            items.add(item);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("items", items);
        payload.put("total", result.getTotalElements());
        payload.put("page", safePage);
        payload.put("size", safeSize);
        return payload;
    }

    @GetMapping("/economy/leaderboard")
    public List<Map<String, Object>> leaderboard(@RequestParam(defaultValue = "balance") String metric,
                                                  @RequestParam(defaultValue = "10") int limit) {
        return this.readService.leaderboard(metric, limit);
    }

    // ------------------------------------------------------------------
    // 配置 / 运维 / 日志 / 任务
    // ------------------------------------------------------------------

    @GetMapping("/config/files")
    public List<Map<String, Object>> configFiles() {
        return this.configFileService.list();
    }

    @GetMapping("/config/file")
    public Map<String, Object> configFile(@RequestParam String path) {
        return this.configFileService.read(path);
    }

    @GetMapping("/ops/info")
    public Map<String, Object> opsInfo() {
        return this.backupService.info();
    }

    @GetMapping("/ops/backups")
    public List<Map<String, Object>> backups() {
        return this.backupService.list();
    }

    @GetMapping("/logs/recent")
    public List<LogBufferAppender.LogEntry> recentLogs(@RequestParam(defaultValue = "200") int limit) {
        return this.logBuffer.recent(limit);
    }

    @GetMapping(value = "/logs/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamLogs() {
        return this.logBuffer.subscribe();
    }

    @GetMapping("/tasks")
    public List<TaskService.TaskView> tasks() {
        return this.taskService.list();
    }

    @GetMapping("/tasks/{id}")
    public TaskService.TaskView task(@PathVariable String id) {
        TaskService.TaskView task = this.taskService.get(id);
        if (task == null) {
            throw cc.thonly.horainingyoubot.dashboard.DashboardException.notFound("任务不存在");
        }
        return task;
    }

    private Map<String, Object> page(PageResult<Map<String, Object>> result) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("items", result.items());
        payload.put("total", result.total());
        payload.put("page", result.page());
        payload.put("size", result.size());
        return payload;
    }
}
