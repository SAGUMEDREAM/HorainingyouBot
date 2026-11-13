package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.PermissionLevel;
import cc.thonly.horainingyoubot.data.db.RecordLog;
import cc.thonly.horainingyoubot.service.RecordLogServiceImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 审计日志查看。
 *
 * <pre>
 * /审计       查看最近 10 条管理操作
 * /审计 30    查看最近 30 条
 * </pre>
 */
@Command
public class CommandAudit implements CommandEntrypoint {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss");

    @Autowired
    RecordLogServiceImpl recordLogService;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("审计")
                        .withAliasName("audit")
                        .withArguments("#{limit}")
                        .withDefaultArgument("limit", 10)
                        .withPermissionLevel(PermissionLevel.MODERATOR)
                        .withDescription("查看最近的管理操作审计日志")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> {
                            int limit = Math.max(1, Math.min(50, args.getInt("limit", 10)));
                            List<RecordLog> logs = this.recordLogService.getLatest("audit", limit);
                            if (logs.isEmpty()) {
                                MsgTool.reply(bot, event, "暂无审计记录");
                                return;
                            }
                            StringBuilder sb = new StringBuilder("最近 ")
                                    .append(logs.size()).append(" 条审计记录：\n");
                            for (RecordLog log : logs) {
                                sb.append(this.format(log)).append('\n');
                            }
                            MsgTool.reply(bot, event, sb.toString());
                        })
        );
    }

    private String format(RecordLog log) {
        try {
            JsonNode node = MAPPER.readTree(log.getInfo());
            return "%s  %s  操作者=%s  群=%s  %s".formatted(
                    log.getTime().format(TIME_FORMAT),
                    text(node, "action"),
                    text(node, "operator"),
                    text(node, "group"),
                    text(node, "detail"));
        } catch (Exception e) {
            return log.getTime().format(TIME_FORMAT) + "  " + log.getInfo();
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "-" : value.asText();
    }
}
