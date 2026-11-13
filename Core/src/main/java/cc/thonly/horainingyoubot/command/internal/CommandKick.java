package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.*;
import cc.thonly.horainingyoubot.data.db.Group;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.service.AuditLogger;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Optional;

@Command
public class CommandKick implements CommandEntrypoint {

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    AuditLogger auditLogger;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("kick")
                        .withPredicate(ContextPredicate.BOT_OR_GROUP)
                        .withArguments("#{group} #{user} #{reject_add_request}")
                        .withDefaultArgument("reject_add_request", false)
                        .withAliasName("踢出")
                        .withExecutor((bot, event, args) -> {
                            Optional<User> userOptional = args.getUser("user");
                            Optional<Group> groupOptional = args.getGroup("group");
                            boolean rejectAddRequest = args.getBoolean("reject_add_request");
                            if (userOptional.isEmpty() || groupOptional.isEmpty()) {
                                return;
                            }
                            User user = userOptional.get();
                            Group group = groupOptional.get();
                            // 修复：带目标群的踢人必须校验操作者在「目标群」的管理权限，
                            // 不能拿当前消息所在群的管理员身份跨群操作
                            User operator = this.userManager.getOrCreate(event);
                            if (!ContextPredicate.canManageGroup(bot, operator, group)) {
                                MsgTool.reply(bot, event, "你没有管理该群的权限");
                                return;
                            }
                            if (group.hasMember(bot, user) && group.hasGroupPermission(bot)) {
                                group.kick(bot, user, rejectAddRequest);
                                this.auditLogger.log("kick", event,
                                        "target=" + user.getUserId() + ", group=" + group.getGroupId()
                                                + ", rejectAddRequest=" + rejectAddRequest);
                                MsgTool.reply(bot, event, "已将 %s %s移出群聊 %s".formatted(user.getUserId(), rejectAddRequest ? "永久" : "", group.getGroupId()));
                            }
                        })
                        .addNode("member")
                        .withPredicate(ContextPredicate.BOT_OR_GROUP)
                        .withArguments("#{user} #{reject_add_request}")
                        .withDefaultArgument("reject_add_request", false)
                        .withAliasName("成员")
                        .withExecutor((bot, event, args) -> {
                            Optional<User> userOptional = args.getUser("user");
                            boolean rejectAddRequest = args.getBoolean("reject_add_request");
                            Long groupId = event.getGroupId();
                            if (groupId == null) {
                                MsgTool.reply(bot, event, "请在群聊中操作");
                                return;
                            }
                            userOptional.ifPresent(user -> {
                                bot.setGroupKick(event.getGroupId(), user.getUserId(), rejectAddRequest);
                                this.auditLogger.log("kick-member", event,
                                        "target=" + user.getUserId() + ", rejectAddRequest=" + rejectAddRequest);
                                MsgTool.reply(bot, event, "已将 %s %s移出群聊 %s".formatted(user.getUserId(), rejectAddRequest ? "永久" : "", event.getGroupId()));
                            });
                        })
                        .up()
        );
    }
}
