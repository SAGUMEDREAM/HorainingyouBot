package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.PermissionLevel;
import cc.thonly.horainingyoubot.plugin.PluginContainer;
import cc.thonly.horainingyoubot.plugin.PluginManager;
import cc.thonly.horainingyoubot.service.AuditLogger;
import cc.thonly.horainingyoubot.util.MsgTool;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

/**
 * 插件管理命令。
 *
 * <pre>
 * /plugin                     查看插件列表
 * /plugin list                查看插件列表
 * /plugin info &lt;id&gt;           查看插件详情
 * /plugin enable &lt;id&gt;         启用插件
 * /plugin disable &lt;id&gt;        停用插件（命令与监听立即失效，实例保留）
 * /plugin reload &lt;id&gt;         重新加载插件
 * /plugin unload &lt;id&gt;         卸载插件（保留 jar，可再次启用）
 * /plugin install [jar]       扫描并安装 plugins/ 下的插件
 * /plugin uninstall &lt;id&gt;      卸载并删除插件 jar
 * </pre>
 */
@Command
public class CommandPlugins implements CommandEntrypoint {

    @Autowired
    PluginManager pluginManager;

    @Autowired
    AuditLogger auditLogger;

    @Override
    public void registerCommand(Commands commands) {
        CommandNode root = CommandNode.createRoot("plugin")
                .withAliasName("plugins")
                .withExecutor((bot, event, args) -> MsgTool.reply(bot, event, this.renderList()));

        root.addNode("list")
                .withExecutor((bot, event, args) -> MsgTool.reply(bot, event, this.renderList()))
                .up();

        root.addNode("info")
                .withArguments("#{id}")
                .withExecutor((bot, event, args) -> {
                    String id = args.getString("id");
                    if (id == null) {
                        MsgTool.reply(bot, event, "用法：/plugin info <id>");
                        return;
                    }
                    PluginContainer container = this.pluginManager.get(id);
                    if (container == null) {
                        MsgTool.reply(bot, event, "找不到插件：" + id);
                        return;
                    }
                    MsgTool.reply(bot, event, this.renderInfo(container));
                })
                .up();

        root.addNode("enable")
                .withPermissionLevel(PermissionLevel.MODERATOR)
                .withArguments("#{id}")
                .withExecutor((bot, event, args) -> {
                    String id = args.getString("id");
                    if (id == null) {
                        MsgTool.reply(bot, event, "用法：/plugin enable <id>");
                        return;
                    }
                    if (this.pluginManager.get(id) == null) {
                        MsgTool.reply(bot, event, "找不到插件：" + id);
                        return;
                    }
                    boolean ok = this.pluginManager.enable(id);
                    this.auditLogger.log("plugin-enable", event, "id=" + id + ", ok=" + ok);
                    MsgTool.reply(bot, event, ok ? "已启用插件 " + id : "启用失败：" + id);
                })
                .up();

        root.addNode("disable")
                .withPermissionLevel(PermissionLevel.MODERATOR)
                .withArguments("#{id}")
                .withExecutor((bot, event, args) -> {
                    String id = args.getString("id");
                    if (id == null) {
                        MsgTool.reply(bot, event, "用法：/plugin disable <id>");
                        return;
                    }
                    if (this.pluginManager.get(id) == null) {
                        MsgTool.reply(bot, event, "找不到插件：" + id);
                        return;
                    }
                    boolean ok = this.pluginManager.disable(id);
                    this.auditLogger.log("plugin-disable", event, "id=" + id + ", ok=" + ok);
                    MsgTool.reply(bot, event, ok ? "已停用插件 " + id : "停用失败：" + id);
                })
                .up();

        root.addNode("reload")
                .withPermissionLevel(PermissionLevel.MODERATOR)
                .withArguments("#{id}")
                .withExecutor((bot, event, args) -> {
                    String id = args.getString("id");
                    if (id == null) {
                        MsgTool.reply(bot, event, "用法：/plugin reload <id>");
                        return;
                    }
                    if (this.pluginManager.get(id) == null) {
                        MsgTool.reply(bot, event, "找不到插件：" + id);
                        return;
                    }
                    boolean ok = this.pluginManager.reload(id);
                    this.auditLogger.log("plugin-reload", event, "id=" + id + ", ok=" + ok);
                    MsgTool.reply(bot, event, ok ? "已重载插件 " + id : "重载失败：" + id);
                })
                .up();

        root.addNode("unload")
                .withPermissionLevel(PermissionLevel.MODERATOR)
                .withArguments("#{id}")
                .withExecutor((bot, event, args) -> {
                    String id = args.getString("id");
                    if (id == null) {
                        MsgTool.reply(bot, event, "用法：/plugin unload <id>");
                        return;
                    }
                    boolean ok = this.pluginManager.unload(id);
                    this.auditLogger.log("plugin-unload", event, "id=" + id + ", ok=" + ok);
                    MsgTool.reply(bot, event, ok ? "已卸载插件 " + id : "找不到插件：" + id);
                })
                .up();

        root.addNode("install")
                .withPermissionLevel(PermissionLevel.ADMIN)
                .withArguments("#{jar}")
                .withExecutor((bot, event, args) -> {
                    String jar = args.getString("jar");
                    if (jar == null || jar.isBlank()) {
                        List<String> installed = this.pluginManager.installPending();
                        this.auditLogger.log("plugin-install", event, "installed=" + installed);
                        if (installed.isEmpty()) {
                            MsgTool.reply(bot, event, "没有需要安装的插件。请把 jar 放入 plugins/ 目录后重试。");
                        } else {
                            MsgTool.reply(bot, event, "已安装插件：" + String.join(", ", installed));
                        }
                        return;
                    }
                    boolean ok = this.pluginManager.install(jar.trim());
                    this.auditLogger.log("plugin-install", event, "jar=" + jar + ", ok=" + ok);
                    MsgTool.reply(bot, event, ok ? "已安装插件 " + jar : "安装失败：" + jar);
                })
                .up();

        root.addNode("uninstall")
                .withPermissionLevel(PermissionLevel.ADMIN)
                .withArguments("#{id}")
                .withExecutor((bot, event, args) -> {
                    String id = args.getString("id");
                    if (id == null) {
                        MsgTool.reply(bot, event, "用法：/plugin uninstall <id>");
                        return;
                    }
                    PluginContainer container = this.pluginManager.get(id);
                    if (container == null) {
                        MsgTool.reply(bot, event, "找不到插件：" + id);
                        return;
                    }
                    boolean ok = this.pluginManager.uninstall(id);
                    this.auditLogger.log("plugin-uninstall", event, "id=" + id + ", ok=" + ok);
                    MsgTool.reply(bot, event, ok ? "已卸载并移除插件 " + id : "移除失败：" + id);
                })
                .up();

        commands.registerCommand(root);
    }

    private String renderList() {
        List<PluginContainer> containers = this.pluginManager.list();
        StringBuilder sb = new StringBuilder();
        sb.append("插件列表（").append(containers.size()).append(" 个，启用 ")
                .append(this.pluginManager.countEnabled()).append(" 个）\n");
        int index = 0;
        for (PluginContainer container : containers) {
            sb.append(++index).append(". ")
                    .append(container.id())
                    .append(" v").append(container.descriptor().version())
                    .append(" [").append(container.state().displayName()).append("]");
            if (container.origin() == PluginContainer.Origin.EXTERNAL) {
                sb.append(" (外部)");
            }
            if (!container.error().isBlank()) {
                sb.append(" ! ").append(container.error());
            }
            sb.append('\n');
        }
        sb.append("\n用法：/plugin info|enable|disable|reload|unload|install|uninstall");
        return sb.toString();
    }

    private String renderInfo(PluginContainer container) {
        StringBuilder sb = new StringBuilder();
        sb.append("插件：").append(container.descriptor().name()).append('\n');
        sb.append("ID：").append(container.id()).append('\n');
        sb.append("版本：").append(container.descriptor().version()).append('\n');
        sb.append("状态：").append(container.state().displayName()).append('\n');
        sb.append("来源：").append(container.origin() == PluginContainer.Origin.BUILTIN ? "内置" : "外部 jar").append('\n');
        if (!container.descriptor().description().isBlank()) {
            sb.append("描述：").append(container.descriptor().description()).append('\n');
        }
        if (!container.descriptor().authors().isEmpty()) {
            sb.append("作者：").append(String.join(", ", container.descriptor().authors())).append('\n');
        }
        if (!container.descriptor().depends().isEmpty()) {
            sb.append("依赖：").append(String.join(", ", container.descriptor().depends())).append('\n');
        }
        sb.append("命令：").append(this.pluginManager.commandCount(container.id())).append(" 条\n");
        sb.append("监听：").append(this.pluginManager.listenerCount(container.id())).append(" 个\n");
        if (container.jarPath() != null) {
            sb.append("文件：").append(container.jarPath().getFileName()).append('\n');
        }
        if (!container.error().isBlank()) {
            sb.append("错误：").append(container.error()).append('\n');
        }
        return sb.toString();
    }
}
