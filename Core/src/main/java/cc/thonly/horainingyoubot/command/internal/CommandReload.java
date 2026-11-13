package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.*;
import cc.thonly.horainingyoubot.StartupRunner;
import cc.thonly.horainingyoubot.data.PermissionLevel;
import cc.thonly.horainingyoubot.service.AuditLogger;
import cc.thonly.horainingyoubot.util.MsgTool;
import org.springframework.beans.factory.annotation.Autowired;

@Command
public class CommandReload implements CommandEntrypoint {
    @Autowired
    StartupRunner runner;

    @Autowired
    AuditLogger auditLogger;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("reload-all")
                        // 整体重载会重建命令表与插件，权限提升到 OWNER
                        .withPermissionLevel(PermissionLevel.OWNER)
                        .withExecutor((bot, event, args) -> {
                            long start = System.currentTimeMillis();
                            this.runner.run();
                            long end = System.currentTimeMillis();
                            long elapsed = end - start;
                            this.auditLogger.log("reload-all", event, "elapsed=" + elapsed + "ms");
                            MsgTool.reply(bot, event, "重载成功，一共花费+ %s ms".formatted(elapsed));
                        })
        );
    }
}
