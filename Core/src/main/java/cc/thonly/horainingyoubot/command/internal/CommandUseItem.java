package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.shop.ShopInventory;
import cc.thonly.horainingyoubot.data.shop.ShopItem;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.service.DailyTaskService;
import cc.thonly.horainingyoubot.service.ItemEffectService;
import cc.thonly.horainingyoubot.service.ShopService;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 使用道具 / 查看背包。
 *
 * <pre>
 * /使用            查看背包
 * /使用 称号卡     使用指定道具
 * </pre>
 */
@Command
public class CommandUseItem implements CommandEntrypoint {

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    ShopService shopService;

    @Autowired
    ItemEffectService itemEffectService;

    @Autowired
    DailyTaskService dailyTaskService;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("使用")
                        .withAliasName("use", "背包")
                        .withArguments("#{item}")
                        .withDescription("使用道具或查看背包")
                        .withCooldown(2)
                        .withExecutor((bot, event, args) -> {
                            String input = args.getString("item");
                            if (input == null || input.isBlank()) {
                                this.listInventory(bot, event);
                                return;
                            }
                            ShopItem item = this.shopService.find(input);
                            String itemId = item != null ? item.id() : input.trim();
                            AtomicReference<ItemEffectService.UseResult> resultRef = new AtomicReference<>();
                            this.userManager.updateOrCreateAndGet(event, user -> {
                                ItemEffectService.UseResult result =
                                        this.itemEffectService.use(user, itemId);
                                resultRef.set(result);
                                if (result.status() == ItemEffectService.Status.USED) {
                                    this.dailyTaskService.incrementLocked(user, DailyTask.USE_ITEM);
                                }
                                return result;
                            });
                            ItemEffectService.UseResult result = resultRef.get();
                            if (result == null) {
                                return;
                            }
                            String prefix = result.status() == ItemEffectService.Status.USED ? "使用成功：" : "";
                            MsgTool.reply(bot, event, prefix + result.message());
                        })
        );
    }

    private void listInventory(Bot bot, AnyMessageEvent event) {
        User user = this.userManager.getOrCreate(event);
        List<String> lines = new ArrayList<>();
        for (ShopItem item : this.shopService.items()) {
            int count = ShopInventory.count(user, item.id());
            if (count > 0) {
                lines.add("· %s ×%d".formatted(item.name(), count));
            }
        }
        if (lines.isEmpty()) {
            MsgTool.reply(bot, event, "背包空空如也，发送 /商店 看看有什么吧");
            return;
        }
        MsgTool.reply(bot, event, "背包：\n" + String.join("\n", lines) + "\n发送 /使用 <道具名> 使用");
    }
}
