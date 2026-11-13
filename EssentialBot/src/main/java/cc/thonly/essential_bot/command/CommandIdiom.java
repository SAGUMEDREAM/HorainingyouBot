package cc.thonly.essential_bot.command;

import cc.thonly.essential_bot.game.IdiomGameService;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.PlayerDataKeys;
import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.service.AchievementService;
import cc.thonly.horainingyoubot.service.DailyTaskService;
import cc.thonly.horainingyoubot.service.EconomyService;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;

/**
 * 群内成语接龙。
 *
 * <pre>
 * /成语接龙        开始
 * /成语接龙 结束   结算
 * （直接发四字成语即可接龙）
 * </pre>
 */
@Command
public class CommandIdiom implements CommandEntrypoint {

    @Autowired
    IdiomGameService gameService;

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    EconomyService economyService;

    @Autowired
    DailyTaskService dailyTaskService;

    @Autowired
    AchievementService achievementService;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("成语接龙")
                        .withAliasName("idiom", "接龙")
                        .withArguments("#{action}")
                        .withDescription("开始或结束一局成语接龙")
                        .withCooldown(5)
                        .withExecutor((bot, event, args) -> {
                            Long groupId = event.getGroupId();
                            if (groupId == null) {
                                MsgTool.reply(bot, event, "成语接龙只能在群里玩哦");
                                return;
                            }
                            if (!this.gameService.available()) {
                                MsgTool.reply(bot, event, "成语词库未加载，暂时无法开始");
                                return;
                            }
                            String action = args.getString("action");
                            if (action != null && ("结束".equals(action) || "stop".equalsIgnoreCase(action))) {
                                this.settle(bot, event, groupId);
                                return;
                            }
                            IdiomGameService.Session session = this.gameService.start(groupId);
                            if (session == null) {
                                MsgTool.reply(bot, event, "本群已经有一局在进行中，发送 /成语接龙 结束 可提前结算");
                                return;
                            }
                            MsgTool.reply(bot, event,
                                    "成语接龙开始！开局成语：「%s」\n请接：%s（60 秒内，同一人不能连续接）"
                                            .formatted(session.current(), session.nextChar()));
                        })
        );
    }

    /** 事件监听入口：群消息直接尝试接龙。 */
    public void handleMessage(Bot bot, AnyMessageEvent event) {
        Long groupId = event.getGroupId();
        if (groupId == null) {
            return;
        }
        if (this.gameService.get(groupId) == null) {
            return;
        }
        String text = MsgTool.toString(event.getArrayMsg());
        if (text == null) {
            return;
        }
        text = text.trim();
        if (text.isEmpty() || text.length() > 10 || text.startsWith("/") || text.startsWith("\\")) {
            return;
        }
        if (text.chars().anyMatch(Character::isWhitespace)) {
            return;
        }

        IdiomGameService.Turn turn = this.gameService.accept(groupId, event.getUserId(), text);
        if (turn == null) {
            return;
        }
        switch (turn.status()) {
            case CORRECT -> this.rewardCorrect(bot, event, turn.session());
            case WRONG_CHAR -> MsgTool.reply(bot, event,
                    "首字必须是「%s」，换一个试试".formatted(turn.session().nextChar()));
            case DUPLICATE -> MsgTool.reply(bot, event, "这个成语本局已经用过了");
            case SAME_USER -> MsgTool.reply(bot, event, "不能连续接两次，让其他人也来一句吧");
            case NOT_IDIOM -> {
                // 闲聊内容不提示，避免刷屏
            }
        }
    }

    private void rewardCorrect(Bot bot, AnyMessageEvent event, IdiomGameService.Session session) {
        this.economyService.addBalance(event.getUserId(),
                IdiomGameService.REWARD_PER_WORD,
                EconomyTransaction.TYPE_TASK,
                "成语接龙：" + session.current());
        this.userManager.updateOrCreateAndGet(event, user -> {
            Object wins = user.getCustomData().getAny(PlayerDataKeys.IDIOM_WINS);
            int total = (wins instanceof Number number ? number.intValue() : 0) + 1;
            user.getCustomData().put(PlayerDataKeys.IDIOM_WINS, total);
            this.dailyTaskService.incrementLocked(user, DailyTask.IDIOM);
            this.achievementService.checkAndUnlock(user);
            return total;
        });
        MsgTool.reply(bot, event,
                "接上了「%s」，+%d 円\n下一句请接：%s（60 秒内）".formatted(
                        session.current(),
                        IdiomGameService.REWARD_PER_WORD,
                        session.nextChar()));
    }

    private void settle(Bot bot, AnyMessageEvent event, long groupId) {
        IdiomGameService.Session session = this.gameService.end(groupId);
        if (session == null) {
            MsgTool.reply(bot, event, "本群当前没有进行中的成语接龙");
            return;
        }
        if (session.totalAccepted() == 0) {
            MsgTool.reply(bot, event, "本局无人接龙，已结束");
            return;
        }
        List<Long> winners = session.winners();
        for (Long winner : winners) {
            this.economyService.addBalance(winner,
                    IdiomGameService.WINNER_BONUS,
                    EconomyTransaction.TYPE_TASK,
                    "成语接龙结算奖励");
        }
        StringBuilder sb = new StringBuilder("成语接龙结束！本局共接 %d 句\n"
                .formatted(session.totalAccepted()));
        for (Map.Entry<Long, Integer> entry : session.scores().entrySet()) {
            sb.append("· ").append(entry.getKey())
                    .append(" — ").append(entry.getValue()).append(" 句\n");
        }
        if (!winners.isEmpty()) {
            sb.append("最长接龙：").append(winners.stream()
                            .map(String::valueOf)
                            .reduce((a, b) -> a + "、" + b)
                            .orElse(""))
                    .append("，额外奖励 ").append(IdiomGameService.WINNER_BONUS).append(" 円");
        }
        MsgTool.reply(bot, event, sb.toString().trim());
    }
}
