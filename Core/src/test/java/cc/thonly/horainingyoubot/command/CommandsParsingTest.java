package cc.thonly.horainingyoubot.command;

import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.dto.event.message.GroupMessageEvent;
import com.mikuac.shiro.model.ArrayMsg;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 命令解析回归测试。
 *
 * <p>覆盖两个历史问题：</p>
 * <ul>
 *   <li>回复（引用）消息时首段是 reply，原实现要求首段必须是 text，导致命令失效；</li>
 *   <li>最后一个参数无法接收多词文本，/execute、/查歌 等命令只能拿到第一个词。</li>
 * </ul>
 */
class CommandsParsingTest {

    private Commands commands;

    @BeforeEach
    void setUp() {
        this.commands = new Commands();
        this.commands.registerCommand(CommandNode.createRoot("sign")
                .withAliasName("签到")
                .withArguments("#{text}")
                .withExecutor((bot, event, args) -> {
                }));
        this.commands.registerCommand(CommandNode.createRoot("exec")
                .withArguments("#{user} #{command}")
                .withExecutor((bot, event, args) -> {
                }));
    }

    @Test
    void parsesCommandWhenMessageStartsWithReply() {
        List<ArrayMsg> msgs = new ArrayList<>();
        msgs.add(replySegment());
        msgs.add(textSegment("/sign"));

        CommandSession session = this.commands.parseForCommand(null, event(msgs));

        assertNotNull(session, "引用回复时命令仍然应该被解析");
        assertEquals("sign", session.node().getName());
    }

    @Test
    void mergesSurplusTextIntoLastArgument() {
        CommandSession session = this.commands.parseForCommand(
                null, event(List.of(textSegment("/sign hello world"))));

        assertNotNull(session);
        assertEquals("hello world", session.arguments().getString("text"));
    }

    @Test
    void mergesSurplusTextIntoLastDeclaredArgument() {
        CommandSession session = this.commands.parseForCommand(
                null, event(List.of(textSegment("/exec 123 签到 参数"))));

        assertNotNull(session);
        assertEquals("123", session.arguments().getString("user"));
        assertEquals("签到 参数", session.arguments().getString("command"));
    }

    @Test
    void bindsNonTextSegmentAsPositionalArgument() {
        List<ArrayMsg> msgs = new ArrayList<>();
        msgs.add(textSegment("/sign"));
        msgs.add(ArrayMsgUtils.builder().at(123456L).build().getFirst());

        CommandSession session = this.commands.parseForCommand(null, event(msgs));

        assertNotNull(session);
        assertNotNull(session.arguments().getArrayMsg("text"));
    }

    @Test
    void ignoresMessagesWithoutKnownCommand() {
        GroupMessageEvent event = event(List.of(textSegment("hello world")));
        assertNull(this.commands.parseForCommand(null, event));
    }

    private static GroupMessageEvent event(List<ArrayMsg> msgs) {
        GroupMessageEvent event = new GroupMessageEvent();
        event.setArrayMsg(new ArrayList<>(msgs));
        event.setRawMessage("");
        event.setMessageId(1);
        event.setUserId(10001L);
        event.setGroupId(20002L);
        return event;
    }

    private static ArrayMsg textSegment(String text) {
        return ArrayMsgUtils.builder().text(text).build().getFirst();
    }

    private static ArrayMsg replySegment() {
        return ArrayMsgUtils.builder().reply(99).build().getFirst();
    }
}
