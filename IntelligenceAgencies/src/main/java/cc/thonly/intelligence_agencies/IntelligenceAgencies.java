package cc.thonly.intelligence_agencies;

import cc.thonly.horainingyoubot.browser.MarkdownImage;
import cc.thonly.horainingyoubot.browser.MarkdownImageFactory;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.config.BotProperties;
import cc.thonly.horainingyoubot.core.EveryEvents;
import cc.thonly.horainingyoubot.plugin.BotPlugin;
import cc.thonly.horainingyoubot.plugin.PluginContext;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.feature.GroupFeature;
import cc.thonly.horainingyoubot.event.internal.EventResult;
import cc.thonly.intelligence_agencies.data.CollectCache;
import cc.thonly.intelligence_agencies.repository.CollectCacheRepository;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.*;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.action.common.ActionData;
import com.mikuac.shiro.dto.action.common.ActionList;
import com.mikuac.shiro.dto.action.response.GroupInfoResp;
import com.mikuac.shiro.dto.action.response.MsgResp;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import com.mikuac.shiro.enums.MsgTypeEnum;
import com.mikuac.shiro.model.ArrayMsg;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

@Slf4j
@SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
public class IntelligenceAgencies implements BotPlugin {

    @Autowired
    Commands commands;

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    MarkdownImageFactory markdownImageFactory;

    @Autowired
    CollectCacheRepository collectCacheRepository;

    @Autowired
    BotProperties botProperties;

    final Path keywordPath = Path.of("./data/collect_keyword.txt");
    final Path targetGroup = Path.of("./data/forward_target_group.txt");
    final Path blacklistGroup = Path.of("./data/forward_blacklist_group.txt");
    // 修复：配置列表会被命令线程重载、事件线程遍历，普通 ArrayList 会抛 CME
    final List<Long> collectGroupIds = new CopyOnWriteArrayList<>();
    final List<Long> blacklistGroups = new CopyOnWriteArrayList<>();
    final List<String> keywords = new CopyOnWriteArrayList<>();

    @Override
    public void onLoad(PluginContext context) {
        this.reloadConfig();
        this.registerCommands(this.commands);
        this.registerEvents();
    }

    
    public void registerEvents() {
        EveryEvents.RECEIVE_ANY.register(event -> {
            this.handleMessage(event.getBot(), event.getEvent());
            return EventResult.PASS;
        });
        EveryEvents.RECEIVE_ANY_REPLY.register(event -> {
            Bot bot = event.getBot();
            AnyMessageEvent anyMessageEvent = event.getEvent();
            User user = this.userManager.getOrCreate(anyMessageEvent);
            if (!user.hasPermissionLevel(2)) {
                return EventResult.PASS;
            }
            if (!MsgTool.isReply(anyMessageEvent)) {
                return EventResult.PASS;
            }
            if (!(anyMessageEvent.getMessage().contains("/加入宣发列表") || anyMessageEvent.getMessage().contains("/加入列表"))) {
                return EventResult.PASS;
            }
            Integer replyMessageId = MsgTool.getReplyMessageId(bot, anyMessageEvent);
            if (replyMessageId == null) {
                return EventResult.PASS;
            }
            ActionData<MsgResp> msg = bot.getMsg(replyMessageId);
            if (msg == null || msg.getData() == null) {
                return EventResult.PASS;
            }
            List<ArrayMsg> arrayMsg = msg.getData().getArrayMsg();
            if (arrayMsg == null || arrayMsg.isEmpty()) {
                return EventResult.PASS;
            }
            ActionList<GroupInfoResp> groupList = bot.getGroupList();
            if (groupList == null || groupList.getData() == null) {
                return EventResult.PASS;
            }
            List<GroupInfoResp> groupInfoResps = groupList.getData();
            float nextTime = 1.0f;
            List<Runnable> actions = new ArrayList<>();
            for (GroupInfoResp groupInfoResp : groupInfoResps) {
                Long groupId = groupInfoResp.getGroupId();
                if (this.blacklistGroups.contains(groupId)) {
                    continue;
                }
                float finalNextTime = nextTime;
                actions.add(() -> DeferTask.create(DeferTask.getId(), finalNextTime, () -> {
                    bot.sendGroupMsg(groupId, arrayMsg, false);
                }));
                nextTime += 3.0F;
            }
            for (Runnable action : actions) {
                action.run();
            }
            bot.sendMsg(anyMessageEvent, "已加入宣发列表", false);
            return EventResult.PASS;
        });
    }

    public void reloadConfig() {
        this.keywords.clear();
        this.collectGroupIds.clear();
        this.blacklistGroups.clear();
        TxtConfig.createIfNoExist(this.keywordPath);
        TxtConfig.read(this.keywordPath, this.keywords::add);
        TxtConfig.createIfNoExist(this.targetGroup);
        TxtConfig.read(this.targetGroup, line -> {
            line = line.trim();
            if (!line.isEmpty()) {
                try {
                    this.collectGroupIds.add(Long.parseLong(line));
                } catch (NumberFormatException e) {
                    log.warn("宣发目标群配置包含非法行，已忽略：{}", line);
                }
            }
        });
        TxtConfig.createIfNoExist(this.blacklistGroup);
        TxtConfig.read(this.blacklistGroup, line -> {
            line = line.trim();
            if (!line.isEmpty()) {
                try {
                    this.blacklistGroups.add(Long.parseLong(line));
                } catch (NumberFormatException e) {
                    log.warn("宣发黑名单配置包含非法行，已忽略：{}", line);
                }
            }
        });
    }

    
    public void registerCommands(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("添加宣发黑名单")
                        .withAliasName("添加广播黑名单")
                        .withPermissionLevel(2)
                        .withArguments("#{group_id}")
                        .withExecutor((bot, event, args) -> {
                            String groupId = args.getString("group_id");
                            if (groupId == null) {
                                return;
                            }
                            TxtConfig.writeLine(this.blacklistGroup, groupId);
                            this.reloadConfig();
                            bot.sendMsg(event, "已将%s加入到广播黑名单中".formatted(groupId), false);
                        })
        );
        commands.registerCommand(
                CommandNode.createRoot("清空宣发缓存")
                        .withPermissionLevel(2)
                        .withExecutor((bot, event, args) -> {
                            long count = this.collectCacheRepository.count();
                            this.collectCacheRepository.deleteAll();
                            bot.sendMsg(event, "已清空%s条缓存".formatted(count), false);
                        })
        );
        commands.registerCommand(
                CommandNode.createRoot("宣发投稿")
                        .withExecutor((bot, event, args) -> {
                            LinkedMessage.start(bot, event, ctx -> {
                                MsgTool.reply(bot, event, "请输入需要宣发的内容");
                                AnyMessageEvent anyMessageEvent = ctx.waitNext();
                                if (anyMessageEvent == null) {
                                    ctx.cancel();
                                    return;
                                }
                                bot.sendGroupMsg(this.botProperties.getBotGroupId(), "收到来自%s的宣发".formatted(event.getUserId()), false);
                                bot.sendGroupMsg(this.botProperties.getBotGroupId(), anyMessageEvent.getArrayMsg(), false);
                            });
                        })
        );
        commands.registerCommand(
                CommandNode.createRoot("宣发菜单")
                        .withExecutor((bot, event, args) -> {
                            String md = """
                                    ## 宣发菜单
                                    * /宣发投稿
                                    * /重载宣发配置
                                    * /添加宣发黑名单
                                    * /清空宣发缓存
                                    * /加入列表
                                    """;
                            MarkdownImage markdownImage = this.markdownImageFactory.render(md);
                            MsgTool.reply(bot, event, MsgTool.img(markdownImage.get()));
                        })
        );
        commands.registerCommand(
                CommandNode.createRoot("重载宣发配置")
                        .withPermissionLevel(2)
                        .withExecutor((bot, event, args) -> {
                            this.reloadConfig();
                            bot.sendMsg(event, "重载完成", false);
                        })
        );
        this.commands.configureRoot("宣发投稿", GroupFeature.INTELLIGENCE.key(), 10);
        this.commands.configureRoot("添加宣发黑名单", GroupFeature.INTELLIGENCE.key(), 3);
        this.commands.configureRoot("清空宣发缓存", GroupFeature.INTELLIGENCE.key(), 5);
        this.commands.configureRoot("宣发菜单", GroupFeature.INTELLIGENCE.key(), 3);
        this.commands.configureRoot("重载宣发配置", GroupFeature.INTELLIGENCE.key(), 5);
    }

    protected void handleMessage(Bot bot, AnyMessageEvent event) {
        if (event.getUserId() == bot.getSelfId()) {
            return;
        }
        if (this.collectGroupIds.isEmpty()) {
            return;
        }
        List<ArrayMsg> arrayMsg = event.getArrayMsg();
        if (arrayMsg == null || arrayMsg.isEmpty()) {
            return;
        }
        if (MsgTool.len(arrayMsg) <= 35) {
            return;
        }
        String listCQ = MsgTool.toListCQ(arrayMsg);
        String listMsg = MsgTool.filterText(arrayMsg);
        if (!(shouldCollect(listMsg) && !hasCache(listMsg))) {
            return;
        }
        long totalCount = this.collectCacheRepository.count();
        if (totalCount >= 50) {
            CollectCache latest = this.collectCacheRepository
                    .findTopByOrderByTimeAsc();
            if (latest != null) {
                this.collectCacheRepository.delete(latest);
            }
        }
        CollectCache collectCache = new CollectCache();
        collectCache.setCqcode(listMsg);
        collectCache.setTime(LocalDateTime.now());
        // 修复：原实现直接在事件线程里同步群发，既阻塞消息处理也容易触发风控；
        // 改为按 2 秒间隔交给 DeferTask 发送。
        float delay = 0f;
        for (Long groupId : this.collectGroupIds) {
            DeferTask.create(DeferTask.getId(), delay, () -> bot.sendGroupMsg(groupId, listCQ, false));
            delay += 2f;
        }
        this.collectCacheRepository.save(collectCache);
    }

    public boolean hasCache(String cqcode) {
        List<CollectCache> all = this.collectCacheRepository.findAll();
        for (CollectCache collectCache : all) {
            String cachedCqcode = collectCache.getCqcode();
            if (Objects.equals(cqcode, cachedCqcode)) {
                return true;
            }
            if (StringSimilarity.compareTwoStrings(cqcode, cachedCqcode) >= 0.67) {
                return true;
            }
        }
        return false;
    }

    public boolean shouldCollect(String cqcode) {
        for (String keyword : this.keywords) {
            if (cqcode.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String getName() {
        return "宣发与情报";
    }

    @Override
    public String getDescription() {
        return "关键词采集与跨群宣发";
    }

    @Override
    public String getId() {
        return "intelligence_agencies";
    }
}
