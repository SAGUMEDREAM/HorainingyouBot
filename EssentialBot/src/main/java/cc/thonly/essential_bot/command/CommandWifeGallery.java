package cc.thonly.essential_bot.command;

import cc.thonly.essential_bot.data.WifeData;
import cc.thonly.essential_bot.service.WifeServiceImpl;
import cc.thonly.horainingyoubot.browser.MarkdownImageFactory;
import cc.thonly.horainingyoubot.browser.MarkdownScene;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.repository.UserRepository;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 老婆图鉴。
 *
 * <pre>
 * /老婆图鉴
 * /老婆图鉴 2
 * </pre>
 */
@Slf4j
@Command
public class CommandWifeGallery implements CommandEntrypoint {

    private static final int PAGE_SIZE = 12;

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    UserRepository userRepository;

    @Autowired
    WifeServiceImpl wifeService;

    @Autowired
    MarkdownImageFactory markdownImageFactory;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("老婆图鉴")
                        .withAliasName("wife-gallery", "老婆图册")
                        .withArguments("#{page}")
                        .withDefaultArgument("page", 1)
                        .withDescription("查看已收集的老婆图鉴")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> {
                            User user = this.userManager.getOrCreate(event);
                            WifeData data = this.wifeService.getOrCreate(user);
                            List<Long> ids = data.getWifeList() == null
                                    ? List.of()
                                    : data.getWifeList();
                            if (ids.isEmpty()) {
                                MsgTool.reply(bot, event, "还没有收集到老婆，先发送 /抽老婆 试试");
                                return;
                            }

                            int totalPages = Math.max(1, (ids.size() + PAGE_SIZE - 1) / PAGE_SIZE);
                            int page = Math.max(1, Math.min(totalPages, args.getInt("page", 1)));
                            int from = (page - 1) * PAGE_SIZE;
                            int to = Math.min(ids.size(), from + PAGE_SIZE);
                            List<Long> pageIds = ids.subList(from, to);

                            Map<Long, User> users = this.userRepository.findAllById(pageIds).stream()
                                    .collect(Collectors.toMap(User::getUserId, item -> item, (a, b) -> a));

                            this.replyImage(bot, event, users, pageIds, page, totalPages, ids.size());
                        })
        );
    }

    private void replyImage(Bot bot, AnyMessageEvent event,
                            Map<Long, User> users, List<Long> pageIds,
                            int page, int totalPages, int total) {
        try {
            byte[] image = this.markdownImageFactory.render(
                    MarkdownScene.GALLERY.apply(
                            this.renderMarkdown(users, pageIds, page, totalPages, total))).get();
            MsgTool.reply(bot, event, ArrayMsgUtils.builder().img(image).build());
        } catch (Exception e) {
            log.warn("老婆图鉴图片生成失败，回退文本", e);
            MsgTool.reply(bot, event, this.renderText(users, pageIds, page, totalPages, total));
        }
    }

    private String renderMarkdown(Map<Long, User> users, List<Long> pageIds,
                                  int page, int totalPages, int total) {
        StringBuilder md = new StringBuilder("## 老婆图鉴（")
                .append(page).append('/').append(totalPages).append("）\n\n");
        md.append("已收集 ").append(total).append(" 位\n\n");
        md.append("| # | 头像 | 昵称 | QQ |\n");
        md.append("|---|------|------|----|\n");

        int index = (page - 1) * PAGE_SIZE + 1;
        for (Long id : pageIds) {
            User user = users.get(id);
            String name = displayName(user, id);
            md.append("| ").append(index++)
                    .append(" | ![](").append(MsgTool.getUserAvatar(id, 100)).append(")")
                    .append(" | ").append(escape(name))
                    .append(" | ").append(id).append(" |\n");
        }
        md.append("\n使用 /老婆图鉴 <页码> 翻页");
        return md.toString();
    }

    private String renderText(Map<Long, User> users, List<Long> pageIds,
                              int page, int totalPages, int total) {
        StringBuilder sb = new StringBuilder("老婆图鉴（")
                .append(page).append('/').append(totalPages).append("）\n");
        sb.append("已收集 ").append(total).append(" 位\n");
        int index = (page - 1) * PAGE_SIZE + 1;
        for (Long id : pageIds) {
            sb.append(index++).append(". ")
                    .append(displayName(users.get(id), id))
                    .append("（").append(id).append("）\n");
        }
        if (totalPages > 1) {
            sb.append("使用 /老婆图鉴 <页码> 翻页");
        }
        return sb.toString();
    }

    private static String displayName(User user, long id) {
        if (user == null || user.getUsername() == null || user.getUsername().isBlank()) {
            return String.valueOf(id);
        }
        return user.getUsername();
    }

    private static String escape(String text) {
        return text.replace("|", "\\|");
    }
}
