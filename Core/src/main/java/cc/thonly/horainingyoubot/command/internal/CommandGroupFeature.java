package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.command.ContextPredicate;
import cc.thonly.horainingyoubot.data.db.Group;
import cc.thonly.horainingyoubot.data.feature.GroupFeature;
import cc.thonly.horainingyoubot.data.view.GroupFeatureView;
import cc.thonly.horainingyoubot.service.AuditLogger;
import cc.thonly.horainingyoubot.service.GroupManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 群级功能开关命令。
 *
 * <pre>
 * /群功能                  查看本群功能状态
 * /群功能 开启 抽老婆
 * /群功能 关闭 点歌
 * </pre>
 *
 * <p>权限：群管理员或全局 MODERATOR。</p>
 */
@Command
public class CommandGroupFeature implements CommandEntrypoint {

    @Autowired
    GroupManagerImpl groupManager;

    @Autowired
    AuditLogger auditLogger;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("群功能")
                        .withAliasName("group-feature", "features")
                        .withPredicate(ContextPredicate.BOT_OR_GROUP)
                        .withArguments("#{action} #{feature}")
                        .withDescription("查看或开关本群功能")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> {
                            Long groupId = event.getGroupId();
                            if (groupId == null) {
                                MsgTool.reply(bot, event, "请在群聊中使用");
                                return;
                            }
                            Group group = this.groupManager.getOrCreate(event);
                            if (group == null) {
                                MsgTool.reply(bot, event, "无法读取群数据");
                                return;
                            }

                            String action = args.getString("action");
                            if (action == null || action.isBlank()
                                    || action.equalsIgnoreCase("列表")
                                    || action.equalsIgnoreCase("list")) {
                                MsgTool.reply(bot, event, this.renderStatus(group));
                                return;
                            }

                            GroupFeature feature = GroupFeature.byKeyOrName(args.getString("feature"));
                            if (feature == null) {
                                MsgTool.reply(bot, event, "未知功能，发送 /群功能 查看可用列表");
                                return;
                            }

                            Boolean enable = switch (action.toLowerCase()) {
                                case "开启", "开", "enable", "on" -> Boolean.TRUE;
                                case "关闭", "关", "disable", "off" -> Boolean.FALSE;
                                default -> null;
                            };
                            if (enable == null) {
                                MsgTool.reply(bot, event, "用法：/群功能 开启|关闭 <功能名>");
                                return;
                            }

                            this.groupManager.update(groupId,
                                    g -> new GroupFeatureView(g, g.getCustomData())
                                            .setEnabled(feature.key(), enable));
                            this.auditLogger.log("group-feature", event,
                                    "feature=" + feature.key() + ", enabled=" + enable);
                            MsgTool.reply(bot, event,
                                    "已%s「%s」功能".formatted(enable ? "开启" : "关闭", feature.displayName()));
                        })
        );
    }

    private String renderStatus(Group group) {
        GroupFeatureView view = new GroupFeatureView(group, group.getCustomData());
        StringBuilder sb = new StringBuilder("本群功能开关：\n");
        for (GroupFeature feature : GroupFeature.values()) {
            sb.append(view.isEnabled(feature.key()) ? "[开] " : "[关] ")
                    .append(feature.displayName())
                    .append("（").append(feature.key()).append("）\n");
        }
        sb.append("\n用法：/群功能 开启|关闭 <功能名>");
        return sb.toString();
    }
}
