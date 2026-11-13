package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.*;
import cc.thonly.horainingyoubot.data.PermissionLevel;
import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.repository.UserRepository;
import cc.thonly.horainingyoubot.service.AuditLogger;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.service.UserStatsService;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.action.common.ActionData;
import com.mikuac.shiro.dto.action.response.StrangerInfoResp;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.*;

@Slf4j
@Command
public class CommandUser implements CommandEntrypoint {
    @Autowired
    UserManagerImpl userManager;

    @Autowired
    UserRepository userRepository;

    @Autowired
    cc.thonly.horainingyoubot.service.DatabaseWriter databaseWriter;

    @Autowired
    AuditLogger auditLogger;

    @Autowired
    UserStatsService userStatsService;

    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("user")
                        .withPermissionLevel(PermissionLevel.MODERATOR)
                        .addNode("get", (bot, event, args) -> {
                            Optional<User> userOptional = args.getUser("user");
                            String keyName = args.getString("key");
                            if (keyName == null) {
                                bot.sendMsg(event, "缺少参数 key", false);
                                return;
                            }
                            userOptional.ifPresentOrElse(user -> {
                                CustomData customData = user.getCustomData();
                                Object any = customData.getAny(keyName);
                                bot.sendMsg(event, ArrayMsgUtils.builder().reply(event.getMessageId()).text("获取结果：%s[{%s: %s}]".formatted(user.getUsername(), keyName, any)).build(), false);
                            }, () -> bot.sendMsg(event, "无法获取用户", false));
                        })
                        .withPermissionLevel(PermissionLevel.MODERATOR)
                        .withArguments("#{user} #{key}")
                        .up()
                        .addNode("modify", (bot, event, args) -> {
                            Optional<User> userOptional = args.getUser("user");
                            String keyName = args.getString("key");
                            if (keyName == null) {
                                bot.sendMsg(event, "缺少参数 key", false);
                                return;
                            }
                            String typeName = args.getString("type");
                            if (typeName == null) {
                                bot.sendMsg(event, "缺少参数 type", false);
                                return;
                            }
                            Object value;
                            switch (typeName.toLowerCase()) {
                                case "int", "long" -> value = args.getLong("value");
                                case "float", "double" -> value = args.getDouble("value");
                                case "string" -> value = args.getString("value");
                                case "null" -> value = null;
                                default -> {
                                    return;
                                }
                            }
                            Object finalValue = value;
                            userOptional.ifPresentOrElse(user -> {
                                this.userManager.update(user.getUserId(), u -> {
                                    CustomData customData = u.getCustomData();
                                    if (finalValue == null) {
                                        customData.remove(keyName);
                                    } else {
                                        customData.put(keyName, finalValue);
                                    }
                                });
                                this.auditLogger.log("user-modify", event,
                                        "target=" + user.getUserId() + ", key=" + keyName + ", value=" + finalValue);
                                // 直接改 CustomData 后异步刷新排行榜快照
                                this.userStatsService.syncUserAsync(user.getUserId());
                                bot.sendMsg(event, ArrayMsgUtils.builder().reply(event.getMessageId()).text("已设置：%s[{%s: %s}]".formatted(user.getUsername(), keyName, finalValue)).build(), false);
                            }, () -> bot.sendMsg(event, "无法获取用户", false));
                        })
                        .withPermissionLevel(PermissionLevel.MODERATOR)
                        .withArguments("#{user} #{key} #{value} #{type}")
                        .up()
                        .addNode("accept", (bot, event, args) -> {
                            String flag = args.getString("flag");
                            if (flag == null) {
                                return;
                            }
                            // 修复：原实现传 false，/user accept 实际执行的是拒绝
                            bot.setFriendAddRequest(flag, true, "");
                        })
                        .withArguments("#{flag}")
                        .withPermissionLevel(PermissionLevel.MODERATOR)
                        .up()
                        .addNode("reject", (bot, event, args) -> {
                            String flag = args.getString("flag");
                            if (flag == null) {
                                return;
                            }
                            bot.setFriendAddRequest(flag, false, "");
                        })
                        .withArguments("#{flag}")
                        .withPermissionLevel(PermissionLevel.MODERATOR)
                        .up()
                        .addNode("ban", (bot, event, args) -> {
                            Optional<User> userOptional = args.getUser("user");
                            userOptional.ifPresentOrElse(user -> {
                                this.userManager.update(user.getUserId(), u -> u.setBanned(true));
                                this.auditLogger.log("user-ban", event, "target=" + user.getUserId());
                                bot.sendMsg(event, ArrayMsgUtils.builder().reply(event.getMessageId()).text("已封禁用户 %s".formatted(user.getUserId())).build(), false);
                            }, () -> bot.sendMsg(event, "无法获取用户", false));
                        })
                        .withArguments("#{user}")
                        .withPermissionLevel(PermissionLevel.MODERATOR)
                        .up()
                        .addNode("pardon", (bot, event, args) -> {
                            Optional<User> userOptional = args.getUser("user");
                            userOptional.ifPresentOrElse(user -> {
                                this.userManager.update(user.getUserId(), u -> u.setBanned(false));
                                this.auditLogger.log("user-pardon", event, "target=" + user.getUserId());
                                bot.sendMsg(event, ArrayMsgUtils.builder().reply(event.getMessageId()).text("已解封用户 %s".formatted(user.getUserId())).build(), false);
                            }, () -> bot.sendMsg(event, "无法获取用户", false));
                        })
                        .withArguments("#{user}")
                        .withPermissionLevel(PermissionLevel.MODERATOR)
                        .up()
                        .addNode("to-string", (bot, event, args) -> {
                            Optional<User> userOptional = args.getUser("user");
                            userOptional.ifPresentOrElse(user -> {
                                bot.sendMsg(event, ArrayMsgUtils.builder().text(user.toString()).build(), false);
                            }, () -> bot.sendMsg(event, "无法获取用户", false));
                        })
                        .withArguments("#{user}")
                        .withPermissionLevel(PermissionLevel.MODERATOR)
                        .up()
                        .addNode("update-all", (bot, event, args) -> {
                            MsgTool.reply(bot, event, "更新中...");
                            // 修复：全表 + 逐人 HTTP 放到虚拟线程，避免阻塞消息处理；
                            // 同时补齐 strangerInfo / data 的空值判断。
                            Thread.startVirtualThread(() -> {
                                try {
                                    List<User> users = this.userRepository.findAll();
                                    Set<User> changed = new LinkedHashSet<>(16);
                                    for (User user : users) {
                                        ActionData<StrangerInfoResp> strangerInfo =
                                                bot.getStrangerInfo(user.getUserId(), false);
                                        if (strangerInfo == null || strangerInfo.getData() == null) {
                                            continue;
                                        }
                                        String nickname = strangerInfo.getData().getNickname();
                                        if (nickname != null && !Objects.equals(user.getUsername(), nickname)) {
                                            user.setUsername(nickname);
                                            changed.add(user);
                                        }
                                    }
                                    this.databaseWriter.write(() -> this.userRepository.saveAll(changed));
                                    MsgTool.reply(bot, event, "成功更新%s条用户数据".formatted(changed.size()));
                                } catch (Exception e) {
                                    log.error("批量更新用户信息失败", e);
                                    MsgTool.reply(bot, event, "批量更新失败，已记录日志");
                                }
                            });
                        })
                        .withPermissionLevel(PermissionLevel.MODERATOR)
                        .up()
                        .up()
        );
    }
}
