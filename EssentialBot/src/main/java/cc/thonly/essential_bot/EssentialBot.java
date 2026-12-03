package cc.thonly.essential_bot;

import cc.thonly.essential_bot.command.*;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.essential_bot.command.CommandInfo;
import cc.thonly.horainingyoubot.config.BotProperties;
import cc.thonly.horainingyoubot.core.EveryEvents;
import cc.thonly.horainingyoubot.plugin.BotPlugin;
import cc.thonly.horainingyoubot.plugin.PluginContext;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.feature.GroupFeature;
import cc.thonly.horainingyoubot.event.internal.EventResult;
import cc.thonly.horainingyoubot.service.DataManagerImpl;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import cc.thonly.horainingyoubot.data.TextListCategory;
import cc.thonly.horainingyoubot.service.LegacyTextListMigrator;
import cc.thonly.horainingyoubot.service.TextListService;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.action.common.ActionData;
import com.mikuac.shiro.dto.action.response.MsgResp;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import com.mikuac.shiro.dto.event.notice.PokeNoticeEvent;
import com.mikuac.shiro.dto.event.request.GroupAddRequestEvent;
import com.mikuac.shiro.enums.MsgTypeEnum;
import com.mikuac.shiro.model.ArrayMsg;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
public class EssentialBot implements BotPlugin {
    /** 插件上下文，由框架注入；用它提交的定时任务会在插件卸载时自动取消。 */
    private PluginContext context;

    @Autowired
    Commands commands;

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    DataManagerImpl dataManager;

    @Autowired
    BotProperties properties;

    @Autowired
    CommandIdiom commandIdiom;

    @Autowired
    TextListService textListService;

    @Autowired
    LegacyTextListMigrator legacyTextListMigrator;

    // 旧版 txt 仅用于首次启动迁移，迁移后会被改名为 *.migrated
    final Path legacyRequestBlackListPath = Path.of("./data/request_blacklist_keyword.txt");

    @Override
    public void onLoad(PluginContext context) {
        this.context = context;
        this.legacyTextListMigrator.migrate(this.legacyRequestBlackListPath,
                TextListCategory.REQUEST_BLACKLIST_KEYWORD);
        this.registerCommands(context);
        this.registerEvents();
    }

    
    public void registerEvents() {
        this.context.listen(EveryEvents.RECEIVE_ANY, listener -> {
            Bot bot = listener.getBot();
            AnyMessageEvent event = listener.getEvent();
            if (Objects.equals(event.getUserId(), event.getSelfId())) {
                return EventResult.PASS;
            }
            this.commandIdiom.handleMessage(bot, event);
            return EventResult.PASS;
        });
        EveryEvents.GROUP_INVITE_REQUEST.register(listener -> {
            Bot bot = listener.getBot();
            GroupAddRequestEvent event = listener.getEvent();
            Long userId = event.getUserId();
            Long groupId = event.getGroupId();
            String flag = event.getFlag();
            User user = this.userManager.getOrCreate(bot, userId);
            Long botGroupId = this.properties.getBotGroupId();
            if (botGroupId == -1L) {
                return EventResult.PASS;
            }
            String result = ("用户@%s(%s)试图邀请Bot加入至QQ群%s\n会话ID：%s\n类型：%s\n同意：/group accept %s %s\n拒绝：/group reject %s %s")
                    .formatted(user.getUsername(), userId, groupId,
                            flag,
                            event.getSubType(),
                            flag,
                            event.getSubType(),
                            flag,
                            event.getSubType()
                    );
            bot.sendGroupMsg(botGroupId, result, false);
            return EventResult.PASS;
        });
        EveryEvents.GROUP_ADD_REQUEST.register(listener -> {
            Bot bot = listener.getBot();
            GroupAddRequestEvent event = listener.getEvent();
            String comment = event.getComment();
            if (comment == null) {
                return EventResult.PASS;
            }
            comment = comment.trim();
            boolean contains = false;
            for (String line : this.textListService.values(TextListCategory.REQUEST_BLACKLIST_KEYWORD)) {
                line = line.trim();
                if (line.isEmpty() || comment.isEmpty()) {
                    continue;
                }
                if (comment.contains(line) || line.contains(comment)) {
                    contains = true;
                    break;
                }
            }
            if (contains) {
                bot.setGroupAddRequest(event.getFlag(), event.getSubType(), false, "自动处理");
                return EventResult.PASS;
            }
            return EventResult.PASS;
        });
        EveryEvents.AT_BOT.register(listener -> {
            Bot bot = listener.getBot();
            AnyMessageEvent event = listener.getEvent();
            List<ArrayMsg> arrayMsgs = event.getArrayMsg();
            String cqcode = MsgTool.toListCQ(arrayMsgs);
            if (cqcode.contains("在吗") || cqcode.contains("在吗?") || cqcode.contains("在?")) {
                MsgTool.reply(bot, event, "Bot在");
                return EventResult.PASS;
            } else {
                return EventResult.PASS;
            }
        });
        AtomicBoolean pokeLock = new AtomicBoolean(false);
        EveryEvents.POKE.register(listener -> {
            Bot bot = listener.getBot();
            PokeNoticeEvent event = listener.getEvent();
            if (Objects.equals(event.getUserId(), bot.getSelfId())) {
                return EventResult.PASS;
            }
            if (!Objects.equals(event.getTargetId(), bot.getSelfId())) {
                return EventResult.PASS;
            }
            if (pokeLock.get()) {
                return EventResult.PASS;
            }
            if (event.getGroupId() == null) {
                bot.sendPrivateMsg(event.getUserId(), "喂!(#`O′) 戳我干什么!!", false);
            } else {
                bot.sendGroupMsg(event.getGroupId(), "喂!(#`O′) 戳我干什么!!", false);
            }
            pokeLock.set(true);
            this.context.schedule(() -> pokeLock.set(false), 30, TimeUnit.SECONDS);
            return EventResult.PASS;
        });
        EveryEvents.RECEIVE_ANY_REPLY.register(listener -> {
            Bot bot = listener.getBot();
            AnyMessageEvent event = listener.getEvent();
            List<ArrayMsg> arrayMsg = event.getArrayMsg();
            if (arrayMsg == null || arrayMsg.isEmpty()) {
                return EventResult.PASS;
            }
            ArrayMsg first = arrayMsg.getFirst();
            if (!Objects.equals(first.getType(), MsgTypeEnum.reply)) {
                return EventResult.PASS;
            }
            // 修复：原实现 Integer.parseInt 消息 id，长 id 会抛 NumberFormatException；
            // 同时补上 msg / data 的空值保护。
            Long replyMessageId = MsgTool.replyMessageIdOrNull(event);
            if (replyMessageId == null
                    || replyMessageId > Integer.MAX_VALUE
                    || replyMessageId < Integer.MIN_VALUE) {
                return EventResult.PASS;
            }
            int messageId = replyMessageId.intValue();
            ActionData<MsgResp> msg = bot.getMsg(messageId);
            if (msg == null || msg.getData() == null) {
                return EventResult.PASS;
            }
            Long userId = msg.getData().getUserId();
            if (!Objects.equals(userId, bot.getSelfId())) {
                return EventResult.PASS;
            }
            String listCQ = MsgTool.toListCQ(event.getArrayMsg());
            if (listCQ.contains("不可以") || listCQ.contains("!d") || listCQ.contains("！D") || listCQ.contains("！d") || listCQ.contains("!D") || listCQ.contains("/闭嘴")) {
                User user = this.userManager.getOrCreate(event);
                if (!user.hasPermissionLevel(2)) {
                    bot.sendMsg(event, "哼,你管得着咱吗!?", false);
                    return EventResult.PASS;
                }
                bot.deleteMsg(messageId);
                bot.sendMsg(event, "咱再也不乱说话了", false);
                return EventResult.PASS;
            }
            return EventResult.PASS;
        });
        EveryEvents.RECEIVE_ANY.register(listener -> {
            Bot bot = listener.getBot();
            AnyMessageEvent event = listener.getEvent();
            List<ArrayMsg> arrayMsgList = event.getArrayMsg();

            if (!arrayMsgList.isEmpty()) {
                ArrayMsg first = arrayMsgList.getFirst();
                if (MsgTypeEnum.text == first.getType()) {
                    JsonNode data = first.getData();
                    JsonNode textNode = data == null ? null : data.get("text");
                    if (textNode != null && textNode.isString() &&
                            textNode.asString().toLowerCase().startsWith("owlpenguinparrot")) {
                        bot.sendMsg(event, "干什么", false);
                    }
                }
            }
            return EventResult.PASS;
        });
    }

    private void registerCommands(PluginContext context) {
        this.commands.registerCommand(context.create(CommandLeaveMessage.class));
        this.commands.registerCommand(context.create(CommandSign.class));
        this.commands.registerCommand(context.create(CommandSignCalendar.class));
        this.commands.registerCommand(context.create(CommandMakeupSign.class));
        this.commands.registerCommand(context.create(CommandInfo.class));
        this.commands.registerCommand(context.create(CommandRandomAnime.class));
        this.commands.registerCommand(context.create(CommandRandomMember.class));
        this.commands.registerCommand(context.create(CommandRandomNumber.class));
        this.commands.registerCommand(context.create(CommandRandomUUID.class));
        this.commands.registerCommand(context.create(CommandHuoZi.class));
        this.commands.registerCommand(context.create(CommandChoice.class));
        this.commands.registerCommand(context.create(CommandFaBing.class));
        this.commands.registerCommand(context.create(CommandCrazyThursday.class));
        this.commands.registerCommand(context.create(CommandBaiduImage.class));
        this.commands.registerCommand(context.create(CommandHomo.class));
        this.commands.registerCommand(context.create(Command5k.class));
        this.commands.registerCommand(context.create(CommandBa.class));
        this.commands.registerCommand(context.create(CommandXibao.class));
        this.commands.registerCommand(context.create(CommandBeibao.class));
        this.commands.registerCommand(context.create(CommandAbbreviation.class));
        this.commands.registerCommand(context.create(CommandMarkdown.class));
        this.commands.registerCommand(context.create(CommandPing.class));
        this.commands.registerCommand(context.create(CommandMCS.class));
        this.commands.registerCommand(context.create(CommandDailyWife.class));
        this.commands.registerCommand(context.create(CommandIdiom.class));
        this.commands.registerCommand(context.create(CommandGetWife.class));
        this.commands.registerCommand(context.create(CommandWifeGallery.class));
        this.commands.registerCommand(context.create(CommandDivorce.class));
        this.commands.registerCommand(context.create(CommandCloudMusic.class));
        this.configureFeatures();
    }

    /** 统一配置群级功能归属与命令冷却。 */
    private void configureFeatures() {
        this.commands.configureRoot("sign", GroupFeature.SIGN.key(), 2);
        this.commands.configureRoot("签到月历", GroupFeature.SIGN.key(), 3);
        this.commands.configureRoot("补签", GroupFeature.SIGN.key(), 3);
        this.commands.configureRoot("抽老婆", GroupFeature.WIFE.key(), 3);
        this.commands.configureRoot("老婆列表", GroupFeature.WIFE.key(), 3);
        this.commands.configureRoot("老婆图鉴", GroupFeature.WIFE.key(), 3);
        this.commands.configureRoot("离婚", GroupFeature.WIFE.key(), 3);
        this.commands.configureRoot("网易云点歌", GroupFeature.MUSIC.key(), 5);
        this.commands.configureRoot("百度搜图", GroupFeature.IMAGE.key(), 10);
        this.commands.configureRoot("随机二次元", GroupFeature.IMAGE.key(), 3);
        this.commands.configureRoot("活字印刷", GroupFeature.IMAGE.key(), 10);
        this.commands.configureRoot("5k", GroupFeature.IMAGE.key(), 5);
        this.commands.configureRoot("ba", GroupFeature.IMAGE.key(), 5);
        this.commands.configureRoot("发病", GroupFeature.IMAGE.key(), 5);
        this.commands.configureRoot("喜报", GroupFeature.IMAGE.key(), 5);
        this.commands.configureRoot("悲报", GroupFeature.IMAGE.key(), 5);
        this.commands.configureRoot("恶臭论证", GroupFeature.IMAGE.key(), 5);
        this.commands.configureRoot("生成markdown", GroupFeature.IMAGE.key(), 5);
        this.commands.configureRoot("随机群友", GroupFeature.FUN.key(), 3);
        this.commands.configureRoot("随机数字", GroupFeature.FUN.key(), 1);
        this.commands.configureRoot("随机UUID", GroupFeature.FUN.key(), 1);
        this.commands.configureRoot("选择", GroupFeature.FUN.key(), 1);
        this.commands.configureRoot("随机星期四", GroupFeature.FUN.key(), 3);
        this.commands.configureRoot("留言", GroupFeature.FUN.key(), 10);
        this.commands.configureRoot("mcs", GroupFeature.FUN.key(), 5);
    }

    @Override
    public String getName() {
        return "基础功能";
    }

    @Override
    public String getDescription() {
        return "签到、随机、点歌、工具类等常用命令";
    }

    @Override
    public String getId() {
        return "essential_bot";
    }
}
