package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.browser.MarkdownImage;
import cc.thonly.horainingyoubot.browser.MarkdownImageFactory;
import cc.thonly.horainingyoubot.browser.MarkdownScene;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.feature.GroupFeature;
import cc.thonly.horainingyoubot.plugin.PluginContainer;
import cc.thonly.horainingyoubot.plugin.PluginManager;
import cc.thonly.horainingyoubot.plugin.ResourceOwners;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 帮助菜单。
 *
 * <p>从命令树实时生成，不再依赖外部 help.md：</p>
 * <ul>
 *   <li>{@code /help}                按分类列出命令；</li>
 *   <li>{@code /help all}            列出全部命令用法；</li>
 *   <li>{@code /help <命令>}         查看命令的用法、别名、权限、冷却、功能开关；</li>
 *   <li>{@code /help <分类>}         查看某个分类；</li>
 *   <li>{@code /help 图片}           生成图片版（Chromium 不可用时自动回退文本）。</li>
 * </ul>
 */
@Slf4j
@Command
public class CommandHelp implements CommandEntrypoint {

    private static final int MAX_TEXT_LENGTH = 3500;
    private static final List<String> CATEGORY_ORDER = List.of(
            "内置与管理", "基础功能", "东方 Project", "maimai", "音MAD 助手", "宣发与情报"
    );

    @Autowired
    Commands commands;

    @Autowired
    MarkdownImageFactory markdownImageFactory;

    @Autowired
    PluginManager pluginManager;

    byte[] helpImage;
    long helpImageVersion = -1;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("help")
                        .withAliasName("帮助")
                        .withArguments("#{command}")
                        .withDescription("查看帮助菜单")
                        .withCooldown(2)
                        .withExecutor((bot, event, args) -> {
                            String query = args.getString("command");
                            if (query == null || query.isBlank()) {
                                this.replyText(bot, event, this.buildOverview());
                                return;
                            }

                            String value = query.trim();
                            if (value.equalsIgnoreCase("all") || value.equals("全部")) {
                                this.replyText(bot, event, this.buildAll());
                                return;
                            }
                            if (value.equalsIgnoreCase("image")
                                    || value.equalsIgnoreCase("png")
                                    || value.equals("图片")) {
                                this.sendOverviewImage(bot, event);
                                return;
                            }

                            Map<String, List<CommandNode>> categories = this.groupByCategory();
                            List<CommandNode> category = this.findCategory(categories, value);
                            if (category != null) {
                                this.replyText(bot, event, this.buildCategory(this.categoryNameOf(value, categories), category));
                                return;
                            }

                            CommandNode node = this.resolveNode(value);
                            if (node == null) {
                                MsgTool.reply(bot, event, "找不到命令或分类：" + value);
                                return;
                            }
                            this.replyText(bot, event, this.buildDetail(node));
                        })
        );
    }

    // ------------------------------------------------------------------
    // 内容构建
    // ------------------------------------------------------------------

    private String buildOverview() {
        Map<String, List<CommandNode>> categories = this.groupByCategory();
        StringBuilder sb = new StringBuilder("蓬莱人形Bot 帮助\n\n");
        for (Map.Entry<String, List<CommandNode>> entry : categories.entrySet()) {
            sb.append("【").append(entry.getKey()).append("】")
                    .append(entry.getValue().size()).append(" 个命令\n");
            List<String> names = new ArrayList<>();
            for (CommandNode node : entry.getValue()) {
                names.add("/" + node.getName());
            }
            sb.append(String.join("  ", names)).append("\n\n");
        }
        sb.append("用法：\n")
                .append("* /help <命令>：查看用法、别名、权限、冷却\n")
                .append("* /help <分类>：查看分类下的全部命令\n")
                .append("* /help all：列出全部命令用法\n")
                .append("* /help 图片：生成图片版\n")
                .append("* /群功能：开关本群的抽老婆、点歌、宣发等功能");
        return sb.toString();
    }

    private String buildAll() {
        Map<String, List<CommandNode>> categories = this.groupByCategory();
        StringBuilder sb = new StringBuilder("全部命令\n");
        for (Map.Entry<String, List<CommandNode>> entry : categories.entrySet()) {
            sb.append("\n【").append(entry.getKey()).append("】\n");
            for (CommandNode node : entry.getValue()) {
                List<String> paths = new ArrayList<>();
                this.buildPaths(node, "", paths);
                for (String path : paths) {
                    sb.append("* /").append(path).append('\n');
                }
            }
        }
        return sb.toString();
    }

    private String buildCategory(String category, List<CommandNode> nodes) {
        StringBuilder sb = new StringBuilder(category).append('\n');
        for (CommandNode node : nodes) {
            List<String> paths = new ArrayList<>();
            this.buildPaths(node, "", paths);
            for (String path : paths) {
                sb.append("* /").append(path).append('\n');
            }
        }
        sb.append("\n使用 /help <命令> 查看详情");
        return sb.toString();
    }

    private String buildDetail(CommandNode node) {
        StringBuilder sb = new StringBuilder();
        sb.append("命令：/").append(node.path()).append('\n');
        sb.append("分类：").append(this.categoryOf(node.getOwner())).append('\n');
        if (!node.getDescription().isBlank()) {
            sb.append("说明：").append(node.getDescription()).append('\n');
        }
        sb.append("权限：").append(this.permissionText(node)).append('\n');
        sb.append("冷却：").append(node.getCooldownSeconds() > 0
                ? node.getCooldownSeconds() + " 秒"
                : "无").append('\n');

        String feature = node.getFeature() != null
                ? node.getFeature()
                : GroupFeature.defaultForOwner(node.getOwner());
        sb.append("群功能：").append(feature == null
                ? "不受限"
                : GroupFeature.displayNameOf(feature) + "（" + feature + "）").append('\n');

        if (!node.getAliasNames().isEmpty()) {
            sb.append("别名：").append(String.join("、", node.getAliasNames())).append('\n');
        }

        List<String> paths = new ArrayList<>();
        this.buildPaths(node, "", paths);
        sb.append("用法：\n");
        for (String path : paths) {
            sb.append("* /").append(path).append('\n');
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // 分类 / 查找
    // ------------------------------------------------------------------

    private Map<String, List<CommandNode>> groupByCategory() {
        Map<String, List<CommandNode>> categories = new LinkedHashMap<>();
        Set<CommandNode> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for (CommandNode node : this.commands.getRoot2NodeUnmodified().values()) {
            if (!visited.add(node)) {
                continue;
            }
            String category = this.categoryOf(node.getOwner());
            categories.computeIfAbsent(category, key -> new ArrayList<>()).add(node);
        }

        List<String> orderedKeys = new ArrayList<>(categories.keySet());
        orderedKeys.sort((a, b) -> {
            int indexA = CATEGORY_ORDER.indexOf(a);
            int indexB = CATEGORY_ORDER.indexOf(b);
            if (indexA >= 0 || indexB >= 0) {
                return Integer.compare(indexA < 0 ? Integer.MAX_VALUE : indexA,
                        indexB < 0 ? Integer.MAX_VALUE : indexB);
            }
            return a.compareTo(b);
        });
        Map<String, List<CommandNode>> ordered = new LinkedHashMap<>();
        for (String key : orderedKeys) {
            ordered.put(key, categories.get(key));
        }
        return ordered;
    }

    private String categoryOf(String owner) {
        if (owner == null || ResourceOwners.CORE.equals(owner)) {
            return "内置与管理";
        }
        PluginContainer container = this.pluginManager.get(owner);
        if (container == null) {
            return owner;
        }
        String name = container.descriptor().name();
        return name == null || name.isBlank() ? owner : name;
    }

    private List<CommandNode> findCategory(Map<String, List<CommandNode>> categories, String query) {
        for (Map.Entry<String, List<CommandNode>> entry : categories.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(query) || entry.getKey().contains(query)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private String categoryNameOf(String query, Map<String, List<CommandNode>> categories) {
        for (String key : categories.keySet()) {
            if (key.equalsIgnoreCase(query) || key.contains(query)) {
                return key;
            }
        }
        return query;
    }

    private CommandNode resolveNode(String query) {
        String cleaned = query.startsWith("/") ? query.substring(1) : query;
        String[] parts = cleaned.split("\\s+");
        if (parts.length == 0) {
            return null;
        }
        CommandNode current = this.commands.getRoot2NodeUnmodified().get(parts[0]);
        if (current == null) {
            current = this.findRootIgnoreCase(parts[0]);
        }
        if (current == null) {
            return null;
        }
        for (int i = 1; i < parts.length; i++) {
            String token = parts[i];
            CommandNode next = null;
            for (CommandNode child : current.getChildren()) {
                if (child.getName().equalsIgnoreCase(token)
                        || child.getAliasNames().stream().anyMatch(alias -> alias.equalsIgnoreCase(token))) {
                    next = child;
                    break;
                }
            }
            if (next == null) {
                break;
            }
            current = next;
        }
        return current;
    }

    private CommandNode findRootIgnoreCase(String name) {
        for (CommandNode node : this.commands.getRoot2NodeUnmodified().values()) {
            if (node.getName().equalsIgnoreCase(name)
                    || node.getAliasNames().stream().anyMatch(alias -> alias.equalsIgnoreCase(name))) {
                return node;
            }
        }
        return null;
    }

    private String permissionText(CommandNode node) {
        if (node.getPermissionLevel() >= 0) {
            return "权限等级 " + node.getPermissionLevel() + " 及以上";
        }
        if (node.hasPredicate()) {
            return "群管理员 / 全局管理员";
        }
        return "所有人";
    }

    // ------------------------------------------------------------------
    // 输出
    // ------------------------------------------------------------------

    private void replyText(Bot bot, AnyMessageEvent event, String text) {
        if (text.length() > MAX_TEXT_LENGTH) {
            text = text.substring(0, MAX_TEXT_LENGTH)
                    + "\n……（内容过长已截断，请使用 /help <命令> 查看详情）";
        }
        MsgTool.reply(bot, event, text);
    }

    private void sendOverviewImage(Bot bot, AnyMessageEvent event) {
        try {
            if (this.helpImage == null || this.helpImageVersion != this.commands.version()) {
                MarkdownImage image = this.markdownImageFactory.render(
                        MarkdownScene.HELP.apply(this.buildOverviewMarkdown()));
                this.helpImage = image.get();
                this.helpImageVersion = this.commands.version();
            }
            MsgTool.reply(bot, event, ArrayMsgUtils.builder().img(this.helpImage).build());
        } catch (Exception e) {
            log.warn("帮助图片生成失败，回退为文本", e);
            this.replyText(bot, event, this.buildOverview());
        }
    }

    private String buildOverviewMarkdown() {
        Map<String, List<CommandNode>> categories = this.groupByCategory();
        StringBuilder sb = new StringBuilder("# 蓬莱人形Bot 帮助\n\n");
        for (Map.Entry<String, List<CommandNode>> entry : categories.entrySet()) {
            sb.append("### ").append(entry.getKey())
                    .append("（").append(entry.getValue().size()).append("）\n\n");
            for (CommandNode node : entry.getValue()) {
                sb.append("* /").append(node.getName());
                if (!node.getAliasNames().isEmpty()) {
                    sb.append("（别名：").append(String.join("、", node.getAliasNames())).append("）");
                }
                sb.append('\n');
            }
            sb.append('\n');
        }
        sb.append("> /help <命令> 查看详情，/群功能 开关群功能");
        return sb.toString();
    }

    private void buildPaths(CommandNode node, String prefix, List<String> result) {
        String currentPath = prefix.isEmpty()
                ? node.getName()
                : prefix + " " + node.getName();

        StringBuilder fullPath = new StringBuilder(currentPath);
        for (String arg : node.getArguments()) {
            fullPath.append(" #{").append(arg).append("}");
        }
        result.add(fullPath.toString().trim());

        for (CommandNode child : node.getChildren()) {
            this.buildPaths(child, currentPath, result);
        }
    }
}
