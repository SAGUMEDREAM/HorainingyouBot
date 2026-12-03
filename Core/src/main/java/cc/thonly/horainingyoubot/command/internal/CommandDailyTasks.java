package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.browser.MarkdownImageFactory;
import cc.thonly.horainingyoubot.browser.MarkdownScene;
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
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;

/**
 * 每日任务列表。
 *
 * <pre>
 * /每日任务
 * /领取
 * </pre>
 */
@Slf4j
@Command
public class CommandDailyTasks implements CommandEntrypoint {

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    DailyTaskService dailyTaskService;

    @Autowired
    MarkdownImageFactory markdownImageFactory;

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
                            this.reply(bot, event, view);
                        })
        );
    }

    private void reply(Bot bot, AnyMessageEvent event, DailyTaskView view) {
        String fallback = this.text(view);
        try {
            List<String> markdown = new ArrayList<>();
            markdown.add("## 每日任务");
            markdown.add("");
            markdown.add("| 任务 | 进度 | 奖励 | 状态 |");
            markdown.add("|---|---|---:|---|");
            int completed = 0;
            for (DailyTask task : DailyTask.values()) {
                boolean complete = view.isComplete(task);
                if (complete) {
                    completed++;
                }
                markdown.add("| " + task.displayName()
                        + " | " + Math.min(view.progress(task), task.target()) + "/" + task.target()
                        + " | " + task.reward() + " 円"
                        + " | " + (view.isClaimed(task) ? "已领取" : complete ? "可领取" : "未完成")
                        + " |");
            }
            markdown.add("");
            markdown.add("> 已完成 " + completed + "/" + DailyTask.values().length
                    + "　领取：/领取 或 /领取 <任务名>");
            byte[] image = this.markdownImageFactory.render(MarkdownScene.TASK.apply(markdown)).get();
            MsgTool.reply(bot, event, ArrayMsgUtils.builder().img(image).build());
        } catch (Exception e) {
            log.warn("每日任务图片生成失败，回退文本", e);
            MsgTool.reply(bot, event, fallback);
        }
    }

    private String text(DailyTaskView view) {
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
        return sb.toString();
    }
}
