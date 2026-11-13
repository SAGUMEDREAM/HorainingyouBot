package cc.thonly.touhou_bot;

import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.core.EveryEvents;
import cc.thonly.horainingyoubot.data.feature.GroupFeature;
import cc.thonly.horainingyoubot.plugin.BotPlugin;
import cc.thonly.horainingyoubot.plugin.PluginContext;
import cc.thonly.horainingyoubot.event.internal.EventResult;
import cc.thonly.horainingyoubot.util.MsgTool;
import cc.thonly.touhou_bot.command.*;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import com.mikuac.shiro.model.ArrayMsg;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Objects;
import java.util.Random;

@Slf4j
@SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
public class TouhouBot implements BotPlugin {
    @Autowired
    Commands commands;

    @Override
    public void onLoad(PluginContext context) {
        this.registerCommands(context);
        this.registerEvents();
    }

    
    public void registerEvents() {
        EveryEvents.RECEIVE_ANY.register(listener -> {
            Bot bot = listener.getBot();
            AnyMessageEvent event = listener.getEvent();
            List<ArrayMsg> arrayMsg = event.getArrayMsg();
            if (Objects.equals(event.getUserId(), event.getSelfId())) {
                return EventResult.PASS;
            }
            if (MsgTool.startsWith(arrayMsg, "1+1")) {
                MsgTool.reply(bot, event, "=⑨!");
            }
            return EventResult.PASS;
        });
        EveryEvents.RECEIVE_ANY.register(listener -> {
            Bot bot = listener.getBot();
            AnyMessageEvent event = listener.getEvent();
            if (Objects.equals(event.getUserId(), event.getSelfId())) {
                return EventResult.PASS;
            }
            List<ArrayMsg> arrayMsg = event.getArrayMsg();
            if (MsgTool.startsWith(arrayMsg, "baka")) {
                bot.sendMsg(event, "BAKA!", false);
                return EventResult.PASS;
            }
            if (MsgTool.startsWith(arrayMsg, "BAKA!")) {
                String msgStr = MsgTool.toString(arrayMsg);

                long exclamations = 0;
                exclamations = msgStr.chars().filter(c -> c == '!').count() + 1;
                if (exclamations > 8) {
                    List<String> cuteReplies = List.of(
                            "哇哇哇，被欺负了好伤心～",
                            "呜呜，被欺负了啦～QAQ",
                            "哎呀呀，不要欺负我嘛～(>_<)",
                            "呜呜，好委屈呀～(｡•́︿•̀｡)",
                            "哇哇，被欺负了怎么办～Σ(っ°Д°;)っ"
                    );
                    Random random = new Random();
                    String reply = cuteReplies.get(random.nextInt(cuteReplies.size()));
                    bot.sendMsg(event, reply, false);
                    return EventResult.PASS;
                }

                String reply = "BAKA!" + "!".repeat((int) Math.max(0, exclamations - 1));
                bot.sendMsg(event, reply, false);
                return EventResult.PASS;
            }
            return EventResult.PASS;
        });
    }

    public void registerCommands(PluginContext context) {
        this.commands.registerCommand(context.create(CommandRandomTouhouMusic.class));
        this.commands.registerCommand(context.create(CommandUploadTHPicture.class));
        this.commands.registerCommand(context.create(CommandTHPicture.class));
        this.commands.registerCommand(context.create(CommandTHSearch.class));
        this.commands.registerCommand(context.create(CommandGroupSearch.class));
        this.commands.registerCommand(context.create(CommandTHWiki.class));
        this.commands.registerCommand(context.create(CommandLilySearch.class));
        this.commands.registerCommand(context.create(CommandJrrp.class));
        this.commands.registerCommand(context.create(CommandVoice.class));
        // 修复：信仰系统两个命令此前从未注册，导致 /参拜神社、/查询信仰 完全不可用
        this.commands.registerCommand(context.create(CommandWorship.class));
        this.commands.registerCommand(context.create(CommandCheckFaith.class));
        this.commands.registerCommand(context.create(CommandFortuneCollection.class));
        this.commands.registerCommand(context.create(CommandTouhouGacha.class));
        this.configureFeatures();
    }

    private void configureFeatures() {
        this.commands.configureRoot("参拜神社", GroupFeature.FAITH.key(), 2);
        this.commands.configureRoot("查询信仰", GroupFeature.FAITH.key(), 2);
        this.commands.configureRoot("神签收藏", GroupFeature.FAITH.key(), 3);
        this.commands.configureRoot("随机东方原曲", GroupFeature.MUSIC.key(), 5);
        this.commands.configureRoot("说话", GroupFeature.IMAGE.key(), 10);
        this.commands.configureRoot("随机东方", GroupFeature.IMAGE.key(), 3);
        this.commands.configureRoot("上传东方图", GroupFeature.IMAGE.key(), 10);
        this.commands.configureRoot("jrrp", GroupFeature.FUN.key(), 2);
        this.commands.configureRoot("活动搜索", GroupFeature.FUN.key(), 10);
        this.commands.configureRoot("群组搜索", GroupFeature.FUN.key(), 10);
        this.commands.configureRoot("THBWiki维基搜索", GroupFeature.FUN.key(), 5);
        this.commands.configureRoot("lily", GroupFeature.FUN.key(), 10);
        this.commands.configureRoot("东方抽卡", GroupFeature.FUN.key(), 3);
        this.commands.configureRoot("东方图鉴", GroupFeature.FUN.key(), 3);
    }

    @Override
    public String getName() {
        return "东方 Project";
    }

    @Override
    public String getDescription() {
        return "东方相关查询、图片、音乐与 BAKA 互动";
    }

    @Override
    public String getId() {
        return "touhou_bot";
    }
}
