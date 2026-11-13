package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.service.DailyTaskService;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 领取每日任务奖励。
 *
 * <pre>
 * /领取
 * /领取 签到
 * </pre>
 */
@Command
public class CommandClaimTask implements CommandEntrypoint {

    @Autowired
    DailyTaskService dailyTaskService;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("领取")
                        .withAliasName("claim")
                        .withArguments("#{task}")
                        .withDescription("领取已完成的每日任务奖励")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> {
                            String input = args.getString("task");
                            if (input == null || input.isBlank()) {
                                this.claimAll(bot, event);
                                return;
                            }
                            DailyTask task = DailyTask.byKeyOrName(input);
                            if (task == null) {
                                MsgTool.reply(bot, event, "未知任务，发送 /每日任务 查看列表");
                                return;
                            }
                            this.replyResult(bot, event, task,
                                    this.dailyTaskService.claim(event, task));
                        })
        );
    }

    private void claimAll(Bot bot, AnyMessageEvent event) {
        int success = 0;
        int reward = 0;
        for (DailyTask task : DailyTask.values()) {
            if (this.dailyTaskService.claim(event, task) == DailyTaskService.ClaimResult.SUCCESS) {
                success++;
                reward += task.reward();
            }
        }
        if (success == 0) {
            MsgTool.reply(bot, event, "没有可领取的任务奖励，发送 /每日任务 查看进度");
        } else {
            MsgTool.reply(bot, event,
                    "已领取 %d 个任务奖励，共获得 %d 円".formatted(success, reward));
        }
    }

    private void replyResult(Bot bot, AnyMessageEvent event,
                             DailyTask task,
                             DailyTaskService.ClaimResult result) {
        switch (result) {
            case SUCCESS -> MsgTool.reply(bot, event,
                    "已领取「%s」奖励 %d 円".formatted(task.displayName(), task.reward()));
            case NOT_COMPLETE -> MsgTool.reply(bot, event, "任务尚未完成");
            case ALREADY_CLAIMED -> MsgTool.reply(bot, event, "该任务今天已经领取过了");
            case USER_NOT_FOUND -> MsgTool.reply(bot, event, "找不到用户数据");
        }
    }
}
