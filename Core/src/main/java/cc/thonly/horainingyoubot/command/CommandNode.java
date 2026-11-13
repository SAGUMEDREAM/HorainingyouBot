package cc.thonly.horainingyoubot.command;

import cc.thonly.horainingyoubot.data.PermissionLevel;
import cc.thonly.horainingyoubot.data.db.Group;
import cc.thonly.horainingyoubot.data.db.User;
import com.mikuac.shiro.core.Bot;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@SuppressWarnings("ALL")
public final class CommandNode {
    private static final Pattern ARG_PATTERN = Pattern.compile("#\\{([^}]+)}");
    private final String name;
    private final boolean root;
    private CommandExecutor executor;
    private CommandNode prevNode;
    private int permissionLevel = -1;
    private int length = -1;
    /** 未声明的条件默认为空操作，权限判定才不会被「默认拒绝」误伤。 */
    private ContextPredicate predicate = ContextPredicate.NONE;
    private int cooldownSeconds = 0;
    /** 所属的群级功能开关 key；为空表示不受群开关限制。 */
    private String feature = null;
    private String description = "";
    private boolean eulaNoCheck = false;
    private String owner = cc.thonly.horainingyoubot.plugin.ResourceOwners.CORE;
    private final List<CommandNode> subNodes = new ArrayList<>();
    private final List<String> arguemnts = new ArrayList<>();
    private final List<String> aliasNames = new ArrayList<>();
    private Map<String, Object> defaultArguemnts = new LinkedHashMap<>();

    private CommandNode(String name) {
        this.name = name;
        this.root = false;
    }

    private CommandNode(String name, boolean root) {
        this.name = name;
        this.root = root;
    }

    public CommandNode addNode(String name) {
        CommandNode node = new CommandNode(name, false);
        node.prevNode = this;
        // 子命令继承父节点的归属者 / 功能开关 / 冷却，插件停用和限流才能覆盖子命令
        node.owner = this.owner;
        node.feature = this.feature;
        node.cooldownSeconds = this.cooldownSeconds;
        // 修复：原实现只打印警告仍然添加，导致同名子命令重复注册
        if (this.hasChild(name)) {
            log.warn("重复的子命令 /{}，已忽略后一次注册", name);
            return node;
        }
        this.subNodes.add(node);
        return node;
    }

    private boolean hasChild(String name) {
        for (CommandNode n : this.subNodes) {
            if (n.name.equals(name)) {
                return true;
            }
        }
        return false;
    }

    public CommandNode addNode(String name, CommandExecutor executor) {
        return addNode(name).withExecutor(executor);
    }

    public CommandNode addNode(String name, Consumer<CommandNode> function) {
        CommandNode node = addNode(name);
        function.accept(node);
        return this;
    }

    public CommandNode addNode(String name, CommandExecutor executor, Consumer<CommandNode> function) {
        CommandNode node = addNode(name);
        node.withExecutor(executor);
        function.accept(node);
        return this;
    }

    public CommandNode up() {
        return this.prevNode == null ? this : this.prevNode;
    }

    public void assertNotRepeat(CommandNode node) {
        for (CommandNode n : this.subNodes) {
            if (n.name.equals(node.name)) {
                log.warn("Duplicate command: {}", node.name);
                return;
            }
        }
    }

    public CommandNode withAliasName(String name) {
//        var prev = this.prevNode == null ? this : this.prevNode;
//        prev.aliasNames.add(name);
        this.aliasNames.add(name);
        return this;
    }

    public CommandNode withAliasName(String... names) {
        for (String s : names) {
            this.withAliasName(s);
        }
        return this;
    }

    public CommandNode withArgumentName(String argumentName) {
        this.arguemnts.add(argumentName);
        return this;
    }

    public CommandNode withArguments(String arguments) {
        this.arguemnts.clear();

        if (arguments == null || arguments.isBlank()) {
            return this;
        }

        Matcher matcher = ARG_PATTERN.matcher(arguments);

        while (matcher.find()) {
            this.arguemnts.add(matcher.group(1));
        }

        return this;
    }

    public CommandNode bypassEulaCheck() {
        this.eulaNoCheck = true;
        return this;
    }

    public CommandNode withDefaultArgument(String arguments, Object defaultValue) {
        this.defaultArguemnts.put(arguments, defaultValue);
        return this;
    }

    public CommandNode withPermissionLevel(int level) {
        this.permissionLevel = level;
        return this;
    }

    public CommandNode withPermissionLevel(PermissionLevel level) {
        this.permissionLevel = level.level();
        return this;
    }

    /** 同一用户两次执行之间的最小间隔（秒），0 表示不限制。子命令一并继承。 */
    public CommandNode withCooldown(int seconds) {
        this.cooldownSeconds = Math.max(0, seconds);
        for (CommandNode child : this.subNodes) {
            child.withCooldown(this.cooldownSeconds);
        }
        return this;
    }

    /** 绑定群级功能开关；关闭后该群无法使用此命令。子命令一并继承。 */
    public CommandNode withFeature(String feature) {
        this.feature = (feature == null || feature.isBlank()) ? null : feature;
        for (CommandNode child : this.subNodes) {
            child.withFeature(this.feature);
        }
        return this;
    }

    /** 命令的一句话说明，用于帮助系统。 */
    public CommandNode withDescription(String description) {
        this.description = description == null ? "" : description;
        return this;
    }

    public CommandNode withPredicate(ContextPredicate predicate) {
        this.predicate = predicate;
        return this;
    }

    public CommandNode withExecutor(CommandExecutor executor) {
        this.executor = executor;
        return this;
    }

    public Map<String, Object> getDefaultArguemnts() {
        return this.defaultArguemnts;
    }

    public CommandExecutor getExecutor() {
        return this.executor;
    }

    public List<String> iterator() {
        CommandNode root = this;
        while (root.prevNode != null && !root.isRoot()) {
            root = root.prevNode;
        }

        List<String> result = new ArrayList<>();
        this.buildPaths(root, root.getName(), result);
        return result;
    }

    private void buildPaths(CommandNode node, String path, List<String> result) {
//        if (node.hasExecutor()) {
        StringBuilder cmd = new StringBuilder(path);

        if (!node.arguemnts.isEmpty()) {
            for (String arg : node.arguemnts) {
                cmd.append(" #{").append(arg).append("}");
            }
        }

        result.add(cmd.toString());
//        }

        // 遍历子节点
        for (CommandNode child : node.subNodes) {
            this.buildPaths(child, path + " " + child.name, result);
        }
    }

    public int length() {
        if (this.length != -1) {
            return this.length;
        }

        int len = 0;
        CommandNode node = this;

        while (node != null && !node.root) {
            len++;
            node = node.prevNode;
        }

        this.length = len;
        return len;
    }

    public boolean hasPermissionLevel(User user) {
        return user != null
                && user.getPermissionLevel() != null
                && user.getPermissionLevel() >= this.permissionLevel;
    }

    /**
     * 统一的权限判定。
     *
     * <p>显式声明的权限等级与上下文条件<b>必须同时满足</b>；两者都没声明时默认放行。
     * 原实现是「满足其一即可」，导致只声明 predicate 的管理命令对所有人开放。</p>
     */
    public boolean isPermitted(Bot bot, User user, Group group) {
        if (this.permissionLevel >= 0 && !this.hasPermissionLevel(user)) {
            return false;
        }
        return this.predicate.test(bot, user, group);
    }

    public boolean hasExecutor() {
        return this.executor != null;
    }

    public boolean isRoot() {
        return this.root;
    }

    public boolean isEulaNoCheck() {
        return this.eulaNoCheck;
    }

    public String getName() {
        return this.name;
    }

    public List<String> getAliasNames() {
        return this.aliasNames;
    }

    public CommandNode setPrevNode(CommandNode prevNode) {
        if (this.root) return this;
        this.prevNode = prevNode;
        return this;
    }

    public List<String> getArguments() {
        return List.copyOf(this.arguemnts);
    }

    public List<CommandNode> getChildren() {
        return List.copyOf(this.subNodes);
    }

    public int getCooldownSeconds() {
        return this.cooldownSeconds;
    }

    @Nullable
    public String getFeature() {
        return this.feature;
    }

    public String getDescription() {
        return this.description;
    }

    public int getPermissionLevel() {
        return this.permissionLevel;
    }

    /** 是否声明了上下文条件（例如群管理员）。 */
    public boolean hasPredicate() {
        return this.predicate != ContextPredicate.NONE;
    }

    /** 从根命令到当前节点的完整路径，例如 {@code kick member}。 */
    public String path() {
        List<String> parts = new ArrayList<>();
        CommandNode node = this;
        while (node != null) {
            parts.add(node.name);
            node = node.prevNode;
        }
        Collections.reverse(parts);
        return String.join(" ", parts);
    }

    public CommandNode getPrevNode() {
        return this.prevNode;
    }

    public ContextPredicate getPredicate() {
        return this.predicate;
    }

    /** 该命令的归属者（{@code core} 或插件 id）。 */
    public String getOwner() {
        return this.owner;
    }

    public CommandNode setOwner(String owner) {
        this.owner = owner == null ? cc.thonly.horainingyoubot.plugin.ResourceOwners.CORE : owner;
        for (CommandNode child : this.subNodes) {
            child.setOwner(this.owner);
        }
        return this;
    }

    public static CommandNode createRoot(String name) {
        return new CommandNode(name, true);
    }

    public static CommandNode createNode(String name) {
        return new CommandNode(name, false);
    }

}
