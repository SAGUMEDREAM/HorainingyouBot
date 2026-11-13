package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.*;
import cc.thonly.horainingyoubot.data.db.Group;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.service.AuditLogger;
import cc.thonly.horainingyoubot.service.GroupManagerImpl;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Optional;

@Command
public class CommandMute implements CommandEntrypoint {

    @Autowired
    GroupManagerImpl groupManager;

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    AuditLogger auditLogger;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("mute")
                        .withPredicate(ContextPredicate.BOT_OR_GROUP)
                        .withArguments("#{group} #{user} #{duration}")
                        .withAliasName("禁言")
                        .withDefaultArgument("duration", 30 * 60)
                        .withExecutor((bot, event, args) -> {
                            Optional<User> userOptional = args.getUser("user");
                            Optional<Group> groupOptional = args.getGroup("group");
                            int duration = args.getInt("duration");
                            if (userOptional.isEmpty() || groupOptional.isEmpty()) {
                                return;
                            }
                            User user = userOptional.get();
                            Group group = groupOptional.get();
                            User operator = this.userManager.getOrCreate(event);
                            if (!ContextPredicate.canManageGroup(bot, operator, group)) {
                                MsgTool.reply(bot, event, "你没有管理该群的权限");
                                return;
                            }
                            if (group.hasMember(bot, user) && group.hasGroupPermission(bot)) {;
                                group.mute(bot, user, duration);
                                this.auditLogger.log("mute", event,
                                        "target=" + user.getUserId() + ", group=" + group.getGroupId()
                                                + ", duration=" + duration);
                                MsgTool.reply(bot, event, "已将 %s 禁言 %s 秒".formatted(user.getUserId(), duration));
                            }
                        })
                        .addNode("member")
                        .withPredicate(ContextPredicate.BOT_OR_GROUP)
                        .withArguments("#{user} #{duration}")
                        .withAliasName("成员")
                        .withDefaultArgument("duration", 30 * 60)
                        .withExecutor((bot, event, args) -> {
                            Optional<User> userOptional = args.getUser("user");
                            int duration = args.getInt("duration");
                            Long groupId = event.getGroupId();
                            if (groupId == null) {
                                MsgTool.reply(bot, event, "请在群聊中操作");
                                return;
                            }
                            Group group = this.groupManager.getOrCreate(event);
                            if (!group.hasGroupPermission(bot)) {
                                return;
                            }
                            userOptional.ifPresent(user -> {
                                bot.setGroupBan(event.getGroupId(), user.getUserId(), duration);
                                this.auditLogger.log("mute-member", event,
                                        "target=" + user.getUserId() + ", duration=" + duration);
                                MsgTool.reply(bot, event, "已将 %s 禁言 %s 秒".formatted(user.getUserId(), duration));
                            });
                        })
                        .up()
        );
    }
}
