package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.PlayerDataKeys;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.shop.ShopInventory;
import cc.thonly.horainingyoubot.data.shop.ShopItem;
import cc.thonly.horainingyoubot.repository.UserRepository;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 商店配置与购买。
 *
 * <p>商品在 {@code config/shop.yml} 中配置，首次启动自动生成默认模板。
 * 购买时扣款、发放背包道具、写流水在同一个事务内完成。</p>
 */
@Slf4j
@Service
public class ShopService {

    private static final Path CONFIG = Path.of("./config/shop.yml");

    private static final String DEFAULT_YAML = """
            # 商店商品配置
            # id 会作为背包道具的 key，修改 id 会导致已购买道具失效
            items:
              sign_makeup:
                name: 补签卡
                description: 在签到月历中补签一天
                price: 300
                type: SIGN_MAKEUP
              sign_double:
                name: 双倍签到卡
                description: 下一次签到奖励翻倍
                price: 500
                type: SIGN_DOUBLE
              wife_extra:
                name: 额外抽老婆券
                description: 当日抽老婆次数用完后额外抽一次
                price: 200
                type: WIFE_EXTRA
            """;

    private final Map<String, ShopItem> items = new LinkedHashMap<>();

    @Autowired
    EconomyService economyService;

    @Autowired
    UserRepository userRepository;

    @PostConstruct
    public void load() {
        this.installDefaults();
        try {
            Path parent = CONFIG.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            if (!Files.exists(CONFIG)) {
                Files.writeString(CONFIG, DEFAULT_YAML, StandardCharsets.UTF_8);
            }
            this.parse(Files.readString(CONFIG, StandardCharsets.UTF_8));
            log.info("商店配置加载完成：{} 件商品", this.items.size());
        } catch (Exception e) {
            log.error("加载商店配置失败，使用内置默认商品", e);
        }
    }

    private void parse(String yaml) {
        Object root = new Yaml().load(yaml);
        if (!(root instanceof Map<?, ?> rootMap)) {
            log.warn("shop.yml 根节点必须是对象，使用默认商品");
            return;
        }
        Object itemsNode = rootMap.get("items");
        if (!(itemsNode instanceof Map<?, ?> itemsMap)) {
            log.warn("shop.yml 缺少 items 节点，使用默认商品");
            return;
        }
        for (Map.Entry<?, ?> entry : itemsMap.entrySet()) {
            String id = String.valueOf(entry.getKey());
            if (!(entry.getValue() instanceof Map<?, ?> itemMap)) {
                continue;
            }
            String name = text(itemMap.get("name"), id);
            String description = text(itemMap.get("description"), "");
            double price = number(itemMap.get("price"), 0);
            String type = text(itemMap.get("type"), id.toUpperCase(Locale.ROOT));
            this.items.put(id, new ShopItem(id, name, description, price, type));
        }
    }

    private void installDefaults() {
        this.items.put(ShopInventory.SIGN_MAKEUP,
                new ShopItem(ShopInventory.SIGN_MAKEUP, "补签卡", "在签到月历中补签一天", 300, "SIGN_MAKEUP"));
        this.items.put(ShopInventory.SIGN_DOUBLE,
                new ShopItem(ShopInventory.SIGN_DOUBLE, "双倍签到卡", "下一次签到奖励翻倍", 500, "SIGN_DOUBLE"));
        this.items.put(ShopInventory.WIFE_EXTRA,
                new ShopItem(ShopInventory.WIFE_EXTRA, "额外抽老婆券", "当日抽老婆次数用完后额外抽一次", 200, "WIFE_EXTRA"));
        this.items.put(ShopInventory.GACHA_TICKET,
                new ShopItem(ShopInventory.GACHA_TICKET, "东方抽卡券", "东方角色抽卡时优先消耗", 150, "GACHA_TICKET"));
        this.items.put(ShopInventory.TITLE_CYBER_RICH,
                new ShopItem(ShopInventory.TITLE_CYBER_RICH, "赛博富婆称号卡", "使用后佩戴称号「赛博富婆」", 5000, "TITLE_CYBER_RICH"));
    }

    public List<ShopItem> items() {
        return new ArrayList<>(this.items.values());
    }

    public ShopItem find(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        String value = input.trim();
        ShopItem byId = this.items.get(value);
        if (byId != null) {
            return byId;
        }
        for (ShopItem item : this.items.values()) {
            if (item.name().equalsIgnoreCase(value)) {
                return item;
            }
        }
        return null;
    }

    public EconomyService.PurchaseResult purchase(AnyMessageEvent event, ShopItem item) {
        User user = this.userRepository.findById(event.getUserId()).orElse(null);
        if (user == null) {
            return EconomyService.PurchaseResult.USER_NOT_FOUND;
        }
        double price = this.priceFor(user, item);
        long discountPercent = Math.round(this.discountRate(user) * 100);
        String detail = discountPercent > 0
                ? "购买：" + item.name() + "（信仰折扣 " + discountPercent + "%）"
                : "购买：" + item.name();
        return this.economyService.purchase(
                event.getUserId(),
                price,
                detail,
                target -> ShopInventory.add(target, item.id(), 1));
    }

    /** 信仰等级折扣：每级 2%，最多 20%。 */
    public double discountRate(User user) {
        int level = faithLevel(user);
        return Math.min(0.20, level * 0.02);
    }

    public double priceFor(User user, ShopItem item) {
        return priceWithDiscount(item.price(), faithLevel(user));
    }

    public static double priceWithDiscount(double price, int faithLevel) {
        double rate = Math.min(0.20, Math.max(0, faithLevel) * 0.02);
        return Math.round(price * (1 - rate) * 100.0) / 100.0;
    }

    private static int faithLevel(User user) {
        if (user == null) {
            return 0;
        }
        Object value = user.getCustomData().getAny(PlayerDataKeys.FAITH_LEVEL);
        return value instanceof Number number ? Math.max(0, number.intValue()) : 0;
    }

    private static String text(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    private static double number(Object value, double fallback) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (Exception e) {
            return fallback;
        }
    }
}
