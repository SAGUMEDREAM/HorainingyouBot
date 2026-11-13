package cc.thonly.touhou_bot.command;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.service.AchievementService;
import cc.thonly.horainingyoubot.service.DailyTaskService;
import cc.thonly.horainingyoubot.service.EconomyService;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import cc.thonly.touhou_bot.view.custom.FaithView;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicReference;

@Command
public class CommandWorship implements CommandEntrypoint {

    private static final int COST = 140;
    private static final int REQUIRED_FAITH = 100;
    private static final int STREAK_EVERY = 7;
    private static final int STREAK_BONUS = 300;
    private static final int LEVEL_REWARD_PER_LEVEL = 100;

    @Autowired
    private UserManagerImpl userManager;

    @Autowired
    private EconomyService economyService;

    @Autowired
    private DailyTaskService dailyTaskService;

    @Autowired
    private AchievementService achievementService;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("参拜神社")
                        .withAliasName("参拜", "worship", "visit")
                        .withDescription("消耗货币参拜神社，获得信仰值")
                        .withCooldown(2)
                        .withExecutor((bot, event, args) -> {
                            // 余额判断、次数限制、扣款、加信仰、升级奖励、流水在同一事务内完成
                            AtomicReference<WorshipResult> resultRef = new AtomicReference<>();
                            AtomicReference<Failure> failureRef = new AtomicReference<>();

                            WorshipResult result = this.userManager.updateOrCreateAndGet(
                                    event,
                                    user -> {
                                        FaithView faith = user.getView(FaithView::new);
                                        if (faith.dailyRemaining() <= 0) {
                                            failureRef.set(Failure.DAILY_LIMIT);
                                            return null;
                                        }
                                        if (this.economyService.balanceOf(user) < COST) {
                                            failureRef.set(Failure.INSUFFICIENT);
                                            return null;
                                        }

                                        int gain = ThreadLocalRandom.current().nextInt(10, 41);
                                        faith.setValue(faith.getValue() + gain);

                                        int levelBefore = faith.getLevel();
                                        faith.setLevel(this.checkLevelUp(faith));
                                        faith.setCount(faith.getCount() + 1);

                                        boolean firstToday = !faith.isWorshippedToday();
                                        int streak = faith.recordWorship();
                                        boolean streakBonus = firstToday
                                                && streak > 0
                                                && streak % STREAK_EVERY == 0;

                                        WorshipResult worshipResult = new WorshipResult(
                                                gain,
                                                faith.getLevel() > levelBefore,
                                                faith.getLevel(),
                                                streak,
                                                streakBonus);
                                        this.dailyTaskService.incrementLocked(user, DailyTask.WORSHIP);
                                        this.achievementService.checkAndUnlock(user);
                                        resultRef.set(worshipResult);
                                        return worshipResult;
                                    },
                                    user -> {
                                        WorshipResult worshipResult = resultRef.get();
                                        if (worshipResult == null) {
                                            return;
                                        }
                                        this.economyService.applyDeltaLocked(
                                                user, -COST,
                                                EconomyTransaction.TYPE_WORSHIP,
                                                "参拜神社");
                                        if (worshipResult.levelUp()) {
                                            this.economyService.applyDeltaLocked(
                                                    user,
                                                    worshipResult.level() * LEVEL_REWARD_PER_LEVEL,
                                                    EconomyTransaction.TYPE_FAITH_LEVEL,
                                                    "信仰升级 Lv." + worshipResult.level());
                                        }
                                        if (worshipResult.streakBonus()) {
                                            this.economyService.applyDeltaLocked(
                                                    user,
                                                    STREAK_BONUS,
                                                    EconomyTransaction.TYPE_FAITH_STREAK,
                                                    "连续参拜 " + worshipResult.streak() + " 天");
                                        }
                                    });

                            if (result == null) {
                                switch (failureRef.get() == null ? Failure.INSUFFICIENT : failureRef.get()) {
                                    case DAILY_LIMIT -> MsgTool.reply(bot, event,
                                            "今日参拜次数已用完（" + FaithView.DAILY_LIMIT + " 次），明天再来吧");
                                    case INSUFFICIENT -> MsgTool.reply(bot, event,
                                            MsgTool.createMessage()
                                                    .at(event.getUserId())
                                                    .text("参拜神社需要 " + COST + " 円!")
                                                    .build());
                                }
                                return;
                            }

                            User user = this.userManager.getOrCreate(event);
                            FaithView faith = new FaithView(user, user.getCustomData());

                            StringBuilder message = new StringBuilder();
                            message.append(MsgTool.createMessage()
                                    .at(event.getUserId())
                                    .text("参拜成功！信仰值增加了 " + result.gain() + " 点。")
                                    .build());

                            if (result.levelUp()) {
                                message.append("\n你的信仰等级已升级为 ").append(result.level())
                                        .append(" 级，获得 ").append(result.level() * LEVEL_REWARD_PER_LEVEL)
                                        .append(" 円奖励");
                            }
                            if (result.streakBonus()) {
                                message.append("\n连续参拜 ").append(result.streak())
                                        .append(" 天，额外获得 ").append(STREAK_BONUS).append(" 円");
                            }
                            message.append("\n今日参拜：").append(faith.getDailyCount())
                                    .append("/").append(FaithView.DAILY_LIMIT)
                                    .append("，连续参拜：").append(result.streak()).append(" 天");
                            message.append("\n当前余额：")
                                    .append(EconomyService.formatAmount(
                                            this.economyService.balanceOf(event.getUserId())))
                                    .append(" 円");

                            MsgTool.reply(bot, event, message.toString());
                        })
        );
    }

    /**
     * 检查是否升级，并返回当前等级
     */
    private int checkLevelUp(FaithView faith) {
        int levelUp = faith.getLevel();
        while (faith.getValue() >= REQUIRED_FAITH) {
            levelUp++;
            faith.setValue(faith.getValue() - REQUIRED_FAITH);
        }
        faith.setLevel(levelUp);
        return levelUp;
    }

    /** 参拜结果快照，用于在写临界区外构造回复消息。 */
    private record WorshipResult(int gain, boolean levelUp, int level, int streak, boolean streakBonus) {
    }

    private enum Failure {
        INSUFFICIENT,
        DAILY_LIMIT
    }
}
