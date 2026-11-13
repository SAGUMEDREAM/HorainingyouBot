package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.*;
import cc.thonly.horainingyoubot.data.PermissionLevel;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.repository.UserRepository;
import cc.thonly.horainingyoubot.service.AuditLogger;
import cc.thonly.horainingyoubot.service.MessageHandlerImpl;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.dto.event.message.GroupMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Optional;

@Slf4j
@Command
public class CommandExecute implements CommandEntrypoint {

    @Autowired
    Commands commands;

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    UserRepository userRepository;

    @Autowired
    MessageHandlerImpl messageHandler;

    @Autowired
    AuditLogger auditLogger;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("execute")
                        .withPermissionLevel(PermissionLevel.ADMIN)
                        .withArguments("#{user} #{command}")
                        .withExecutor((bot, event, args) -> {
                            Optional<User> userOptional = args.getUser("user");
                            if (userOptional.isEmpty()) {
                                return;
                            } else {
                                String command = args.getString("command");
                                if (command == null) {
                                    return;
                                }
                                User user = userOptional.get();
                                GroupMessageEvent.GroupMessageEventBuilder<?, ?> temp = event.toBuilder();
                                // 修复：原实现直接修改 event 自带的 sender 对象，会污染真实事件，
                                // 导致后续逻辑读到被替换的 userId。这里构造一个独立的 sender。
                                GroupMessageEvent.GroupSender originSender = event.getSender();
                                GroupMessageEvent.GroupSender sender = new GroupMessageEvent.GroupSender();
                                if (originSender != null) {
                                    sender.setNickname(originSender.getNickname());
                                    sender.setCard(originSender.getCard());
                                    sender.setRole(originSender.getRole());
                                    sender.setLevel(originSender.getLevel());
                                    sender.setTitle(originSender.getTitle());
                                }
                                sender.setUserId(user.getUserId());
                                temp.userId(user.getUserId());
                                temp.message(command);
                                temp.arrayMsg(ArrayMsgUtils.builder().text(command).build());
                                temp.sender(sender);
                                temp.messageId(event.getMessageId());
                                GroupMessageEvent fakeEvent = temp.build();
                                this.auditLogger.log("execute", event,
                                        "target=" + user.getUserId() + ", command=" + command);
                                this.messageHandler.acceptFake(bot, user, fakeEvent);
                            }
                        })
                        .up()
        );
    }
}
