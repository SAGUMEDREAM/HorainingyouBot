package cc.thonly.horainingyoubot.dashboard.web;

import cc.thonly.horainingyoubot.dashboard.DashboardException;
import cc.thonly.horainingyoubot.dashboard.auth.DashboardAuthService;
import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import cc.thonly.horainingyoubot.data.db.Group;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.feature.GroupFeature;
import cc.thonly.horainingyoubot.data.view.GroupFeatureView;
import cc.thonly.horainingyoubot.service.AuditLogger;
import cc.thonly.horainingyoubot.service.BotServiceImpl;
import cc.thonly.horainingyoubot.service.EconomyService;
import cc.thonly.horainingyoubot.service.GroupManagerImpl;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import com.mikuac.shiro.core.Bot;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 群与用户管理操作。
 */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardGroupUserController {

    private final BotServiceImpl botService;
    private final GroupManagerImpl groupManager;
    private final UserManagerImpl userManager;
    private final EconomyService economyService;
    private final AuditLogger auditLogger;
    private final DashboardAuthService authService;

    public DashboardGroupUserController(BotServiceImpl botService,
                                        GroupManagerImpl groupManager,
                                        UserManagerImpl userManager,
                                        EconomyService economyService,
                                        AuditLogger auditLogger,
                                        DashboardAuthService authService) {
        this.botService = botService;
        this.groupManager = groupManager;
        this.userManager = userManager;
        this.economyService = economyService;
        this.auditLogger = auditLogger;
        this.authService = authService;
    }

    // ------------------------------------------------------------------
    // 群操作
    // ------------------------------------------------------------------

    public record BanRequest(Boolean banned) {
    }

    public record EnabledRequest(Boolean enabled) {
    }

    public record FeatureRequest(String feature, Boolean enabled) {
    }

    public record PermissionRequest(String permission, Boolean enabled) {
    }

    public record MuteRequest(Long userId, Integer seconds) {
    }

    public record KickRequest(Long userId, Boolean rejectAddRequest) {
    }

    @PostMapping("/groups/{groupId}/ban")
    public Map<String, Object> banGroup(@PathVariable long groupId,
                                        @RequestBody BanRequest body,
                                        HttpServletRequest request) {
        if (body == null || body.banned() == null) {
            throw DashboardException.badRequest("缺少 banned 参数");
        }
        this.ensureGroup(groupId);
        this.groupManager.update(groupId, group -> group.setBanned(body.banned()));
        this.audit(request, "group.ban", groupId, "设置封禁=" + body.banned());
        return this.ok("已" + (body.banned() ? "封禁" : "解封") + "群 " + groupId);
    }

    @PostMapping("/groups/{groupId}/mute-all")
    public Map<String, Object> muteAll(@PathVariable long groupId,
                                       @RequestBody EnabledRequest body,
                                       HttpServletRequest request) {
        if (body == null || body.enabled() == null) {
            throw DashboardException.badRequest("缺少 enabled 参数");
        }
        Bot bot = this.requireBot();
        Group group = this.ensureGroup(groupId);
        this.requireBotAdmin(group, bot);
        group.muteForWhole(bot, body.enabled());
        this.audit(request, "group.mute-all", groupId, "全员禁言=" + body.enabled());
        return this.ok("已" + (body.enabled() ? "开启" : "关闭") + "全员禁言");
    }

    @PostMapping("/groups/{groupId}/mute")
    public Map<String, Object> muteMember(@PathVariable long groupId,
                                          @RequestBody MuteRequest body,
                                          HttpServletRequest request) {
        if (body == null || body.userId() == null) {
            throw DashboardException.badRequest("缺少 userId 参数");
        }
        int seconds = body.seconds() == null ? 1800 : body.seconds();
        if (seconds < 0 || seconds > 30 * 24 * 3600) {
            throw DashboardException.badRequest("禁言时长需在 0 秒到 30 天之间");
        }
        Bot bot = this.requireBot();
        Group group = this.ensureGroup(groupId);
        this.requireBotAdmin(group, bot);
        group.mute(bot, this.transientUser(body.userId()), seconds);
        this.audit(request, "group.mute", groupId,
                "禁言 " + body.userId() + " " + seconds + " 秒");
        return this.ok(seconds == 0 ? "已解除禁言" : "已禁言 " + seconds + " 秒");
    }

    @PostMapping("/groups/{groupId}/kick")
    public Map<String, Object> kickMember(@PathVariable long groupId,
                                          @RequestBody KickRequest body,
                                          HttpServletRequest request) {
        if (body == null || body.userId() == null) {
            throw DashboardException.badRequest("缺少 userId 参数");
        }
        Bot bot = this.requireBot();
        Group group = this.ensureGroup(groupId);
        this.requireBotAdmin(group, bot);
        boolean reject = Boolean.TRUE.equals(body.rejectAddRequest());
        group.kick(bot, this.transientUser(body.userId()), reject);
        this.audit(request, "group.kick", groupId,
                "踢出 " + body.userId() + "，拒绝再次加群=" + reject);
        return this.ok("已踢出成员 " + body.userId());
    }

    @PostMapping("/groups/{groupId}/features")
    public Map<String, Object> feature(@PathVariable long groupId,
                                       @RequestBody FeatureRequest body,
                                       HttpServletRequest request) {
        if (body == null || body.feature() == null || body.enabled() == null) {
            throw DashboardException.badRequest("缺少 feature 或 enabled 参数");
        }
        GroupFeature feature = GroupFeature.byKeyOrName(body.feature());
        if (feature == null) {
            throw DashboardException.badRequest("未知功能：" + body.feature());
        }
        this.ensureGroup(groupId);
        this.groupManager.update(groupId, group ->
                group.getView(GroupFeatureView::new).setEnabled(feature.key(), body.enabled()));
        this.audit(request, "group.feature", groupId,
                feature.displayName() + "=" + body.enabled());
        return this.ok("已" + (body.enabled() ? "开启" : "关闭") + "「" + feature.displayName() + "」");
    }

    @PostMapping("/groups/{groupId}/permissions")
    public Map<String, Object> permission(@PathVariable long groupId,
                                          @RequestBody PermissionRequest body,
                                          HttpServletRequest request) {
        if (body == null || body.permission() == null || body.permission().isBlank()
                || body.enabled() == null) {
            throw DashboardException.badRequest("缺少 permission 或 enabled 参数");
        }
        String permission = body.permission().trim();
        if (permission.length() > 64) {
            throw DashboardException.badRequest("权限名过长");
        }
        this.ensureGroup(groupId);
        this.groupManager.update(groupId, group -> {
            if (body.enabled()) {
                if (!group.getPermissions().contains(permission)) {
                    group.getPermissions().add(permission);
                }
            } else {
                group.getPermissions().remove(permission);
            }
        });
        this.audit(request, "group.permission", groupId,
                permission + "=" + body.enabled());
        return this.ok("已更新群权限 " + permission);
    }

    @PostMapping("/groups/{groupId}/exit")
    public Map<String, Object> exitGroup(@PathVariable long groupId, HttpServletRequest request) {
        Bot bot = this.requireBot();
        this.ensureGroup(groupId);
        bot.setGroupLeave(groupId, false);
        this.audit(request, "group.exit", groupId, "命令 Bot 退群");
        return this.ok("已向 Bot 发送退群指令");
    }

    // ------------------------------------------------------------------
    // 用户操作
    // ------------------------------------------------------------------

    public record PermissionLevelRequest(Integer level) {
    }

    public record EulaRequest(Boolean accepted) {
    }

    public record BalanceRequest(Double amount, String reason) {
    }

    public record CustomDataRequest(String key, Object value) {
    }

    @PostMapping("/users/{userId}/ban")
    public Map<String, Object> banUser(@PathVariable long userId,
                                       @RequestBody BanRequest body,
                                       HttpServletRequest request) {
        if (body == null || body.banned() == null) {
            throw DashboardException.badRequest("缺少 banned 参数");
        }
        this.requireUser(userId);
        this.userManager.update(userId, user -> user.setBanned(body.banned()));
        this.audit(request, "user.ban", null, "用户 " + userId + " 封禁=" + body.banned());
        return this.ok("已" + (body.banned() ? "封禁" : "解封") + "用户 " + userId);
    }

    @PostMapping("/users/{userId}/permission")
    public Map<String, Object> setPermission(@PathVariable long userId,
                                             @RequestBody PermissionLevelRequest body,
                                             HttpServletRequest request) {
        if (body == null || body.level() == null) {
            throw DashboardException.badRequest("缺少 level 参数");
        }
        int level = body.level();
        if (level < 0 || level > 4) {
            throw DashboardException.badRequest("权限等级需在 0-4 之间");
        }
        this.requireUser(userId);
        this.userManager.update(userId, user -> user.setPermissionLevel(level));
        this.audit(request, "user.permission", null, "用户 " + userId + " 等级=" + level);
        return this.ok("已设置用户 " + userId + " 权限等级为 " + level);
    }

    @PostMapping("/users/{userId}/eula")
    public Map<String, Object> setEula(@PathVariable long userId,
                                       @RequestBody EulaRequest body,
                                       HttpServletRequest request) {
        if (body == null || body.accepted() == null) {
            throw DashboardException.badRequest("缺少 accepted 参数");
        }
        this.requireUser(userId);
        this.userManager.update(userId, user -> user.setEula(body.accepted()));
        this.audit(request, "user.eula", null, "用户 " + userId + " EULA=" + body.accepted());
        return this.ok("已更新用户 EULA 状态");
    }

    @PostMapping("/users/{userId}/balance")
    public Map<String, Object> adjustBalance(@PathVariable long userId,
                                             @RequestBody BalanceRequest body,
                                             HttpServletRequest request) {
        if (body == null || body.amount() == null || body.amount() == 0) {
            throw DashboardException.badRequest("金额不能为 0");
        }
        double amount = body.amount();
        if (!Double.isFinite(amount) || Math.abs(amount) > 1_000_000_000d) {
            throw DashboardException.badRequest("金额超出允许范围");
        }
        this.requireUser(userId);
        String reason = body.reason() == null || body.reason().isBlank()
                ? "面板调整" : body.reason().trim();
        String detail = "面板调整：" + reason;
        boolean ok;
        if (amount > 0) {
            ok = this.economyService.addBalance(userId, amount, EconomyTransaction.TYPE_ADMIN, detail);
        } else {
            ok = this.economyService.deductBalance(userId, -amount, EconomyTransaction.TYPE_ADMIN, detail);
        }
        if (!ok) {
            throw DashboardException.conflict(amount < 0 ? "余额不足，扣减失败" : "调整失败");
        }
        double balance = this.economyService.balanceOf(userId);
        this.audit(request, "user.balance", null,
                "用户 " + userId + " " + (amount > 0 ? "+" : "") + amount + "，原因：" + reason);
        Map<String, Object> payload = this.ok("余额已更新为 " + balance);
        payload.put("balance", balance);
        return payload;
    }

    @PostMapping("/users/{userId}/custom-data")
    public Map<String, Object> customData(@PathVariable long userId,
                                          @RequestBody CustomDataRequest body,
                                          HttpServletRequest request) {
        if (body == null || body.key() == null || body.key().isBlank()) {
            throw DashboardException.badRequest("缺少 key 参数");
        }
        String key = body.key().trim();
        if (key.length() > 100) {
            throw DashboardException.badRequest("key 过长");
        }
        this.requireUser(userId);
        this.userManager.update(userId, user -> {
            if (body.value() == null) {
                user.getCustomData().remove(key);
            } else {
                user.getCustomData().put(key, body.value());
            }
        });
        this.audit(request, "user.custom-data", null,
                "用户 " + userId + " 设置 " + key);
        return this.ok(body.value() == null ? "已删除字段 " + key : "已更新字段 " + key);
    }

    /** 面板调整余额时保证用户已存在，避免 addBalance 静默失败。 */
    private User requireUser(long userId) {
        return this.userManager.getUser(userId).orElseThrow(
                () -> DashboardException.notFound("用户不存在：" + userId));
    }

    private Group ensureGroup(long groupId) {
        Group group = this.groupManager.getGroup(groupId).orElse(null);
        if (group == null) {
            group = this.groupManager.forceCreateGroup(groupId);
        }
        if (group == null) {
            throw DashboardException.badRequest("无法创建群记录：" + groupId);
        }
        return group;
    }

    private User transientUser(long userId) {
        User user = new User();
        user.setUserId(userId);
        return user;
    }

    private Bot requireBot() {
        return this.botService.firstBot().orElseThrow(
                () -> DashboardException.conflict("当前没有在线的 Bot 连接"));
    }

    private void requireBotAdmin(Group group, Bot bot) {
        if (!group.hasGroupPermission(bot)) {
            throw DashboardException.conflict("Bot 在该群没有管理员权限，操作已取消");
        }
    }

    private void audit(HttpServletRequest request, String action, Long groupId, String detail) {
        this.auditLogger.log(action, null, groupId,
                "面板[" + this.authService.clientIp(request) + "] " + detail);
    }

    private Map<String, Object> ok(String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", true);
        payload.put("message", message);
        return payload;
    }
}
