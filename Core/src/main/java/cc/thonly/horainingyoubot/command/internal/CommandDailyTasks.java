package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.data.task.DailyTaskView;
import cc.thonly.horainingyoubot.service.DailyTaskService;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 每日任务列表。
 *
 * <pre>
 * /每日任务
 * /领取
 * </pre>
 */
@Command
public class CommandDailyTasks implements CommandEntrypoint {

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    DailyTaskService dailyTaskService;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("每日任务")
                        .withAliasName("任务", "tasks")
                        .withDescription("查看每日任务进度并领取奖励")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> {
                            User user = this.userManager.getOrCreate(event);
                            DailyTaskView view = this.dailyTaskService.view(user);
                            StringBuilder sb = new StringBuilder("每日任务：\n");
                            for (DailyTask task : DailyTask.values()) {
                                sb.append("* ").append(task.displayName())
                                        .append(" (").append(Math.min(view.progress(task), task.target()))
                                        .append("/").append(task.target()).append(")")
                                        .append(" — 奖励 ").append(task.reward()).append(" 円 — ");
                                if (view.isClaimed(task)) {
                                    sb.append("已领取");
                                } else if (view.isComplete(task)) {
                                    sb.append("可领取");
                                } else {
                                    sb.append("未完成");
                                }
                                sb.append('\n');
                            }
                            sb.append("\n领取：/领取 或 /领取 <任务名>");
                            MsgTool.reply(bot, event, sb.toString());
                        })
        );
    }
}
