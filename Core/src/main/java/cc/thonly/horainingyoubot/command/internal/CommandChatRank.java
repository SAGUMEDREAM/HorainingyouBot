package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.service.DailyTaskService;
import cc.thonly.horainingyoubot.service.MessageStatService;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

/**
 * 群发言排行榜。
 *
 * <pre>
 * /发言排行            本群今日
 * /发言排行 周 5       本群本周前 5
 * /发言排行 月 全局    全部群本月
 * </pre>
 */
@Command
public class CommandChatRank implements CommandEntrypoint {

    @Autowired
    MessageStatService messageStatService;

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    DailyTaskService dailyTaskService;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("发言排行")
                        .withAliasName("发言榜", "chatrank")
                        .withArguments("#{period} #{extra}")
                        .withDescription("查看日/周/月发言排行榜")
                        .withCooldown(5)
                        .withExecutor((bot, event, args) -> {
                            MessageStatService.Period period =
                                    parsePeriod(args.getString("period"));
                            String extra = args.getString("extra");
                            boolean global = extra != null
                                    && ("全局".equals(extra) || "global".equalsIgnoreCase(extra));
                            int limit = 10;
                            if (extra != null && !global) {
                                try {
                                    limit = Math.max(1, Math.min(50, Integer.parseInt(extra.trim())));
                                } catch (NumberFormatException ignored) {
                                    // 非数字时忽略，保持默认条数
                                }
                            }
                            Long groupId = global ? null : event.getGroupId();
                            if (!global && groupId == null) {
                                MsgTool.reply(bot, event, "私聊只能查看全局排行：/发言排行 日 全局");
                                return;
                            }

                            List<MessageStatService.RankEntry> entries =
                                    this.messageStatService.top(groupId, period, limit);
                            String scope = global ? "全服" : "本群";
                            String title = "%s%s发言排行".formatted(scope, periodName(period));
                            if (entries.isEmpty()) {
                                MsgTool.reply(bot, event, title + "：暂无数据，多在群里说说话吧");
                                return;
                            }

                            StringBuilder sb = new StringBuilder(title).append("：\n");
                            int index = 1;
                            for (MessageStatService.RankEntry entry : entries) {
                                sb.append(index++).append(". ")
                                        .append(entry.userId())
                                        .append(" — ").append(entry.count()).append(" 条\n");
                            }
                            MsgTool.reply(bot, event, sb.toString().trim());

                            this.userManager.updateOrCreateAndGet(event, user -> {
                                this.dailyTaskService.incrementLocked(user, DailyTask.RANK);
                                return user;
                            });
                        })
        );
    }

    private static MessageStatService.Period parsePeriod(String input) {
        if (input == null) {
            return MessageStatService.Period.DAY;
        }
        return switch (input.trim().toLowerCase()) {
            case "周", "week", "w" -> MessageStatService.Period.WEEK;
            case "月", "month", "m" -> MessageStatService.Period.MONTH;
            default -> MessageStatService.Period.DAY;
        };
    }

    private static String periodName(MessageStatService.Period period) {
        return switch (period) {
            case DAY -> "今日";
            case WEEK -> "本周";
            case MONTH -> "本月";
        };
    }
}
