package cc.thonly.horainingyoubot.core;

import cc.thonly.horainingyoubot.Constants;
import cc.thonly.horainingyoubot.event.*;
import cc.thonly.horainingyoubot.event.internal.EventResult;
import cc.thonly.horainingyoubot.event.internal.EventBusFactory;
import cc.thonly.horainingyoubot.event.internal.EventKey;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import com.mikuac.shiro.dto.event.message.GroupMessageEvent;
import com.mikuac.shiro.enums.MsgTypeEnum;
import com.mikuac.shiro.model.ArrayMsg;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Objects;

@Component("botCoreEvent")
public class EveryEvents {
    public static final EventKey<ReceiveAnyEvent> RECEIVE_ANY = EventBusFactory.key(ReceiveAnyEvent.class);
    public static final EventKey<ReceiveAnyReplyEvent> RECEIVE_ANY_REPLY = EventBusFactory.key(ReceiveAnyReplyEvent.class);
    public static final EventKey<AtBotEvent> AT_BOT = EventBusFactory.key(AtBotEvent.class);
    public static final EventKey<PokeEvent> POKE = EventBusFactory.key(PokeEvent.class);
    public static final EventKey<ReceiveFriendAddRequestEvent> FRIEND_ADD_REQUEST = EventBusFactory.key(ReceiveFriendAddRequestEvent.class);
    public static final EventKey<ReceiveGroupAddRequestEvent> GROUP_ADD_REQUEST = EventBusFactory.key(ReceiveGroupAddRequestEvent.class);
    public static final EventKey<ReceiveGroupAddRequestEvent> GROUP_INVITE_REQUEST = EventBusFactory.key(ReceiveGroupAddRequestEvent.class);;
    public static final EventKey<GroupMemberJoinEvent> GROUP_MEMBER_JOIN = EventBusFactory.key(GroupMemberJoinEvent.class);
    public static final EventKey<GroupMemberExitEvent> GROUP_MEMBER_EXIT = EventBusFactory.key(GroupMemberExitEvent.class);
    public static final EventKey<GroupAdminEvent> GROUP_ADMIN_NOTICE = EventBusFactory.key(GroupAdminEvent.class);

    public void handleBus(Bot bot, AnyMessageEvent event) {
        List<ArrayMsg> arrayMsg = event.getArrayMsg();
        if (arrayMsg != null && !arrayMsg.isEmpty()) {
            ArrayMsg first = arrayMsg.getFirst();
            if (Objects.equals(first.getType(), MsgTypeEnum.at)) {
                JsonNode data = first.getData();
                JsonNode qqNode = data == null ? null : data.get("qq");
                if (qqNode != null && Objects.equals(qqNode.asString(), Constants.CACHED_SELF_ID)) {
                    EventResult result = AT_BOT.post(new AtBotEvent(bot, event));
                    if (result.is(EventResult.BLOCKING)) {
                        return;
                    }
                }
            }
            if (Objects.equals(first.getType(), MsgTypeEnum.reply)) {
                // 修复：消息 id 可能超出 int 范围，原实现 Integer.parseInt 会抛 NumberFormatException
                Long messageId = parseMessageId(first);
                if (messageId != null) {
                    Long senderId = event.getSender() == null ? null : event.getSender().getUserId();
                    // 高频事件异步派发，避免监听器里的网络 / 图片处理阻塞消息线程
                    RECEIVE_ANY_REPLY.postAsync(new ReceiveAnyReplyEvent(bot, event, messageId, senderId));
                }
            }
        }
        RECEIVE_ANY.postAsync(new ReceiveAnyEvent(bot, event));
    }

    @Nullable
    private static Long parseMessageId(ArrayMsg msg) {
        JsonNode data = msg.getData();
        JsonNode idNode = data == null ? null : data.get("id");
        if (idNode == null) {
            return null;
        }
        try {
            return Long.parseLong(idNode.asString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
