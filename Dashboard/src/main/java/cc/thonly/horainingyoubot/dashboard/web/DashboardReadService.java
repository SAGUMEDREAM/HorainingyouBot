package cc.thonly.horainingyoubot.dashboard.web;

import cc.thonly.horainingyoubot.cache.LocalCacheService;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import cc.thonly.horainingyoubot.data.db.Group;
import cc.thonly.horainingyoubot.data.db.RecordLog;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.db.UserStats;
import cc.thonly.horainingyoubot.data.feature.GroupFeature;
import cc.thonly.horainingyoubot.data.view.GroupFeatureView;
import cc.thonly.horainingyoubot.plugin.PluginContainer;
import cc.thonly.horainingyoubot.plugin.PluginManager;
import cc.thonly.horainingyoubot.repository.UserRepository;
import cc.thonly.horainingyoubot.repository.UserStatsRepository;
import cc.thonly.horainingyoubot.service.BotServiceImpl;
import cc.thonly.horainingyoubot.service.DatabaseWriter;
import cc.thonly.horainingyoubot.service.EconomyService;
import cc.thonly.horainingyoubot.service.GroupManagerImpl;
import cc.thonly.horainingyoubot.service.RecordLogServiceImpl;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.action.common.ActionData;
import com.mikuac.shiro.dto.action.common.ActionList;
import com.mikuac.shiro.dto.action.response.GroupInfoResp;
import com.mikuac.shiro.dto.action.response.GroupMemberInfoResp;
import com.mikuac.shiro.dto.action.response.LoginInfoResp;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 面板只读数据服务：把数据库实体与 Shiro Bot API 组装成面向展示的 DTO。
 *
 * <p>实体一律转换为受限 DTO，不直接暴露 JPA 实体（避免 {@code customData} 等内部字段泄漏）。</p>
 */
@Service
public class DashboardReadService {

    private static final String REMOTE_GROUP_CACHE_KEY = "dashboard:remote-groups";
    private static final Duration REMOTE_GROUP_TTL = Duration.ofSeconds(30);

    private final BotServiceImpl botService;
    private final UserManagerImpl userManager;
    private final GroupManagerImpl groupManager;
    private final EconomyService economyService;
    private final RecordLogServiceImpl recordLogService;
    private final PluginManager pluginManager;
    private final DatabaseWriter databaseWriter;
    private final Commands commands;
    private final UserRepository userRepository;
    private final UserStatsRepository userStatsRepository;
    private final LocalCacheService localCache;

    /** 接口失败时沿用上一次成功结果，避免面板因 OneBot 抖动变成空白。 */
    private volatile Map<Long, GroupInfoResp> lastKnownGroups = Map.of();

    private final CentralProcessor processor = new SystemInfo().getHardware().getProcessor();
    private long[] previousTicks = this.processor.getSystemCpuLoadTicks();
    private long lastCpuSampleAt;
    private double lastCpuLoad = -1;

    public DashboardReadService(BotServiceImpl botService,
                                UserManagerImpl userManager,
                                GroupManagerImpl groupManager,
                                EconomyService economyService,
                                RecordLogServiceImpl recordLogService,
                                PluginManager pluginManager,
                                DatabaseWriter databaseWriter,
                                Commands commands,
                                UserRepository userRepository,
                                UserStatsRepository userStatsRepository,
                                LocalCacheService localCache) {
        this.botService = botService;
        this.userManager = userManager;
        this.groupManager = groupManager;
        this.economyService = economyService;
        this.recordLogService = recordLogService;
        this.pluginManager = pluginManager;
        this.databaseWriter = databaseWriter;
        this.commands = commands;
        this.userRepository = userRepository;
        this.userStatsRepository = userStatsRepository;
        this.localCache = localCache;
    }

    // ------------------------------------------------------------------
    // 概览与系统状态
    // ------------------------------------------------------------------

    public Map<String, Object> overview() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("bots", this.botSnapshots());
        payload.put("groups", this.groupManager.findByPredicate(group -> true).size());
        payload.put("users", this.userManager.findByPredicate(user -> true).size());
        payload.put("pluginsEnabled", this.pluginManager.countEnabled());
        payload.put("pluginsTotal", this.pluginManager.list().size());
        payload.put("commands", this.rootCommandCount());
        payload.put("dbQueue", this.databaseWriter.queuedWriters());
        payload.put("now", Instant.now().toString());
        return payload;
    }

    public Map<String, Object> systemStatus() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("os", System.getProperty("os.name") + " " + System.getProperty("os.version"));
        payload.put("arch", System.getProperty("os.arch"));
        payload.put("java", System.getProperty("java.version"));
        payload.put("processors", Runtime.getRuntime().availableProcessors());

        Runtime runtime = Runtime.getRuntime();
        long heapTotal = runtime.totalMemory();
        long heapUsed = heapTotal - runtime.freeMemory();
        payload.put("heapTotal", heapTotal);
        payload.put("heapUsed", heapUsed);
        payload.put("heapMax", runtime.maxMemory());

        try {
            com.sun.management.OperatingSystemMXBean os =
                    (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
            long total = os.getTotalMemorySize();
            long free = os.getFreeMemorySize();
            payload.put("memoryTotal", total);
            payload.put("memoryUsed", total - free);
            payload.put("memoryUsage", total <= 0 ? 0
                    : Math.round((total - free) * 10000.0 / total) / 100.0);
        } catch (Throwable ignored) {
            // 某些 JVM 不提供扩展 MXBean，保留基础信息
        }
        payload.put("cpuLoad", this.cpuLoad());

        long uptimeMs = ManagementFactory.getRuntimeMXBean().getUptime();
        payload.put("uptimeSeconds", uptimeMs / 1000);
        payload.put("uptimeText", formatDuration(uptimeMs));
        payload.put("threads", ManagementFactory.getThreadMXBean().getThreadCount());
        payload.put("dbWriters", this.databaseWriter.queuedWriters());
        payload.put("dbWriting", this.databaseWriter.isWriting());
        payload.put("now", Instant.now().toString());
        return payload;
    }

    private static String formatDuration(long millis) {
        Duration d = Duration.ofMillis(millis);
        return d.toDays() + "天 " + d.toHoursPart() + "小时 "
                + d.toMinutesPart() + "分 " + d.toSecondsPart() + "秒";
    }

    /**
     * 用两次采样之间的 tick 差计算 CPU 使用率。
     *
     * <p>面板会高频轮询，1 秒内复用上次结果，避免每次请求都做一次采样。</p>
     */
    private synchronized double cpuLoad() {
        long now = System.currentTimeMillis();
        if (this.lastCpuSampleAt > 0 && now - this.lastCpuSampleAt < 1000) {
            return this.lastCpuLoad;
        }
        try {
            double load = this.processor.getSystemCpuLoadBetweenTicks(this.previousTicks) * 100;
            this.previousTicks = this.processor.getSystemCpuLoadTicks();
            this.lastCpuLoad = Math.max(0, Math.min(100, Math.round(load * 100.0) / 100.0));
            this.lastCpuSampleAt = now;
            return this.lastCpuLoad;
        } catch (Throwable e) {
            return -1;
        }
    }

    // ------------------------------------------------------------------
    // Bot 状态
    // ------------------------------------------------------------------

    public List<Map<String, Object>> botSnapshots() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Bot bot : this.botService.bots().values()) {
            result.add(this.botSnapshot(bot));
        }
        return result;
    }

    private Map<String, Object> botSnapshot(Bot bot) {
        Map<String, Object> payload = new LinkedHashMap<>();
        long selfId = bot.getSelfId();
        payload.put("botId", selfId);
        payload.put("nickname", String.valueOf(selfId));
        payload.put("online", this.botService.isOnline(bot));
        try {
            ActionData<LoginInfoResp> login = bot.getLoginInfo();
            if (login != null && login.getData() != null
                    && login.getData().getNickname() != null) {
                payload.put("nickname", login.getData().getNickname());
            }
        } catch (Throwable ignored) {
            // 离线 / 接口不可用时保留 QQ 号作为昵称
        }
        return payload;
    }

    // ------------------------------------------------------------------
    // 群
    // ------------------------------------------------------------------

    public List<Map<String, Object>> groupList() {
        Map<Long, Group> local = new LinkedHashMap<>();
        for (Group group : this.groupManager.findByPredicate(g -> true)) {
            local.put(group.getGroupId(), group);
        }
        Map<Long, GroupInfoResp> remote = this.remoteGroups();
        List<Map<String, Object>> result = new ArrayList<>();
        for (GroupInfoResp info : remote.values()) {
            result.add(this.groupView(info.getGroupId(), info, local.get(info.getGroupId())));
        }
        for (Group group : local.values()) {
            if (!remote.containsKey(group.getGroupId())) {
                result.add(this.groupView(group.getGroupId(), null, group));
            }
        }
        result.sort(Comparator.comparingLong(item -> (Long) item.get("groupId")));
        return result;
    }

    private Map<String, Object> groupView(Long groupId, GroupInfoResp remote, Group local) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("groupId", groupId);
        item.put("groupName", remote == null ? "" : Objects.toString(remote.getGroupName(), ""));
        item.put("memberCount", remote == null ? 0 : Objects.toString(remote.getMemberCount(), "0"));
        item.put("maxMemberCount", remote == null ? 0 : Objects.toString(remote.getMaxMemberCount(), "0"));
        item.put("online", remote != null);
        item.put("known", local != null);
        item.put("banned", local != null && local.isBanned());
        item.put("permissions", local == null ? List.of() : List.copyOf(local.getPermissions()));
        item.put("disabledFeatures", local == null || local.getCustomData() == null
                ? List.of()
                : new GroupFeatureView(local, local.getCustomData()).disabled());
        return item;
    }

    /** 远端群列表缓存 30 秒，避免每翻一页就打一次 OneBot 接口。 */
    @SuppressWarnings("unchecked")
    private Map<Long, GroupInfoResp> remoteGroups() {
        Object cached = this.localCache.get(REMOTE_GROUP_CACHE_KEY);
        if (cached instanceof Map<?, ?>) {
            return (Map<Long, GroupInfoResp>) cached;
        }
        synchronized (this) {
            cached = this.localCache.get(REMOTE_GROUP_CACHE_KEY);
            if (cached instanceof Map<?, ?>) {
                return (Map<Long, GroupInfoResp>) cached;
            }
            Map<Long, GroupInfoResp> fetched = new LinkedHashMap<>();
            Bot bot = this.botService.firstBot().orElse(null);
            if (bot != null) {
                try {
                    ActionList<GroupInfoResp> list = bot.getGroupList();
                    if (list != null && list.getData() != null) {
                        for (GroupInfoResp info : list.getData()) {
                            if (info.getGroupId() != null) {
                                fetched.put(info.getGroupId(), info);
                            }
                        }
                    }
                    this.lastKnownGroups = Collections.unmodifiableMap(fetched);
                } catch (Throwable ignored) {
                    // 接口不可用时沿用上一次成功结果
                    fetched.putAll(this.lastKnownGroups);
                }
            } else {
                fetched.putAll(this.lastKnownGroups);
            }
            Map<Long, GroupInfoResp> snapshot = Collections.unmodifiableMap(fetched);
            this.localCache.set(REMOTE_GROUP_CACHE_KEY, snapshot, REMOTE_GROUP_TTL);
            return snapshot;
        }
    }

    public Map<String, Object> groupDetail(long groupId) {
        Group group = this.groupManager.getGroup(groupId).orElse(null);
        GroupInfoResp remote = this.remoteGroups().get(groupId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("groupId", groupId);
        payload.put("groupName", remote == null ? "" : Objects.toString(remote.getGroupName(), ""));
        payload.put("memberCount", remote == null ? 0 : Objects.toString(remote.getMemberCount(), "0"));
        payload.put("maxMemberCount", remote == null ? 0 : Objects.toString(remote.getMaxMemberCount(), "0"));
        payload.put("online", remote != null);
        payload.put("known", group != null);
        payload.put("banned", group != null && group.isBanned());
        payload.put("permissions", group == null ? List.of() : List.copyOf(group.getPermissions()));
        List<Map<String, Object>> features = new ArrayList<>();
        for (GroupFeature feature : GroupFeature.values()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", feature.key());
            item.put("name", feature.displayName());
            item.put("enabled", group == null || group.getCustomData() == null
                    || new GroupFeatureView(group, group.getCustomData()).isEnabled(feature.key()));
            features.add(item);
        }
        payload.put("features", features);
        if (group != null && group.getCustomData() != null) {
            payload.put("customData", sanitizedCustomData(group.getCustomData().any()));
        }
        Bot bot = this.botService.firstBot().orElse(null);
        payload.put("botInGroup", bot != null && this.botInGroup(bot, groupId));
        return payload;
    }

    private boolean botInGroup(Bot bot, long groupId) {
        try {
            ActionData<GroupMemberInfoResp> info = bot.getGroupMemberInfo(groupId, bot.getSelfId(), true);
            return info != null && info.getData() != null;
        } catch (Throwable e) {
            return false;
        }
    }

    public List<Map<String, Object>> groupMembers(long groupId, int limit) {
        Bot bot = this.botService.firstBot().orElse(null);
        List<Map<String, Object>> result = new ArrayList<>();
        if (bot == null) {
            return result;
        }
        try {
            ActionList<GroupMemberInfoResp> list = bot.getGroupMemberList(groupId);
            if (list == null || list.getData() == null) {
                return result;
            }
            int safe = Math.max(1, Math.min(limit, 500));
            for (GroupMemberInfoResp member : list.getData()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("userId", member.getUserId());
                item.put("nickname", Objects.toString(member.getNickname(), ""));
                item.put("card", Objects.toString(member.getCard(), ""));
                item.put("role", Objects.toString(member.getRole(), ""));
                item.put("level", Objects.toString(member.getLevel(), ""));
                item.put("title", Objects.toString(member.getTitle(), ""));
                result.add(item);
                if (result.size() >= safe) {
                    break;
                }
            }
        } catch (Throwable ignored) {
            // 接口不可用时返回空列表
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 用户
    // ------------------------------------------------------------------

    public List<Map<String, Object>> userList() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (User user : this.userManager.findByPredicate(u -> true)) {
            result.add(this.userSnapshot(user));
        }
        result.sort(Comparator.comparingLong(item -> (Long) item.get("userId")));
        return result;
    }

    private Map<String, Object> userSnapshot(User user) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("userId", user.getUserId());
        item.put("username", Objects.toString(user.getUsername(), ""));
        item.put("avatar", Objects.toString(user.getUserAvatarUrl(), ""));
        item.put("banned", user.isBanned());
        item.put("eula", user.hasAcceptedEula());
        item.put("permissionLevel", user.getPermissionLevel() == null ? 0 : user.getPermissionLevel());
        item.put("permissionName", permissionName(user.getPermissionLevel()));
        item.put("balance", this.economyService.balanceOf(user));
        item.put("permissions", List.copyOf(user.getPermissions()));
        return item;
    }

    public Map<String, Object> userDetail(long userId) {
        User user = this.userManager.getUser(userId).orElseThrow(
                () -> cc.thonly.horainingyoubot.dashboard.DashboardException.notFound("用户不存在：" + userId));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userId", user.getUserId());
        payload.put("username", Objects.toString(user.getUsername(), ""));
        payload.put("avatar", Objects.toString(user.getUserAvatarUrl(), ""));
        payload.put("banned", user.isBanned());
        payload.put("eula", user.hasAcceptedEula());
        payload.put("permissionLevel", user.getPermissionLevel() == null ? 0 : user.getPermissionLevel());
        payload.put("permissionName", permissionName(user.getPermissionLevel()));
        payload.put("permissions", List.copyOf(user.getPermissions()));
        payload.put("balance", this.economyService.balanceOf(user));
        if (user.getCustomData() != null) {
            payload.put("customData", sanitizedCustomData(user.getCustomData().any()));
        }
        return payload;
    }

    public List<Map<String, Object>> userEconomyHistory(long userId, int limit) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (EconomyTransaction transaction : this.economyService.history(userId, limit)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", transaction.getId());
            item.put("type", transaction.getType());
            item.put("amount", transaction.getAmount());
            item.put("balanceAfter", transaction.getBalanceAfter());
            item.put("counterparty", transaction.getCounterparty());
            item.put("detail", Objects.toString(transaction.getDetail(), ""));
            item.put("createdAt", transaction.getCreatedAt() == null ? null : transaction.getCreatedAt().toString());
            result.add(item);
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 排行榜
    // ------------------------------------------------------------------

    public List<Map<String, Object>> leaderboard(String metric, int limit) {
        int safe = Math.max(1, Math.min(limit, 100));
        List<UserStats> stats = switch (metric == null ? "balance" : metric) {
            case "sign" -> this.userStatsRepository.findByOrderBySignStreakDesc(Limit.of(safe));
            case "faith" -> this.userStatsRepository.findByOrderByFaithLevelDescFaithValueDesc(Limit.of(safe));
            case "wife" -> this.userStatsRepository.findByOrderByWifeCountDesc(Limit.of(safe));
            default -> this.userStatsRepository.findByOrderByBalanceDesc(Limit.of(safe));
        };
        List<Map<String, Object>> result = new ArrayList<>();
        for (UserStats stat : stats) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("userId", stat.getUserId());
            item.put("username", this.userRepository.findById(stat.getUserId())
                    .map(User::getUsername).orElse(String.valueOf(stat.getUserId())));
            item.put("balance", stat.getBalance());
            item.put("signStreak", stat.getSignStreak());
            item.put("faithLevel", stat.getFaithLevel());
            item.put("faithValue", stat.getFaithValue());
            item.put("wifeCount", stat.getWifeCount());
            result.add(item);
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 命令
    // ------------------------------------------------------------------

    public int rootCommandCount() {
        return this.distinctRoots().size();
    }

    private List<CommandNode> distinctRoots() {
        Set<CommandNode> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<CommandNode> roots = new ArrayList<>();
        for (CommandNode node : this.commands.getRoot2Node().values()) {
            if (node.isRoot() && seen.add(node)) {
                roots.add(node);
            }
        }
        return roots;
    }

    public List<Map<String, Object>> commandTree() {
        List<Map<String, Object>> roots = new ArrayList<>();
        for (CommandNode node : this.distinctRoots()) {
            roots.add(this.commandView(node));
        }
        return roots;
    }

    private Map<String, Object> commandView(CommandNode node) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("name", node.getName());
        item.put("path", node.path());
        item.put("description", node.getDescription());
        item.put("owner", node.getOwner());
        item.put("feature", node.getFeature());
        item.put("cooldown", node.getCooldownSeconds());
        item.put("permissionLevel", node.getPermissionLevel());
        item.put("predicate", node.hasPredicate());
        item.put("aliases", node.getAliasNames());
        item.put("arguments", node.getArguments());
        item.put("executable", node.hasExecutor());
        List<Map<String, Object>> children = new ArrayList<>();
        for (CommandNode child : node.getChildren()) {
            children.add(this.commandView(child));
        }
        item.put("children", children);
        return item;
    }

    // ------------------------------------------------------------------
    // 插件
    // ------------------------------------------------------------------

    public List<Map<String, Object>> pluginList() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (PluginContainer container : this.pluginManager.list()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", container.id());
            item.put("name", container.descriptor().name());
            item.put("version", container.descriptor().version());
            item.put("description", container.descriptor().description());
            item.put("authors", container.descriptor().authors());
            item.put("origin", container.origin().name());
            item.put("state", container.state().name());
            item.put("disabled", this.pluginManager.isDisabled(container.id()));
            item.put("error", container.error());
            item.put("commands", this.pluginManager.commandCount(container.id()));
            item.put("listeners", this.pluginManager.listenerCount(container.id()));
            item.put("jar", container.jarPath() == null ? null : container.jarPath().getFileName().toString());
            result.add(item);
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 审计 / 记录
    // ------------------------------------------------------------------

    public List<Map<String, Object>> recordLogs(String type, int limit) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (RecordLog log : this.recordLogService.getLatest(
                type == null || type.isBlank() ? "audit" : type,
                Math.max(1, Math.min(limit, 200)))) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", log.getId());
            item.put("type", log.getType());
            item.put("time", log.getTime() == null ? null : log.getTime().toString());
            item.put("info", log.getInfo());
            result.add(item);
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    public static String permissionName(Integer level) {
        if (level == null) {
            return "未知";
        }
        return switch (level) {
            case 0 -> "访客";
            case 1 -> "普通用户";
            case 2 -> "协管";
            case 3 -> "管理员";
            case 4 -> "所有者";
            default -> "等级 " + level;
        };
    }

    /** 剔除可能包含隐私 / 密钥的 customData 字段，控制台只展示可读键。 */
    public static Map<String, Object> sanitizedCustomData(Map<String, Object> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            String key = entry.getKey() == null ? "" : entry.getKey().toLowerCase();
            if (key.contains("token") || key.contains("password") || key.contains("secret")
                    || key.contains("cookie") || key.contains("access_key")) {
                result.put(entry.getKey(), "[已隐藏]");
            } else if (entry.getValue() != null
                    && !(entry.getValue() instanceof Map)
                    && !(entry.getValue() instanceof List)) {
                result.put(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }
}
