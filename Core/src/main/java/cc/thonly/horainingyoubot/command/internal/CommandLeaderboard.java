package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.browser.MarkdownImageFactory;
import cc.thonly.horainingyoubot.browser.MarkdownScene;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.db.UserStats;
import cc.thonly.horainingyoubot.repository.UserRepository;
import cc.thonly.horainingyoubot.service.EconomyService;
import cc.thonly.horainingyoubot.service.UserStatsService;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 排行榜：余额 / 签到 / 信仰 / 老婆。
 *
 * <pre>
 * /排行榜
 * /排行榜 余额
 * /排行榜 信仰
 * /排行榜 签到 图片
 * </pre>
 */
@Slf4j
@Command
public class CommandLeaderboard implements CommandEntrypoint {

    private static final int TOP = 10;

    @Autowired
    UserStatsService userStatsService;

    @Autowired
    UserRepository userRepository;

    @Autowired
    MarkdownImageFactory markdownImageFactory;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("排行榜")
                        .withAliasName("rank", "leaderboard", "排行")
                        .withArguments("#{type} #{mode}")
                        .withDescription("查看余额 / 签到 / 信仰 / 老婆排行榜")
                        .withCooldown(5)
                        .withExecutor((bot, event, args) -> {
                            Board board = this.build(args.getString("type", "余额"));
                            if (board == null) {
                                MsgTool.reply(bot, event, "可选：余额 / 签到 / 信仰 / 老婆，例如 /排行榜 信仰 图片");
                                return;
                            }
                            if (board.entries().isEmpty()) {
                                MsgTool.reply(bot, event, "暂无排行数据，统计可能仍在生成中");
                                return;
                            }
                            if (isImage(args.getString("mode", ""))) {
                                this.replyImage(bot, event, board);
                            } else {
                                MsgTool.reply(bot, event, this.text(board));
                            }
                        })
        );
    }

    private Board build(String rawType) {
        String type = rawType == null ? "余额" : rawType.trim().toLowerCase(Locale.ROOT);
        List<UserStats> stats;
        String title;
        Function<UserStats, String> valueText;

        switch (type) {
            case "余额", "balance", "money" -> {
                stats = this.userStatsService.topBalance(TOP);
                title = "余额排行榜";
                valueText = item -> EconomyService.formatAmount(nvl(item.getBalance())) + " 円";
            }
            case "签到", "sign", "streak" -> {
                stats = this.userStatsService.topSignStreak(TOP);
                title = "连续签到排行榜";
                valueText = item -> nvl(item.getSignStreak()) + " 天";
            }
            case "信仰", "faith" -> {
                stats = this.userStatsService.topFaith(TOP);
                title = "信仰排行榜";
                valueText = item -> "Lv." + nvl(item.getFaithLevel()) + " / " + nvl(item.getFaithValue()) + " 点";
            }
            case "老婆", "wife" -> {
                stats = this.userStatsService.topWifeCount(TOP);
                title = "老婆数量排行榜";
                valueText = item -> nvl(item.getWifeCount()) + " 人";
            }
            default -> {
                return null;
            }
        }

        List<Long> ids = stats.stream().map(UserStats::getUserId).toList();
        Map<Long, String> names = this.userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(
                        User::getUserId,
                        user -> user.getUsername() == null || user.getUsername().isBlank()
                                ? String.valueOf(user.getUserId())
                                : user.getUsername(),
                        (a, b) -> a));

        List<Entry> entries = new ArrayList<>(stats.size());
        int rank = 1;
        for (UserStats item : stats) {
            String name = names.getOrDefault(item.getUserId(), String.valueOf(item.getUserId()));
            entries.add(new Entry(rank++, name, item.getUserId(), valueText.apply(item)));
        }
        return new Board(title, entries);
    }

    private String text(Board board) {
        StringBuilder sb = new StringBuilder(board.title()).append('\n');
        for (Entry entry : board.entries()) {
            sb.append(entry.rank()).append(". ")
                    .append(entry.name()).append('（').append(entry.userId()).append("） — ")
                    .append(entry.value()).append('\n');
        }
        return sb.toString();
    }

    private void replyImage(Bot bot, AnyMessageEvent event, Board board) {
        try {
            // 图片版用表格：第一列是连续排名，前端脚本会渲染成序号徽章。
            // 之前把 "1. xxx" 塞进 "* " 列表项，会被解析成嵌套有序列表，渲染成「圆点 + 罗马数字」。
            List<String> markdown = new ArrayList<>();
            markdown.add("## " + board.title());
            markdown.add("");
            markdown.add("| 排名 | 成员 | QQ | 数值 |");
            markdown.add("|---|---|---|---:|");
            for (Entry entry : board.entries()) {
                markdown.add("| " + entry.rank()
                        + " | " + escapeCell(entry.name())
                        + " | " + entry.userId()
                        + " | " + escapeCell(entry.value()) + " |");
            }
            byte[] image = this.markdownImageFactory.render(MarkdownScene.RANK.apply(markdown)).get();
            MsgTool.reply(bot, event, ArrayMsgUtils.builder().img(image).build());
        } catch (Exception e) {
            log.warn("排行榜图片生成失败，回退文本", e);
            MsgTool.reply(bot, event, this.text(board));
        }
    }

    private static String escapeCell(String text) {
        return text == null ? "" : text.replace("|", "\\|");
    }

    private static boolean isImage(String mode) {
        if (mode == null) {
            return false;
        }
        String value = mode.trim().toLowerCase(Locale.ROOT);
        return value.equals("图片") || value.equals("image") || value.equals("png");
    }

    private static double nvl(Double value) {
        return value == null ? 0.0 : value;
    }

    private static int nvl(Integer value) {
        return value == null ? 0 : value;
    }

    private record Board(String title, List<Entry> entries) {
    }

    private record Entry(int rank, String name, long userId, String value) {
    }
}
