package cc.thonly.essential_bot.command;

import cc.thonly.essential_bot.view.custom.SignMilestone;
import cc.thonly.essential_bot.view.custom.SignResult;
import cc.thonly.essential_bot.view.custom.SignView;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.achievement.Achievement;
import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import cc.thonly.horainingyoubot.data.shop.ShopInventory;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.service.AchievementService;
import cc.thonly.horainingyoubot.service.DailyTaskService;
import cc.thonly.horainingyoubot.service.EconomyService;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import com.mikuac.shiro.common.utils.MsgUtils;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@Command
public class CommandSign implements CommandEntrypoint {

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
                CommandNode.createRoot("sign")
                        .withAliasName("签到")
                        .withDescription("每日签到领取奖励")
                        .withCooldown(2)
                        .withExecutor((bot, event, args) -> {
                            // 签到判定、奖励发放、流水写入在同一个写事务内完成
                            AtomicReference<SignResult> resultRef = new AtomicReference<>();
                            AtomicReference<Double> balanceRef = new AtomicReference<>(0.0);
                            AtomicBoolean doubleUsed = new AtomicBoolean(false);
                            AtomicReference<SignMilestone> milestoneRef = new AtomicReference<>();
                            AtomicReference<List<Achievement>> unlockedRef = new AtomicReference<>(List.of());

                            SignResult result = this.userManager.updateOrCreateAndGet(
                                    event,
                                    user -> {
                                        SignResult signResult = user.getView(SignView::new).sign();
                                        if (!signResult.alreadySigned) {
                                            this.dailyTaskService.incrementLocked(user, DailyTask.SIGN);
                                            // 双倍签到卡：消耗一张，本次奖励翻倍
                                            if (ShopInventory.consume(user, ShopInventory.SIGN_DOUBLE)) {
                                                signResult = signResult.withFinalReward(signResult.finalReward * 2);
                                                doubleUsed.set(true);
                                            }
                                            milestoneRef.set(SignMilestone.at(signResult.streak));
                                            unlockedRef.set(this.achievementService.checkAndUnlock(user));
                                        }
                                        resultRef.set(signResult);
                                        return signResult;
                                    },
                                    user -> {
                                        SignResult signResult = resultRef.get();
                                        if (signResult != null && !signResult.alreadySigned) {
                                            balanceRef.set(this.economyService.applyDeltaLocked(
                                                    user,
                                                    signResult.finalReward,
                                                    EconomyTransaction.TYPE_SIGN,
                                                    "每日签到奖励"));
                                            SignMilestone milestone = milestoneRef.get();
                                            if (milestone != null) {
                                                balanceRef.set(this.economyService.applyDeltaLocked(
                                                        user,
                                                        milestone.reward(),
                                                        EconomyTransaction.TYPE_SIGN,
                                                        "连签里程碑：" + milestone.label()));
                                            }
                                        }
                                    });

                            if (result == null) {
                                return;
                            }
                            if (result.alreadySigned) {
                                bot.sendMsg(event, "你今天已经签到过了哦，别忘了明天再来！", false);
                                return;
                            }
                            String component = MsgUtils.builder().reply(event.getMessageId()).at(event.getUserId()).build();
                            String msg = component + " 签到成功！\n";
                            msg += "基础奖励：" + result.baseReward + " 円\n";
                            msg += "暴击倍率：×" + result.criticalRate + "\n";
                            msg += "最终奖励：" + result.finalReward + " 円\n";
                            if (doubleUsed.get()) {
                                msg += "双倍签到卡已生效\n";
                            }
                            msg += "连续签到：" + result.streak + " 天\n";
                            SignMilestone milestone = milestoneRef.get();
                            if (milestone != null) {
                                msg += "里程碑达成：" + milestone.label()
                                        + "，额外奖励 " + milestone.reward() + " 円\n";
                            }
                            for (Achievement achievement : unlockedRef.get()) {
                                msg += "解锁成就「" + achievement.displayName()
                                        + "」，奖励 " + achievement.reward() + " 円\n";
                            }
                            msg += "当前余额：" + EconomyService.formatAmount(balanceRef.get()) + " 円";
                            bot.sendMsg(event, msg, false);
                        })
        );
    }
}
