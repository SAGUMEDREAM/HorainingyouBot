package cc.thonly.essential_bot.command;

import cc.thonly.essential_bot.view.custom.SignView;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.shop.ShopInventory;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import cc.thonly.horainingyoubot.util.TimeUtils;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 补签。
 *
 * <pre>
 * /补签 2026-11-10
 * /补签 11-10
 * </pre>
 *
 * <p>消耗一张补签卡，把指定日期补进签到月历；不改变连续签到天数。</p>
 */
@Command
public class CommandMakeupSign implements CommandEntrypoint {

    private static final int MAX_LOOKBACK_DAYS = 62;

    @Autowired
    UserManagerImpl userManager;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("补签")
                        .withAliasName("makeup", "makeup-sign")
                        .withArguments("#{date}")
                        .withDescription("消耗补签卡补签指定日期")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> {
                            LocalDate today = TimeUtils.today();
                            LocalDate date = parseDate(args.getString("date"), today);
                            if (date == null) {
                                MsgTool.reply(bot, event, "用法：/补签 2026-11-10 或 /补签 11-10");
                                return;
                            }
                            if (!date.isBefore(today)) {
                                MsgTool.reply(bot, event, "只能补签今天之前的日期");
                                return;
                            }
                            if (date.isBefore(today.minusDays(MAX_LOOKBACK_DAYS))) {
                                MsgTool.reply(bot, event, "只能补签最近 " + MAX_LOOKBACK_DAYS + " 天内的日期");
                                return;
                            }

                            AtomicReference<Result> resultRef = new AtomicReference<>(Result.NO_CARD);
                            this.userManager.updateOrCreateAndGet(
                                    event,
                                    user -> {
                                        if (ShopInventory.count(user, ShopInventory.SIGN_MAKEUP) <= 0) {
                                            resultRef.set(Result.NO_CARD);
                                            return null;
                                        }
                                        SignView view = new SignView(user, user.getCustomData());
                                        if (!view.addManualDate(date)) {
                                            resultRef.set(Result.ALREADY_SIGNED);
                                            return null;
                                        }
                                        ShopInventory.consume(user, ShopInventory.SIGN_MAKEUP);
                                        resultRef.set(Result.SUCCESS);
                                        return null;
                                    });

                            User user = this.userManager.getOrCreate(event);
                            switch (resultRef.get()) {
                                case SUCCESS -> MsgTool.reply(bot, event,
                                        "补签成功：%s\n剩余补签卡：%d 张".formatted(
                                                date,
                                                ShopInventory.count(user, ShopInventory.SIGN_MAKEUP)));
                                case ALREADY_SIGNED -> MsgTool.reply(bot, event, "这一天已经签到过了");
                                case NO_CARD -> MsgTool.reply(bot, event,
                                        "没有补签卡，可在 /商店 购买");
                            }
                        })
        );
    }

    private static LocalDate parseDate(String value, LocalDate today) {
        if (value == null || value.isBlank()) {
            return today.minusDays(1);
        }
        try {
            String text = value.trim().replace('/', '-');
            String[] parts = text.split("-");
            if (parts.length == 3) {
                return LocalDate.of(Integer.parseInt(parts[0]),
                        Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
            }
            if (parts.length == 2) {
                return LocalDate.of(today.getYear(),
                        Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
            }
        } catch (Exception ignored) {
            // 非法日期返回 null
        }
        return null;
    }

    private enum Result {
        SUCCESS,
        ALREADY_SIGNED,
        NO_CARD
    }
}
