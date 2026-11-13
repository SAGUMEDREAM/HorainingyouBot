package cc.thonly.horainingyoubot.command;

import cc.thonly.horainingyoubot.plugin.ResourceOwners;
import cc.thonly.horainingyoubot.service.GroupManagerImpl;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.GroupMessageEvent;
import com.mikuac.shiro.enums.MsgTypeEnum;
import com.mikuac.shiro.model.ArrayMsg;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 命令注册与解析中心。
 *
 * <p>每个根命令都会记录「归属者」（{@code core} 或插件 id）。插件卸载时调用
 * {@link #unregisterOwner(String)} 即可把该插件注册的所有命令（含别名）一次性移除，
 * 不会残留半截命令树。</p>
 */
@SuppressWarnings("LombokGetterMayBeUsed")
@Slf4j
@Component
public class Commands {

    private final Map<String, CommandNode> root2Node = new ConcurrentHashMap<>();
    private final Map<String, String> root2Owner = new ConcurrentHashMap<>();
    /** 命令表版本号：注册 / 注销 / 清空时递增，供帮助图等缓存失效。 */
    private final AtomicLong version = new AtomicLong();
    /** 整体重载期间冻结命令解析，避免与 drops() 竞争。 */
    private volatile boolean frozen = false;

    @Autowired
    UserManagerImpl userManager;
    @Autowired
    GroupManagerImpl groupManager;

    // ------------------------------------------------------------------
    // 注册 / 注销
    // ------------------------------------------------------------------

    public void registerCommand(CommandNode node) {
        if (!node.isRoot()) {
            log.error("{} is not a root command node", node);
            return;
        }
        String owner = ResourceOwners.current();
        this.registerRoot(node, owner);
    }

    private void registerRoot(CommandNode node, String owner) {
        String name = node.getName();
        node.setOwner(owner);
        String previousOwner = this.root2Owner.get(name);
        if (previousOwner != null && !previousOwner.equals(owner) && this.root2Node.containsKey(name)) {
            log.warn("命令 /{} 已被 [{}] 注册，现被 [{}] 覆盖", name, previousOwner, owner);
        }
        this.root2Node.put(name, node);
        this.root2Owner.put(name, owner);
        for (String aliasName : node.getAliasNames()) {
            this.root2Node.put(aliasName, node);
            this.root2Owner.put(aliasName, owner);
        }
        this.version.incrementAndGet();
    }

    public void registerCommand(CommandEntrypoint entrypoint) {
        entrypoint.registerCommand(this);
    }

    /**
     * 注销某个归属者注册的全部命令。
     *
     * @return 被移除的根命令名数量（含别名）
     */
    public int unregisterOwner(String owner) {
        int removed = 0;
        for (Iterator<Map.Entry<String, String>> it = this.root2Owner.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, String> entry = it.next();
            if (Objects.equals(entry.getValue(), owner)) {
                this.root2Node.remove(entry.getKey());
                it.remove();
                removed++;
            }
        }
        if (removed > 0) {
            this.version.incrementAndGet();
        }
        return removed;
    }

    /** 注销单个根命令（含别名）。 */
    public boolean unregisterCommand(String rootName) {
        CommandNode node = this.root2Node.remove(rootName);
        if (node == null) {
            return false;
        }
        this.root2Owner.remove(rootName);
        for (String aliasName : node.getAliasNames()) {
            this.root2Node.remove(aliasName);
            this.root2Owner.remove(aliasName);
        }
        this.version.incrementAndGet();
        return true;
    }

    /** 该根命令的归属者；不存在时返回 {@code null}。 */
    @Nullable
    public String ownerOf(String rootName) {
        return this.root2Owner.get(rootName);
    }

    /** 统计某个归属者注册的根命令数量。 */
    public int countOwner(String owner) {
        int count = 0;
        for (String value : this.root2Owner.values()) {
            if (Objects.equals(value, owner)) {
                count++;
            }
        }
        return count;
    }

    /** 清空全部命令。 */
    public void drops() {
        this.root2Node.clear();
        this.root2Owner.clear();
        this.version.incrementAndGet();
    }

    /**
     * 给已注册的根命令追加元数据。
     *
     * <p>插件可以在完成注册后调用，一次配置功能开关与冷却，无需修改命令实现本身。</p>
     *
     * @param rootName        根命令名（主名，不含别名）
     * @param feature         群级功能 key，{@code null} 表示不限制
     * @param cooldownSeconds 冷却秒数，0 表示不限制
     * @return 命令不存在时返回 {@code false}
     */
    public boolean configureRoot(String rootName, @Nullable String feature, int cooldownSeconds) {
        CommandNode node = this.root2Node.get(rootName);
        if (node == null || !node.isRoot()) {
            return false;
        }
        node.withFeature(feature).withCooldown(cooldownSeconds);
        return true;
    }

    /** 命令表版本号，任何注册 / 注销都会变化。 */
    public long version() {
        return this.version.get();
    }

    /** 冻结命令解析（整体重载期间使用）。 */
    public void freeze() {
        this.frozen = true;
    }

    /** 解除冻结。 */
    public void unfreeze() {
        this.frozen = false;
    }

    public boolean isFrozen() {
        return this.frozen;
    }

    /** 返回不可变快照，按命令名排序。 */
    public Map<String, CommandNode> getRoot2NodeUnmodified() {
        return Collections.unmodifiableMap(this.sortedSnapshot());
    }

    /** 返回当前命令表（只读语义，请勿直接修改）。 */
    public Map<String, CommandNode> getRoot2Node() {
        return this.sortedSnapshot();
    }

    private Map<String, CommandNode> sortedSnapshot() {
        Map<String, CommandNode> sorted = new LinkedHashMap<>();
        this.root2Node.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> sorted.put(entry.getKey(), entry.getValue()));
        return sorted;
    }

    // ------------------------------------------------------------------
    // 解析
    // ------------------------------------------------------------------

    @Nullable
    public CommandSession parseForCommand(Bot bot, GroupMessageEvent event) {
        // 整体重载期间命令表可能正在重建，直接跳过，避免读到半截命令树
        if (this.frozen) {
            return null;
        }
        List<ArrayMsg> arrayMsgs = event.getArrayMsg();
        if (arrayMsgs == null || arrayMsgs.isEmpty()) {
            return null;
        }
        arrayMsgs = normalizeAtBotFirst(bot, arrayMsgs);
        // 修复：消息只有一个 @Bot 段时，剥离后会变成空列表，原实现直接 getFirst() 会抛异常
        if (arrayMsgs.isEmpty()) {
            return null;
        }

        // 修复：不再要求文本必须是第一个消息段。回复（reply）消息时首段是 reply，
        // 原实现会直接返回 null，导致「引用回复 + 命令」全部失效。
        // 另外跳过空白文本段，找到真正承载命令的那一段。
        int textIndex = -1;
        String fullText = null;
        for (int i = 0; i < arrayMsgs.size(); i++) {
            if (!isText(arrayMsgs.get(i))) {
                continue;
            }
            String text = getText(arrayMsgs.get(i));
            if (text != null && !text.isBlank()) {
                textIndex = i;
                fullText = text;
                break;
            }
        }
        if (textIndex < 0 || fullText == null) {
            return null;
        }

        List<String> tokens = splitTokens(fullText);
        if (tokens.isEmpty()) {
            return null;
        }

        int index = 0;

        String rootName = normalizeRoot(tokens.get(index));
        CommandNode current = this.root2Node.get(rootName);

        if (current == null) {
            return null;
        }

        index++;

        // 匹配子命令路径
        while (index < tokens.size()) {
            String token = tokens.get(index);
            CommandNode next = findChildByName(current, token);
            if (next == null) {
                break;
            }

            current = next;
            index++;
        }

        if (!current.hasExecutor()) {
            return null;
        }

        // ==============================
        // 构建参数消息流
        // ==============================

        List<ArrayMsg> argStream = new ArrayList<>();

        // ① 命令文本中剩余的 token 作为参数
        for (int i = index; i < tokens.size(); i++) {
            argStream.add(wrapText(tokens.get(i)));
        }

        // ② 其它消息段全部作为参数（reply / at / 图片等），排除命令所在的文本段
        for (int i = 0; i < arrayMsgs.size(); i++) {
            if (i != textIndex) {
                argStream.add(arrayMsgs.get(i));
            }
        }

        // ==============================
        // 参数绑定
        // ==============================

        Map<String, ArrayMsg> argMap = new LinkedHashMap<>();
        List<String> argNames = current.getArguments();

        // 修复：最后一个参数吸收多余文本，支持「/execute @用户 签到 参数」「/查歌 多词歌名」等
        int surplusStart = argNames.size() - 1;
        if (surplusStart >= 0 && argStream.size() > argNames.size()) {
            boolean surplusAllText = true;
            for (int i = surplusStart; i < argStream.size(); i++) {
                if (!isText(argStream.get(i))) {
                    surplusAllText = false;
                    break;
                }
            }
            if (surplusAllText) {
                StringBuilder merged = new StringBuilder();
                for (int i = surplusStart; i < argStream.size(); i++) {
                    if (!merged.isEmpty()) {
                        merged.append(' ');
                    }
                    merged.append(getText(argStream.get(i)));
                }
                List<ArrayMsg> compact = new ArrayList<>(argStream.subList(0, surplusStart));
                compact.add(wrapText(merged.toString()));
                argStream = compact;
            }
        }

        for (int i = 0; i < argNames.size(); i++) {
            if (i >= argStream.size()) {
                break;
            }
            argMap.put(argNames.get(i), argStream.get(i));
        }

        Map<String, Object> defaultArguments = current.getDefaultArguemnts();
        for (var mapEntry : defaultArguments.entrySet()) {
            String key = mapEntry.getKey();
            Object value = mapEntry.getValue();
            if (argNames.contains(key) && !argMap.containsKey(key)) {
                List<ArrayMsg> build = ArrayMsgUtils.builder()
                        .text(String.valueOf(value))
                        .build();
                if (!build.isEmpty()) {
                    argMap.put(key, build.getFirst());
                }
            }
        }

        return new CommandSession(current, new CommandArgs(this.userManager, this.groupManager, argMap), event.getRawMessage());
    }

    private List<ArrayMsg> normalizeAtBotFirst(Bot bot, List<ArrayMsg> arrayMsgs) {
        int size = arrayMsgs.size();
        if (size == 0) {
            return arrayMsgs;
        }
        ArrayMsg first = arrayMsgs.getFirst();
        if (Objects.equals(first.getType(), MsgTypeEnum.at)) {
            Long target = first.getLongData("qq");
            if (target != null && bot.getSelfId() == target) {
                return new ArrayList<>(arrayMsgs.subList(1, arrayMsgs.size()));
            }
        }
        return arrayMsgs;
    }

    private String normalizeRoot(String token) {
        if (token == null || token.isEmpty()) {
            return token;
        }

        char first = token.charAt(0);

        if (first == '/' || first == '.') {
            return token.substring(1);
        }

        return token;
    }

    private List<String> splitTokens(String input) {
        List<String> tokens = new ArrayList<>();
        if (input == null || input.isBlank()) {
            return tokens;
        }

        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        char quoteChar = 0;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            // 转义字符
            if (c == '\\' && i + 1 < input.length()) {
                char next = input.charAt(i + 1);
                switch (next) {
                    case 'n' -> current.append('\n');
                    case 't' -> current.append('\t');
                    case 'r' -> current.append('\r');
                    case '"' -> current.append('"');
                    case '\'' -> current.append('\'');
                    case '\\' -> current.append('\\');
                    default -> current.append(next);
                }
                i++;
                continue;
            }

            // 进入/退出引号
            if (c == '"' || c == '\'') {
                if (!inQuotes) {
                    inQuotes = true;
                    quoteChar = c;
                    continue;
                } else if (quoteChar == c) {
                    inQuotes = false;
                    continue;
                }
            }

            // 空白分隔（仅在非引号内）
            if (Character.isWhitespace(c) && !inQuotes) {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
                continue;
            }

            current.append(c);
        }

        if (!current.isEmpty()) {
            tokens.add(current.toString());
        }

        return tokens;
    }

    private CommandNode findChildByName(CommandNode node, String name) {
        for (CommandNode child : node.getChildren()) {
            if (child.getName().equals(name) || child.getAliasNames().contains(name)) {
                return child;
            }
        }
        return null;
    }

    private ArrayMsg wrapText(String text) {
        ArrayMsg arrayMsg = new ArrayMsg();
        arrayMsg.setType(MsgTypeEnum.text);
        HashMap<String, String> map = new HashMap<>();
        map.put("text", text);
        arrayMsg.setData(map);
        return arrayMsg;
    }

    private static String getText(ArrayMsg msg) {
        if (!isText(msg)) {
            return "";
        }
        JsonNode data = msg.getData();
        if (data == null) {
            return "";
        }
        JsonNode text = data.get("text");
        return text != null && text.isString() ? text.stringValue() : "";
    }

    private static boolean isText(ArrayMsg msg) {
        return Objects.equals(MsgTypeEnum.text, msg.getType());
    }
}
