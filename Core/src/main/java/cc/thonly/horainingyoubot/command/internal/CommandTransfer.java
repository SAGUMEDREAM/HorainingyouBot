package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.service.AuditLogger;
import cc.thonly.horainingyoubot.service.DailyTaskService;
import cc.thonly.horainingyoubot.service.EconomyService;
import cc.thonly.horainingyoubot.util.MsgTool;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Optional;

/**
 * 转账。
 *
 * <pre>
 * /转账 @某人 100
 * /转账 123456789 100
 * </pre>
 */
@Command
public class CommandTransfer implements CommandEntrypoint {

    @Autowired
    EconomyService economyService;

    @Autowired
    AuditLogger auditLogger;

    @Autowired
    DailyTaskService dailyTaskService;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("转账")
                        .withAliasName("transfer", "give")
                        .withArguments("#{user} #{amount}")
                        .withDescription("向其他用户转账")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> {
                            Optional<User> targetOptional = args.getUser("user");
                            if (targetOptional.isEmpty()) {
                                MsgTool.reply(bot, event, "请 @ 收款人或直接输入 QQ 号");
                                return;
                            }
                            double amount = args.getDouble("amount", 0);
                            if (!Double.isFinite(amount) || amount <= 0) {
                                MsgTool.reply(bot, event, "转账金额必须大于 0");
                                return;
                            }

                            User target = targetOptional.get();
                            EconomyService.TransferResult result = this.economyService.transfer(
                                    event.getUserId(), target.getUserId(), amount);

                            switch (result) {
                                case SUCCESS -> {
                                    this.auditLogger.log("transfer", event,
                                            "to=" + target.getUserId() + ", amount=" + amount);
                                    this.dailyTaskService.increment(event, DailyTask.TRANSFER);
                                    String targetName = target.getUsername() == null
                                            || target.getUsername().isBlank()
                                            ? String.valueOf(target.getUserId())
                                            : target.getUsername();
                                    MsgTool.reply(bot, event,
                                            "已向 %s（%s）转账 %s 円\n当前余额：%s 円".formatted(
                                                    targetName,
                                                    target.getUserId(),
                                                    EconomyService.formatAmount(amount),
                                                    EconomyService.formatAmount(
                                                            this.economyService.balanceOf(event.getUserId()))));
                                }
                                case SELF -> MsgTool.reply(bot, event, "不能给自己转账");
                                case INSUFFICIENT -> MsgTool.reply(bot, event, "余额不足");
                                case USER_NOT_FOUND -> MsgTool.reply(bot, event, "收款人不存在");
                                case INVALID_AMOUNT -> MsgTool.reply(bot, event, "转账金额必须大于 0");
                            }
                        })
        );
    }
}
