package cc.thonly.touhou_bot.command;

import cc.thonly.horainingyoubot.browser.MarkdownImageFactory;
import cc.thonly.horainingyoubot.browser.MarkdownScene;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import cc.thonly.touhou_bot.view.custom.JRRPView;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;

/**
 * 御神签图鉴。
 *
 * <pre>
 * /神签收藏
 * </pre>
 */
@Slf4j
@Command
public class CommandFortuneCollection implements CommandEntrypoint {

    private static final List<String> TYPES = List.of(
            "大凶", "凶", "小凶", "空", "末吉", "吉", "小吉", "中吉", "大吉", "纯粹");

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    MarkdownImageFactory markdownImageFactory;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("神签收藏")
                        .withAliasName("御神签", "fortune-collection")
                        .withDescription("查看已收集的御神签类型")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> {
                            User user = this.userManager.getOrCreate(event);
                            JRRPView view = new JRRPView(user, user.getCustomData());
                            List<String> collected = view.collectedTypes();

                            StringBuilder sb = new StringBuilder("御神签收藏（")
                                    .append(collected.size()).append("/").append(TYPES.size()).append("）\n");
                            for (String type : TYPES) {
                                sb.append(collected.contains(type) ? "[已收集] " : "[未收集] ")
                                        .append(type).append('\n');
                            }
                            if (collected.size() < TYPES.size()) {
                                sb.append("\n每天发送 /jrrp 可收集新的签文");
                            } else {
                                sb.append("\n全部签文已收集完成");
                            }
                            this.reply(bot, event, collected, sb.toString());
                        })
        );
    }

    private void reply(Bot bot, AnyMessageEvent event, List<String> collected, String fallback) {
        try {
            List<String> markdown = new ArrayList<>();
            markdown.add("## 御神签收藏");
            markdown.add("");
            markdown.add("**已收集 " + collected.size() + "/" + TYPES.size() + "**");
            markdown.add("");
            markdown.add("| 签文 | 状态 |");
            markdown.add("|---|---|");
            for (String type : TYPES) {
                markdown.add("| " + type + " | " + (collected.contains(type) ? "已收集" : "未收集") + " |");
            }
            markdown.add("");
            markdown.add(collected.size() < TYPES.size()
                    ? "> 每天发送 /jrrp 可收集新的签文"
                    : "> 全部签文已收集完成");
            byte[] image = this.markdownImageFactory.render(MarkdownScene.GALLERY.apply(markdown)).get();
            MsgTool.reply(bot, event, ArrayMsgUtils.builder().img(image).build());
        } catch (Exception e) {
            log.warn("御神签收藏图片生成失败，回退文本", e);
            MsgTool.reply(bot, event, fallback);
        }
    }
}
