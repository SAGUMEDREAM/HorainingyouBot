package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.browser.MarkdownImageFactory;
import cc.thonly.horainingyoubot.browser.MarkdownScene;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.PlayerDataKeys;
import cc.thonly.horainingyoubot.data.achievement.Achievement;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.service.AchievementService;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 成就与称号。
 *
 * <pre>
 * /成就
 * /成就 佩戴 七日不断
 * /成就 取消
 * </pre>
 */
@Slf4j
@Command
public class CommandAchievements implements CommandEntrypoint {

    @Autowired
    AchievementService achievementService;

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    MarkdownImageFactory markdownImageFactory;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("成就")
                        .withAliasName("achievements", "称号")
                        .withArguments("#{action} #{value}")
                        .withDescription("查看成就进度、佩戴称号")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> {
                            String action = args.getString("action");
                            if (action == null || action.isBlank()) {
                                this.showAll(bot, event);
                                return;
                            }
                            if ("取消".equals(action) || "remove".equalsIgnoreCase(action)) {
                                this.userManager.updateOrCreateAndGet(event, user -> {
                                    user.getCustomData().remove(PlayerDataKeys.TITLE);
                                    return user;
                                });
                                MsgTool.reply(bot, event, "已取消当前称号");
                                return;
                            }
                            if ("佩戴".equals(action) || "title".equalsIgnoreCase(action)) {
                                this.equip(bot, event, args.getString("value"));
                                return;
                            }
                            MsgTool.reply(bot, event, "用法：/成就、/成就 佩戴 <成就名>、/成就 取消");
                        })
        );
    }

    private void showAll(Bot bot, AnyMessageEvent event) {
        User user = this.userManager.getOrCreate(event);
        Set<String> unlocked = this.achievementService.unlockedIds(user.getUserId());
        String title = user.getCustomData().get(PlayerDataKeys.TITLE, String.class);
        String fallback = this.text(unlocked, title);
        try {
            List<String> markdown = new ArrayList<>();
            markdown.add("## 成就");
            markdown.add("");
            markdown.add("**已解锁 " + unlocked.size() + "/" + Achievement.values().length + "**"
                    + (title == null || title.isBlank() ? "" : "　当前称号：" + title));
            markdown.add("");
            markdown.add("| 状态 | 成就 | 说明 | 奖励 |");
            markdown.add("|---|---|---|---:|");
            for (Achievement achievement : Achievement.values()) {
                boolean done = unlocked.contains(achievement.id());
                markdown.add("| " + (done ? "★" : "☆")
                        + " | " + achievement.displayName()
                        + " | " + escapeCell(achievement.description())
                        + " | " + (done ? "已解锁" : achievement.reward() + " 円")
                        + " |");
            }
            markdown.add("");
            markdown.add("> 佩戴称号：/成就 佩戴 <成就名>");
            byte[] image = this.markdownImageFactory.render(MarkdownScene.ACHIEVEMENT.apply(markdown)).get();
            MsgTool.reply(bot, event, ArrayMsgUtils.builder().img(image).build());
        } catch (Exception e) {
            log.warn("成就图片生成失败，回退文本", e);
            MsgTool.reply(bot, event, fallback);
        }
    }

    private String text(Set<String> unlocked, String title) {
        StringBuilder sb = new StringBuilder("成就（%d/%d）".formatted(unlocked.size(), Achievement.values().length));
        if (title != null && !title.isBlank()) {
            sb.append("　当前称号：").append(title);
        }
        sb.append('\n');
        for (Achievement achievement : Achievement.values()) {
            boolean done = unlocked.contains(achievement.id());
            sb.append(done ? "★ " : "☆ ")
                    .append(achievement.displayName())
                    .append(" — ").append(achievement.description());
            sb.append(done ? "（已解锁）" : "（奖励 " + achievement.reward() + " 円）");
            sb.append('\n');
        }
        sb.append("\n佩戴称号：/成就 佩戴 <成就名>");
        return sb.toString();
    }

    private static String escapeCell(String text) {
        return text == null ? "" : text.replace("|", "\\|");
    }

    private void equip(Bot bot, AnyMessageEvent event, String input) {
        Achievement achievement = Achievement.byKeyOrName(input);
        if (achievement == null) {
            MsgTool.reply(bot, event, "未知成就名，发送 /成就 查看全部成就");
            return;
        }
        boolean owned = this.achievementService.unlockedIds(event.getUserId()).contains(achievement.id());
        if (!owned) {
            MsgTool.reply(bot, event, "尚未解锁「%s」，无法佩戴".formatted(achievement.displayName()));
            return;
        }
        this.userManager.updateOrCreateAndGet(event, user -> {
            user.getCustomData().put(PlayerDataKeys.TITLE, achievement.displayName());
            return user;
        });
        MsgTool.reply(bot, event, "已佩戴称号「%s」".formatted(achievement.displayName()));
    }
}
