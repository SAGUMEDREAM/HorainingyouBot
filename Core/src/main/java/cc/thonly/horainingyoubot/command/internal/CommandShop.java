package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.shop.ItemEffect;
import cc.thonly.horainingyoubot.data.shop.ShopInventory;
import cc.thonly.horainingyoubot.data.shop.ShopItem;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.service.AuditLogger;
import cc.thonly.horainingyoubot.service.DailyTaskService;
import cc.thonly.horainingyoubot.service.EconomyService;
import cc.thonly.horainingyoubot.service.ShopService;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

/**
 * 商店。
 *
 * <pre>
 * /商店
 * /购买 补签卡
 * </pre>
 */
@Command
public class CommandShop implements CommandEntrypoint {

    @Autowired
    ShopService shopService;

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    EconomyService economyService;

    @Autowired
    AuditLogger auditLogger;

    @Autowired
    DailyTaskService dailyTaskService;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("商店")
                        .withAliasName("shop", "商城")
                        .withArguments("#{action} #{item}")
                        .withDescription("查看商品或购买道具")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> {
                            User user = this.userManager.getOrCreate(event);
                            String action = args.getString("action");
                            if (action == null || action.isBlank()
                                    || action.equalsIgnoreCase("列表")
                                    || action.equalsIgnoreCase("list")) {
                                MsgTool.reply(bot, event, this.renderItems(user));
                                return;
                            }
                            if (!action.equalsIgnoreCase("购买") && !action.equalsIgnoreCase("buy")) {
                                MsgTool.reply(bot, event, "用法：/购买 <商品名>");
                                return;
                            }

                            ShopItem item = this.shopService.find(args.getString("item"));
                            if (item == null) {
                                MsgTool.reply(bot, event, "没有这个商品，发送 /商店 查看列表");
                                return;
                            }

                            double price = this.shopService.priceFor(user, item);
                            EconomyService.PurchaseResult result = this.shopService.purchase(event, item);
                            switch (result) {
                                case SUCCESS -> {
                                    this.auditLogger.log("shop-buy", event,
                                            "item=" + item.id() + ", price=" + price);
                                    this.dailyTaskService.increment(event, DailyTask.SHOP);
                                    User updated = this.userManager.getOrCreate(event);
                                    MsgTool.reply(bot, event,
                                            "购买成功：%s（%s 円）\n当前拥有：%d 个\n当前余额：%s 円".formatted(
                                                    item.name(),
                                                    EconomyService.formatAmount(price),
                                                    ShopInventory.count(updated, item.id()),
                                                    EconomyService.formatAmount(
                                                            this.economyService.balanceOf(event.getUserId()))));
                                }
                                case INSUFFICIENT -> MsgTool.reply(bot, event, "余额不足");
                                case USER_NOT_FOUND -> MsgTool.reply(bot, event, "找不到用户数据");
                                case INVALID -> MsgTool.reply(bot, event, "商品价格配置错误");
                            }
                        })
        );
    }

    private String renderItems(User user) {
        List<ShopItem> items = this.shopService.items();
        long discount = Math.round(this.shopService.discountRate(user) * 100);
        StringBuilder sb = new StringBuilder("商店：\n");
        for (ShopItem item : items) {
            double price = this.shopService.priceFor(user, item);
            sb.append("* ").append(item.name())
                    .append(" — ").append(EconomyService.formatAmount(price)).append(" 円");
            if (discount > 0 && price < item.price()) {
                sb.append("（原价 ").append(EconomyService.formatAmount(item.price()))
                        .append("，信仰折扣 ").append(discount).append("%）");
            }
            sb.append("（id：").append(item.id()).append("）\n");
            ItemEffect effect = ItemEffect.byItemId(item.id());
            if (effect != null) {
                sb.append("    ").append(effect.hint()).append('\n');
            }
            if (!item.description().isBlank()) {
                sb.append("  ").append(item.description()).append('\n');
            }
        }
        if (discount > 0) {
            sb.append("\n你的信仰等级折扣：").append(discount).append("%");
        }
        sb.append("\n购买：/购买 <商品名>");
        return sb.toString();
    }
}
