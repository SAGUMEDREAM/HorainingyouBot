package cc.thonly.touhou_bot.command;

import cc.thonly.horainingyoubot.browser.MarkdownImageFactory;
import cc.thonly.horainingyoubot.browser.MarkdownScene;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.PlayerDataKeys;
import cc.thonly.horainingyoubot.data.achievement.Achievement;
import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.shop.ShopInventory;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.service.AchievementService;
import cc.thonly.horainingyoubot.service.DailyTaskService;
import cc.thonly.horainingyoubot.service.EconomyService;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import cc.thonly.touhou_bot.gacha.TouhouGachaService;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 东方角色抽卡。
 *
 * <pre>
 * /东方抽卡        单抽（优先消耗抽卡券）
 * /东方抽卡 十连   十连，至少保底一个 R
 * /东方图鉴        查看收集进度
 * </pre>
 */
@Slf4j
@Command
public class CommandTouhouGacha implements CommandEntrypoint {

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    EconomyService economyService;

    @Autowired
    DailyTaskService dailyTaskService;

    @Autowired
    AchievementService achievementService;

    @Autowired
    MarkdownImageFactory markdownImageFactory;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("东方抽卡")
                        .withAliasName("gacha")
                        .withArguments("#{action}")
                        .withDescription("消耗円抽取东方角色")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> {
                            String action = args.getString("action");
                            boolean ten = action != null
                                    && ("十连".equals(action) || "ten".equalsIgnoreCase(action));
                            this.draw(bot, event, ten);
                        })
        );
        commands.registerCommand(
                CommandNode.createRoot("东方图鉴")
                        .withAliasName("gachabook")
                        .withDescription("查看东方角色收集进度")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> this.showCollection(bot, event))
        );
    }

    private void draw(Bot bot, AnyMessageEvent event, boolean ten) {
        int cost = ten ? TouhouGachaService.TEN_COST : TouhouGachaService.SINGLE_COST;
        boolean ticketUsed = false;
        if (!ten) {
            Boolean consumed = this.userManager.updateOrCreateAndGet(event,
                    user -> ShopInventory.consume(user, ShopInventory.GACHA_TICKET));
            ticketUsed = Boolean.TRUE.equals(consumed);
        }
        if (!ticketUsed && !this.economyService.deductBalance(
                event.getUserId(), cost, EconomyTransaction.TYPE_SHOP,
                ten ? "东方十连" : "东方单抽")) {
            MsgTool.reply(bot, event,
                    "余额不足，本次需要 %d 円（单抽可先用东方抽卡券）".formatted(cost));
            return;
        }

        List<TouhouGachaService.Character> results = ten
                ? TouhouGachaService.drawTen()
                : List.of(TouhouGachaService.draw());

        DrawUpdate update = this.userManager.updateOrCreateAndGet(event, user -> {
            Map<String, Object> collection = collectionOf(user);
            int duplicates = 0;
            for (TouhouGachaService.Character character : results) {
                int owned = number(collection.get(character.name()));
                if (owned > 0) {
                    duplicates++;
                }
                collection.put(character.name(), owned + 1);
            }
            user.getCustomData().put(PlayerDataKeys.GACHA_COLLECTION, collection);
            int total = number(user.getCustomData().getAny(PlayerDataKeys.GACHA_TOTAL)) + results.size();
            user.getCustomData().put(PlayerDataKeys.GACHA_TOTAL, total);
            this.dailyTaskService.incrementLocked(user, DailyTask.GACHA);
            List<Achievement> unlocked = this.achievementService.checkAndUnlock(user);
            return new DrawUpdate(duplicates, unlocked, collection.size(), total);
        });

        if (update == null) {
            return;
        }
        int refund = update.duplicates() * TouhouGachaService.DUPLICATE_REFUND;
        if (refund > 0) {
            this.economyService.addBalance(event.getUserId(), refund,
                    EconomyTransaction.TYPE_SHOP, "东方抽卡重复返还");
        }

        StringBuilder sb = new StringBuilder(ten ? "东方抽卡 · 十连\n" : "东方抽卡 · 单抽\n");
        if (ticketUsed) {
            sb.append("（已消耗 1 张东方抽卡券）\n");
        }
        for (TouhouGachaService.Character character : results) {
            sb.append("[").append(character.rarity().label()).append("] ")
                    .append(character.name()).append('\n');
        }
        if (update.duplicates() > 0) {
            sb.append("重复 ").append(update.duplicates()).append(" 个，返还 ")
                    .append(refund).append(" 円\n");
        }
        for (Achievement achievement : update.unlocked()) {
            sb.append("解锁成就「").append(achievement.displayName())
                    .append("」，奖励 ").append(achievement.reward()).append(" 円\n");
        }
        sb.append("图鉴进度：").append(update.collected())
                .append("/").append(TouhouGachaService.totalCharacters());
        MsgTool.reply(bot, event, sb.toString());
    }

    private void showCollection(Bot bot, AnyMessageEvent event) {
        User user = this.userManager.getOrCreate(event);
        Map<String, Object> collection = collectionOf(user);
        String fallback = this.collectionText(collection);
        try {
            List<String> markdown = new ArrayList<>();
            markdown.add("## 东方图鉴");
            markdown.add("");
            markdown.add("**已收集 " + collection.size() + "/"
                    + TouhouGachaService.totalCharacters() + "**");
            markdown.add("");
            markdown.add("| 稀有度 | 已收集 | 总数 |");
            markdown.add("|---|---:|---:|");
            for (TouhouGachaService.Rarity rarity : TouhouGachaService.Rarity.values()) {
                long owned = TouhouGachaService.pool().stream()
                        .filter(character -> character.rarity() == rarity
                                && collection.containsKey(character.name()))
                        .count();
                long total = TouhouGachaService.pool().stream()
                        .filter(character -> character.rarity() == rarity)
                        .count();
                markdown.add("| " + rarity.label() + " | " + owned + " | " + total + " |");
            }
            markdown.add("");
            markdown.add("### 已收集");
            markdown.add("");
            if (collection.isEmpty()) {
                markdown.add("> 还没有收集到角色，发送 /东方抽卡 试试");
            } else {
                markdown.add("| 角色 | 数量 |");
                markdown.add("|---|---:|");
                for (TouhouGachaService.Character character : TouhouGachaService.pool()) {
                    if (collection.containsKey(character.name())) {
                        markdown.add("| " + character.name()
                                + " | ×" + number(collection.get(character.name())) + " |");
                    }
                }
            }
            byte[] image = this.markdownImageFactory.render(MarkdownScene.GALLERY.apply(markdown)).get();
            MsgTool.reply(bot, event, ArrayMsgUtils.builder().img(image).build());
        } catch (Exception e) {
            log.warn("东方图鉴图片生成失败，回退文本", e);
            MsgTool.reply(bot, event, fallback);
        }
    }

    private String collectionText(Map<String, Object> collection) {
        StringBuilder sb = new StringBuilder("东方图鉴：%d/%d\n"
                .formatted(collection.size(), TouhouGachaService.totalCharacters()));
        for (TouhouGachaService.Rarity rarity : TouhouGachaService.Rarity.values()) {
            long owned = TouhouGachaService.pool().stream()
                    .filter(character -> character.rarity() == rarity
                            && collection.containsKey(character.name()))
                    .count();
            long total = TouhouGachaService.pool().stream()
                    .filter(character -> character.rarity() == rarity)
                    .count();
            sb.append(rarity.label()).append("：").append(owned).append("/").append(total).append('\n');
        }
        sb.append("\n已收集：\n");
        if (collection.isEmpty()) {
            sb.append("还没有收集到角色，发送 /东方抽卡 试试");
        } else {
            for (TouhouGachaService.Character character : TouhouGachaService.pool()) {
                if (collection.containsKey(character.name())) {
                    sb.append("· ").append(character.name())
                            .append(" ×").append(number(collection.get(character.name())))
                            .append('\n');
                }
            }
        }
        return sb.toString().trim();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> collectionOf(User user) {
        Map<String, Object> result = new LinkedHashMap<>();
        Object raw = user.getCustomData().getAny(PlayerDataKeys.GACHA_COLLECTION);
        if (raw instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                result.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        return result;
    }

    private static int number(Object value) {
        return value instanceof Number number ? Math.max(0, number.intValue()) : 0;
    }

    private record DrawUpdate(int duplicates, List<Achievement> unlocked, int collected, int total) {
    }
}
