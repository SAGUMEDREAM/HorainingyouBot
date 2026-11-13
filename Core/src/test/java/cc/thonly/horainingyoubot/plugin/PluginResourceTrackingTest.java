package cc.thonly.horainingyoubot.plugin;

import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.event.internal.EventBusFactory;
import cc.thonly.horainingyoubot.event.internal.EventKey;
import cc.thonly.horainingyoubot.event.internal.EventPriority;
import cc.thonly.horainingyoubot.event.internal.EventResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证插件资源归属追踪：插件注册的命令 / 事件监听能否被精确回收。
 *
 * <p>这是「插件可以自由卸载」的核心保证——如果这里的归属记录出错，
 * 卸载插件后命令仍会被解析、监听仍会被触发，形成难以排查的幽灵行为。</p>
 */
class PluginResourceTrackingTest {

    /** 测试专用事件类型。 */
    static final class PingEvent {
        int hits = 0;
    }

    private Commands commands;

    @BeforeEach
    void setUp() {
        this.commands = new Commands();
        EventBusFactory.clear();
    }

    @AfterEach
    void tearDown() {
        this.commands.drops();
        EventBusFactory.clear();
        ResourceOwners.pop();
    }

    @Test
    @DisplayName("插件注册的命令归属到插件，卸载后彻底消失")
    void commandsAreOwnedAndRemoved() {
        ResourceOwners.runAs("demo_plugin", () -> {
            this.commands.registerCommand(CommandNode.createRoot("hello")
                    .withAliasName("hi")
                    .withExecutor((bot, event, args) -> {
                    }));
            this.commands.registerCommand(CommandNode.createRoot("bye")
                    .withExecutor((bot, event, args) -> {
                    }));
        });

        assertNotNull(this.commands.getRoot2NodeUnmodified().get("hello"));
        assertNotNull(this.commands.getRoot2NodeUnmodified().get("hi"));
        assertEquals("demo_plugin", this.commands.ownerOf("hello"));
        assertEquals(3, this.commands.countOwner("demo_plugin"), "hello + 别名 hi + bye");

        int removed = this.commands.unregisterOwner("demo_plugin");

        assertEquals(3, removed);
        assertNull(this.commands.getRoot2NodeUnmodified().get("hello"));
        assertNull(this.commands.getRoot2NodeUnmodified().get("hi"));
        assertNull(this.commands.getRoot2NodeUnmodified().get("bye"));
        assertEquals(0, this.commands.countOwner("demo_plugin"));
    }

    @Test
    @DisplayName("核心命令不受插件卸载影响")
    void coreCommandsSurvive() {
        this.commands.registerCommand(CommandNode.createRoot("core_cmd")
                .withExecutor((bot, event, args) -> {
                }));

        ResourceOwners.runAs("demo_plugin", () ->
                this.commands.registerCommand(CommandNode.createRoot("plugin_cmd")
                        .withExecutor((bot, event, args) -> {
                        })));

        this.commands.unregisterOwner("demo_plugin");

        assertNotNull(this.commands.getRoot2NodeUnmodified().get("core_cmd"));
        assertNull(this.commands.getRoot2NodeUnmodified().get("plugin_cmd"));
    }

    @Test
    @DisplayName("插件注册的事件监听可被整体回收")
    void listenersAreOwnedAndRemoved() {
        EventKey<PingEvent> key = EventBusFactory.key(PingEvent.class);

        ResourceOwners.runAs("demo_plugin", () -> {
            key.register(EventPriority.NORMAL, event -> {
                event.hits++;
                return EventResult.PASS;
            });
            key.register(EventPriority.HIGH, event -> {
                event.hits++;
                return EventResult.PASS;
            });
        });

        PingEvent first = new PingEvent();
        key.post(first);
        assertEquals(2, first.hits, "两个监听器都应被触发");

        assertEquals(2, EventBusFactory.countOwner("demo_plugin"));

        int removed = EventBusFactory.unregisterOwner("demo_plugin");
        assertEquals(2, removed);

        PingEvent second = new PingEvent();
        key.post(second);
        assertEquals(0, second.hits, "卸载后监听器不应再被触发");
    }

    @Test
    @DisplayName("事件优先级：HIGHEST 先于 LOWEST 执行")
    void priorityOrderIsRespected() {
        EventKey<PingEvent> key = EventBusFactory.key(PingEvent.class);
        StringBuilder order = new StringBuilder();

        ResourceOwners.runAs("demo_plugin", () -> {
            key.register(EventPriority.LOWEST, event -> {
                order.append("L");
                return EventResult.PASS;
            });
            key.register(EventPriority.HIGHEST, event -> {
                order.append("H");
                return EventResult.PASS;
            });
        });

        key.post(new PingEvent());

        assertEquals("HL", order.toString());
    }

    @Test
    @DisplayName("描述符校验：非法 id 与过高 API 版本应被拒绝")
    void descriptorValidation() {
        assertNotNull(PluginDescriptor.minimal("Bad Id", "x.Main").validate(), "含空格的 id 应非法");
        assertNull(PluginDescriptor.minimal("good_id", "x.Main").validate());
        assertNotNull(new PluginDescriptor("good_id", "n", "1.0.0", "x.Main",
                "", null, null, PluginDescriptor.CURRENT_API_VERSION + 1).validate(),
                "超出当前 API 版本应被拒绝");
    }

    @Test
    @DisplayName("重复子命令不会被重复添加")
    void duplicateChildIsIgnored() {
        CommandNode root = CommandNode.createRoot("root");
        root.addNode("child");
        root.addNode("child");

        assertEquals(1, root.getChildren().size());
    }

    @Test
    @DisplayName("归属门禁：非 ENABLED 插件的资源应被判定为不活跃")
    void ownerGateReflectsState() {
        PluginManager manager = new PluginManager();
        // 未注册的插件 id 不活跃，核心永远活跃
        assertTrue(manager.isActiveOwner(ResourceOwners.CORE));
        assertTrue(manager.isActiveOwner(null));
        assertFalse(manager.isActiveOwner("not_registered"));
    }
}
