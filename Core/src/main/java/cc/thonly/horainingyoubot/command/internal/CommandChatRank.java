package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.browser.MarkdownImageFactory;
import cc.thonly.horainingyoubot.browser.MarkdownScene;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.service.DailyTaskService;
import cc.thonly.horainingyoubot.service.MessageStatService;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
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
@Slf4j
@Command
public class CommandChatRank implements CommandEntrypoint {

    @Autowired
    MessageStatService messageStatService;

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    DailyTaskService dailyTaskService;

    @Autowired
    MarkdownImageFactory markdownImageFactory;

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
                            this.reply(bot, event, title, entries, sb.toString().trim());

                            this.userManager.updateOrCreateAndGet(event, user -> {
                                this.dailyTaskService.incrementLocked(user, DailyTask.RANK);
                                return user;
                            });
                        })
        );
    }

    private void reply(Bot bot, AnyMessageEvent event, String title,
                       List<MessageStatService.RankEntry> entries, String fallback) {
        try {
            List<String> markdown = new ArrayList<>();
            markdown.add("## " + title);
            markdown.add("");
            markdown.add("| 排名 | QQ | 发言 |");
            markdown.add("|---|---|---:|");
            int rank = 1;
            for (MessageStatService.RankEntry entry : entries) {
                markdown.add("| " + rank++ + " | " + entry.userId() + " | " + entry.count() + " 条 |");
            }
            byte[] image = this.markdownImageFactory.render(MarkdownScene.RANK.apply(markdown)).get();
            MsgTool.reply(bot, event, ArrayMsgUtils.builder().img(image).build());
        } catch (Exception e) {
            log.warn("发言排行图片生成失败，回退文本", e);
            MsgTool.reply(bot, event, fallback);
        }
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
