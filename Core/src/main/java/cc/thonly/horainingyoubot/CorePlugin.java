package cc.thonly.horainingyoubot;

import cc.thonly.horainingyoubot.core.EveryEvents;
import cc.thonly.horainingyoubot.data.CommandResult;
import cc.thonly.horainingyoubot.data.PermissionLevel;
import cc.thonly.horainingyoubot.data.db.Group;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.event.*;
import cc.thonly.horainingyoubot.repository.GroupRepository;
import cc.thonly.horainingyoubot.repository.UserRepository;
import cc.thonly.horainingyoubot.service.DailyTaskService;
import cc.thonly.horainingyoubot.service.GroupManagerImpl;
import cc.thonly.horainingyoubot.service.MessageFilterImpl;
import cc.thonly.horainingyoubot.service.MessageHandlerImpl;
import cc.thonly.horainingyoubot.service.MessageStatService;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.DeferTask;
import cc.thonly.horainingyoubot.util.LinkedMessage;
import cc.thonly.horainingyoubot.util.TimeUtils;
import com.mikuac.shiro.annotation.common.Shiro;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.core.BotPlugin;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import com.mikuac.shiro.dto.event.notice.GroupAdminNoticeEvent;
import com.mikuac.shiro.dto.event.notice.GroupDecreaseNoticeEvent;
import com.mikuac.shiro.dto.event.notice.GroupIncreaseNoticeEvent;
import com.mikuac.shiro.dto.event.notice.PokeNoticeEvent;
import com.mikuac.shiro.dto.event.request.FriendAddRequestEvent;
import com.mikuac.shiro.dto.event.request.GroupAddRequestEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Shiro
@Component
@Slf4j
public class CorePlugin extends BotPlugin {
    public static ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);
    public static int START_ID = 0;

    public static void onLoad() {
        scheduler.scheduleAtFixedRate(() -> {
            DeferTask.tick(START_ID);
        }, 0, 1, TimeUnit.SECONDS);
    }

    @Autowired
    UserRepository userRepository;

    @Autowired
    GroupRepository groupRepository;

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    GroupManagerImpl groupManager;

    @Autowired
    MessageHandlerImpl handler;

    @Autowired
    EveryEvents everyEvents;

    @Autowired
    MessageFilterImpl messageFilter;

    @Autowired
    MessageStatService messageStatService;

    @Autowired
    DailyTaskService dailyTaskService;

    @Autowired
    cc.thonly.horainingyoubot.config.BotProperties botProperties;

    /** 今日已完成「群内发言」任务的用户，避免每条消息都写库。 */
    private final java.util.Set<Long> speakTaskDone = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private volatile java.time.LocalDate speakTaskDate = cc.thonly.horainingyoubot.util.TimeUtils.today();

    @Override
    public int onGroupPokeNotice(Bot bot, PokeNoticeEvent event) {
        User user = this.userManager.getOrCreate(event);
        if (user.isBanned()) {
            return MESSAGE_BLOCK;
        }
        EveryEvents.POKE.post(new PokeEvent(bot, event));
        return super.onGroupPokeNotice(bot, event);
    }

    @Override
    public int onPrivatePokeNotice(Bot bot, PokeNoticeEvent event) {
        User user = this.userManager.getOrCreate(event);
        if (user.isBanned()) {
            return MESSAGE_BLOCK;
        }
        EveryEvents.POKE.post(new PokeEvent(bot, event));
        return super.onPrivatePokeNotice(bot, event);
    }

    @Override
    public int onFriendAddRequest(Bot bot, FriendAddRequestEvent event) {
        User user = this.userManager.getOrCreate(event);
        if (user.isBanned()) {
            return MESSAGE_BLOCK;
        }
        EveryEvents.FRIEND_ADD_REQUEST.post(new ReceiveFriendAddRequestEvent(bot, event));
        return super.onFriendAddRequest(bot, event);
    }

    @Override
    public int onGroupAddRequest(Bot bot, GroupAddRequestEvent event) {
        User user = this.userManager.getOrCreate(event);
        if (user.isBanned()) {
            return MESSAGE_BLOCK;
        }
        String subType = event.getSubType();
        if ("add".equalsIgnoreCase(subType)) {
            EveryEvents.GROUP_ADD_REQUEST.post(new ReceiveGroupAddRequestEvent(bot, event));
        }
        if ("invite".equalsIgnoreCase(subType)) {
            EveryEvents.GROUP_INVITE_REQUEST.post(new ReceiveGroupAddRequestEvent(bot, event));
        }
        return super.onGroupAddRequest(bot, event);
    }

    @Override
    public int onGroupAdminNotice(Bot bot, GroupAdminNoticeEvent event) {
        User user = this.userManager.getOrCreate(bot, event.getUserId());
        if (user.isBanned()) {
            return MESSAGE_BLOCK;
        }
        EveryEvents.GROUP_ADMIN_NOTICE.post(new GroupAdminEvent(bot, event));
        return super.onGroupAdminNotice(bot, event);
    }

    @Override
    public int onGroupIncreaseNotice(Bot bot, GroupIncreaseNoticeEvent event) {
        User user = this.userManager.getOrCreate(bot, event.getUserId());
        if (user.isBanned()) {
            return MESSAGE_BLOCK;
        }
        EveryEvents.GROUP_MEMBER_JOIN.post(new GroupMemberJoinEvent(bot, event));
        return super.onGroupIncreaseNotice(bot, event);
    }

    @Override
    public int onGroupDecreaseNotice(Bot bot, GroupDecreaseNoticeEvent event) {
        User user = this.userManager.getOrCreate(bot, event.getUserId());
        if (user.isBanned()) {
            return MESSAGE_BLOCK;
        }
        EveryEvents.GROUP_MEMBER_EXIT.post(new GroupMemberExitEvent(bot, event));
        return super.onGroupDecreaseNotice(bot, event);
    }

    @Override
    public int onAnyMessage(Bot bot, AnyMessageEvent event) {
        if (Constants.DEV_MODE && !isDevUser(bot, event)) {
            return MESSAGE_BLOCK;
        }
//        System.out.println("==");
//        System.out.println(event.getArrayMsg());
//        System.out.println(event.getRawMessage());

        User user = this.userManager.getOrCreate(event);
        Group group = null;
        boolean groupEvent = event.getGroupId() != null;
        if (groupEvent) {
            group = this.groupManager.getOrCreate(event);
//            System.out.println(group);
            if (group.isBanned() && !user.hasPermissionLevel(PermissionLevel.MODERATOR)) {
                return MESSAGE_BLOCK;
            }
            if (event.getUserId() != bot.getSelfId()) {
                this.messageStatService.record(event.getGroupId(), event.getUserId());
                this.recordSpeakTask(event);
            }
        }
        if (user.isBanned()) {
            return MESSAGE_BLOCK;
        }
        if (event.getUserId() != bot.getSelfId()) {
//            bot.sendMsg(
//                    event,
//                    ArrayMsgUtils.builder().img("https://i1.hdslb.com/bfs/archive/632983c8aa3feeb11c8b0db8c4fb378e71875400.jpg").build(),
//                    false
//            );
        }
        if (!this.messageFilter.isAllowContent(event.getMessage())) {
            return MESSAGE_BLOCK;
        }
//        System.out.println(111);
        LinkedMessage.onMessage(event);
        CommandResult result = this.handler.accept(bot, user, group, event);
        if (Objects.equals(result, CommandResult.NO_PERMISSION)) {
            bot.sendMsg(event, ArrayMsgUtils.builder().reply(event.getMessageId()).text("您没有执行此命令的权限").build(), true);
        }
        if (!Objects.equals(result, CommandResult.SUCCESS)) {
            this.everyEvents.handleBus(bot, event);
        }
        if (!user.hasAcceptedEula()) {
            return MESSAGE_BLOCK;
        }

//        if (event.getMessage().contains("./开启链式测试")) {
//
//            bot.sendMsg(event, "已启动，请连续输入 5 次", false);
//
//            LinkedMessage.start(bot, event, ctx -> {
//
//                for (int i = 0; i < 5; i++) {
//                    try {
//                        AnyMessageEvent next = ctx.waitNext(5);
//
//                        bot.sendMsg(next,
//                                "第 %d 次，你输入了: %s".formatted(i + 1, next.getMessage()),
//                                false);
//
//                    } catch (Exception e) {
//                        e.printStackTrace();
//                        bot.sendMsg(ctx.getOrigin(),
//                                "等待超时，流程结束",
//                                false);
//                        break;
//                    }
//                }
//
//            }, (b, e) -> {
//                bot.sendMsg(event, "链式流程异常终止", false);
//            });
//        }
        return MESSAGE_IGNORE;
    }

    private void recordSpeakTask(AnyMessageEvent event) {
        java.time.LocalDate today = TimeUtils.today();
        if (!today.equals(this.speakTaskDate)) {
            this.speakTaskDate = today;
            this.speakTaskDone.clear();
        }
        if (this.speakTaskDone.contains(event.getUserId())) {
            return;
        }
        int progress = this.dailyTaskService.increment(event, DailyTask.SPEAK);
        if (progress >= DailyTask.SPEAK.target()) {
            this.speakTaskDone.add(event.getUserId());
        }
    }

    private boolean isDevUser(Bot bot, AnyMessageEvent event) {
        // 修复：原先硬编码了两个 QQ 号，改为读取配置中的 owner，便于部署时修改
        long userId = event.getUserId();
        if (userId == bot.getSelfId()) {
            return true;
        }
        Long ownerId = this.botProperties == null ? null : this.botProperties.getOwnerId();
        return ownerId != null && ownerId != -1L && userId == ownerId;
    }
}
