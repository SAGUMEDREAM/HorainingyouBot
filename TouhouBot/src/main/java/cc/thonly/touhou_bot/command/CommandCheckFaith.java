package cc.thonly.touhou_bot.command;

import cc.thonly.horainingyoubot.browser.MarkdownImageFactory;
import cc.thonly.horainingyoubot.browser.MarkdownScene;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import cc.thonly.touhou_bot.view.custom.FaithView;
import cc.thonly.touhou_bot.view.custom.JRRPView;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Command
public class CommandCheckFaith implements CommandEntrypoint {

    @Autowired
    private UserManagerImpl userManager;

    @Autowired
    private MarkdownImageFactory markdownImageFactory;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("查询信仰")
                        .withAliasName("checkfaith", "faith")
                        .withExecutor((bot, event, args) -> {
                            User user = this.userManager.getOrCreate(event);
                            CustomData customData = user.getCustomData();
                            FaithView faith = new FaithView(user, customData);
                            JRRPView jrrp = new JRRPView(user, customData);

                            StringBuilder result = new StringBuilder();
                            result.append(MsgTool.createMessage()
                                    .at(event.getUserId())
                                    .text("你的当前信仰度为 " + faith.getValue() + " 点\n" +
                                            "信仰等级为 " + faith.getLevel() + " 级\n" +
                                            "已参拜 " + faith.getCount() + " 次。\n" +
                                            "今日参拜：" + faith.getDailyCount() + "/" + FaithView.DAILY_LIMIT + "\n" +
                                            "连续参拜：" + faith.getWorshipStreak() + " 天\n" +
                                            "御神签收集：" + jrrp.collectionCount() + "/10")
                                    .build()
                            );

                            this.reply(bot, event, faith, jrrp, result.toString());
                        })
        );
    }

    private void reply(Bot bot, AnyMessageEvent event, FaithView faith, JRRPView jrrp, String fallback) {
        try {
            List<String> markdown = new ArrayList<>();
            markdown.add("## 信仰状态");
            markdown.add("");
            markdown.add("| 项目 | 数值 |");
            markdown.add("|---|---:|");
            markdown.add("| 当前信仰度 | " + faith.getValue() + " 点 |");
            markdown.add("| 信仰等级 | Lv." + faith.getLevel() + " |");
            markdown.add("| 累计参拜 | " + faith.getCount() + " 次 |");
            markdown.add("| 今日参拜 | " + faith.getDailyCount() + "/" + FaithView.DAILY_LIMIT + " |");
            markdown.add("| 连续参拜 | " + faith.getWorshipStreak() + " 天 |");
            markdown.add("| 御神签收集 | " + jrrp.collectionCount() + "/10 |");
            byte[] image = this.markdownImageFactory.render(MarkdownScene.GALLERY.apply(markdown)).get();
            MsgTool.reply(bot, event, ArrayMsgUtils.builder().img(image).build());
        } catch (Exception e) {
            log.warn("信仰状态图片生成失败，回退文本", e);
            MsgTool.reply(bot, event, fallback);
        }
    }
}