package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.browser.MarkdownImageFactory;
import cc.thonly.horainingyoubot.browser.MarkdownScene;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import cc.thonly.horainingyoubot.service.EconomyService;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 个人经济流水。
 *
 * <pre>
 * /我的流水
 * /我的流水 20
 * </pre>
 */
@Slf4j
@Command
public class CommandEconomyHistory implements CommandEntrypoint {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    @Autowired
    EconomyService economyService;

    @Autowired
    MarkdownImageFactory markdownImageFactory;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("我的流水")
                        .withAliasName("流水", "transactions")
                        .withArguments("#{limit}")
                        .withDefaultArgument("limit", 10)
                        .withDescription("查看最近的经济流水")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> {
                            int limit = Math.max(1, Math.min(30, args.getInt("limit", 10)));
                            List<EconomyTransaction> history = this.economyService.history(
                                    event.getUserId(), limit);
                            if (history.isEmpty()) {
                                MsgTool.reply(bot, event, "暂无经济流水");
                                return;
                            }
                            StringBuilder sb = new StringBuilder("最近 ")
                                    .append(history.size()).append(" 条流水：\n");
                            for (EconomyTransaction transaction : history) {
                                sb.append(transaction.getCreatedAt().format(TIME_FORMAT))
                                        .append("  ")
                                        .append(typeLabel(transaction.getType()))
                                        .append("  ")
                                        .append(transaction.getAmount() >= 0 ? "+" : "")
                                        .append(EconomyService.formatAmount(transaction.getAmount()))
                                        .append(" 円  余额 ")
                                        .append(EconomyService.formatAmount(transaction.getBalanceAfter()))
                                        .append(" 円");
                                if (transaction.getDetail() != null && !transaction.getDetail().isBlank()) {
                                    sb.append("  ").append(transaction.getDetail());
                                }
                                sb.append('\n');
                            }
                            this.reply(bot, event, history, sb.toString());
                        })
        );
    }

    private void reply(Bot bot, AnyMessageEvent event,
                       List<EconomyTransaction> history, String fallback) {
        try {
            List<String> markdown = new ArrayList<>();
            markdown.add("## 最近 " + history.size() + " 条流水");
            markdown.add("");
            markdown.add("| 时间 | 类型 | 变动 | 余额 | 备注 |");
            markdown.add("|---|---|---:|---:|---|");
            for (EconomyTransaction transaction : history) {
                String detail = transaction.getDetail() == null ? "" : transaction.getDetail().trim();
                markdown.add("| " + transaction.getCreatedAt().format(TIME_FORMAT)
                        + " | " + typeLabel(transaction.getType())
                        + " | " + (transaction.getAmount() >= 0 ? "+" : "")
                        + EconomyService.formatAmount(transaction.getAmount()) + " 円"
                        + " | " + EconomyService.formatAmount(transaction.getBalanceAfter()) + " 円"
                        + " | " + escapeCell(detail) + " |");
            }
            byte[] image = this.markdownImageFactory.render(MarkdownScene.STATUS.apply(markdown)).get();
            MsgTool.reply(bot, event, ArrayMsgUtils.builder().img(image).build());
        } catch (Exception e) {
            log.warn("经济流水图片生成失败，回退文本", e);
            MsgTool.reply(bot, event, fallback);
        }
    }

    private static String escapeCell(String text) {
        return text == null ? "" : text.replace("|", "\\|");
    }

    private static String typeLabel(String type) {
        if (type == null) {
            return "未知";
        }
        return switch (type) {
            case EconomyTransaction.TYPE_SIGN -> "签到";
            case EconomyTransaction.TYPE_WORSHIP -> "参拜";
            case EconomyTransaction.TYPE_TRANSFER_OUT -> "转出";
            case EconomyTransaction.TYPE_TRANSFER_IN -> "转入";
            case EconomyTransaction.TYPE_SHOP -> "商店";
            case EconomyTransaction.TYPE_TASK -> "任务";
            case EconomyTransaction.TYPE_WIFE_DUPLICATE -> "重复老婆";
            case EconomyTransaction.TYPE_JRRP -> "御神签";
            case EconomyTransaction.TYPE_FAITH_LEVEL -> "信仰升级";
            case EconomyTransaction.TYPE_FAITH_STREAK -> "连续参拜";
            case EconomyTransaction.TYPE_ADMIN -> "管理调整";
            default -> type;
        };
    }
}
