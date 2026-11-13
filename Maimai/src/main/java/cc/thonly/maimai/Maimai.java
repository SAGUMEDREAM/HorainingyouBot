package cc.thonly.maimai;

import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.feature.GroupFeature;
import cc.thonly.horainingyoubot.plugin.BotPlugin;
import cc.thonly.horainingyoubot.plugin.PluginContext;
import cc.thonly.maimai.command.*;
import io.lemonjuice.flan_mai_plugin.refence.ConfigRefs;
import io.lemonjuice.flan_mai_plugin.utils.SongManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Slf4j
@SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
public class Maimai implements BotPlugin {

    @Autowired
    Commands commands;

    @Override
    public void onLoad(PluginContext context) {
        if (ConfigRefs.check()) {
            ConfigRefs.init();
        }
        if (!SongManager.isInitialized()) {
            Thread.startVirtualThread(SongManager::init);
        }
        this.registerCommands(context);
    }

    public void registerCommands(PluginContext context) {
        this.commands.registerCommand(context.create(CommandB50.class));
        this.commands.registerCommand(context.create(CommandSearchSong.class));
        this.commands.registerCommand(context.create(CommandSongPlayData.class));
        this.commands.registerCommand(context.create(CommandCompletionTable.class));
        this.commands.registerCommand(context.create(CommandMaiAlias.class));
        this.commands.registerCommand(context.create(CommandMaiFriend.class));
        this.commands.registerCommand(context.create(CommandMaiAwake.class));
        this.configureFeatures();
    }

    private void configureFeatures() {
        this.commands.configureRoot("b50", GroupFeature.MAIMAI.key(), 30);
        this.commands.configureRoot("点歌", GroupFeature.MAIMAI.key(), 10);
        this.commands.configureRoot("查歌", GroupFeature.MAIMAI.key(), 3);
        this.commands.configureRoot("牌子", GroupFeature.MAIMAI.key(), 10);
        this.commands.configureRoot("别名", GroupFeature.MAIMAI.key(), 3);
        this.commands.configureRoot("游玩数据", GroupFeature.MAIMAI.key(), 3);
        this.commands.configureRoot("旅行伙伴加入", GroupFeature.MAIMAI.key(), 10);
        this.commands.configureRoot("旅行伙伴觉醒", GroupFeature.MAIMAI.key(), 10);
    }

    public static byte[] image2Bytes(BufferedImage image, String format) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, format, baos);
        return baos.toByteArray();
    }

    @Override
    public String getName() {
        return "maimai";
    }

    @Override
    public String getDescription() {
        return "maimai 成绩查询与曲库检索";
    }

    @Override
    public String getId() {
        return "maimai";
    }
}
